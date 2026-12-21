package app.platform.base.updater

import android.content.Intent
import android.content.SharedPreferences
import app.platform.base.BuildConfig
import app.platform.base.auth.AuthRepository
import app.platform.base.core.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAtMillis: Long) : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val downloaded: Long, val total: Long) : UpdateState
    data class Verifying(val release: Release) : UpdateState
    data class ReadyToInstall(val release: Release, val file: File) : UpdateState
    data class NeedsInstallPermission(val release: Release, val file: File) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * Весь процесс обновления: проверка, загрузка, проверка целостности и подписи, установка.
 * Живёт в AppContainer и переживает повороты экрана; состояние отдаётся через state.
 */
class UpdateManager(
    private val auth: AuthRepository,
    private val releases: ReleasesRepository,
    private val downloader: ApkDownloader,
    private val verifier: ApkVerifier,
    private val installer: ApkInstaller,
    private val notifier: UpdateNotifier,
    private val prefs: SharedPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _history = MutableStateFlow<List<Release>>(emptyList())
    val history: StateFlow<List<Release>> = _history.asStateFlow()

    /** Ручная и автоматическая (при открытии экрана) проверка. */
    fun check() {
        if (isBusy()) return
        scope.launch { runCheck(notify = false) }
    }

    /** Вызывается из WorkManager. false: нет связи, нужно повторить позже. */
    suspend fun checkInBackground(): Boolean {
        if (auth.session.value == null || isBusy() || isWaitingForUser()) return true
        return runCheck(notify = true)
    }

    fun download(release: Release) {
        if (isBusy()) return
        scope.launch {
            AppLog.action("Скачивание версии ${release.versionName} (${release.versionCode})")
            _state.value = UpdateState.Downloading(release, 0L, release.sizeBytes ?: -1L)
            try {
                val file = downloader.download(release) { done, total ->
                    _state.value = UpdateState.Downloading(release, done, total)
                }
                _state.value = UpdateState.Verifying(release)
                when (val result = withContext(Dispatchers.IO) { verifier.verify(file, release) }) {
                    ApkVerifier.Result.Ok -> {
                        AppLog.i("Версия ${release.versionName} скачана и проверена")
                        _state.value = UpdateState.ReadyToInstall(release, file)
                    }
                    is ApkVerifier.Result.Rejected -> {
                        AppLog.w("Обновление отклонено проверкой: ${result.reason}")
                        file.delete()
                        _state.value = UpdateState.Failed(result.reason, release)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ChecksumException) {
                AppLog.w("Контрольная сумма скачанного файла не совпала: ${release.versionName}")
                _state.value = UpdateState.Failed("Файл повреждён или подменён: контрольная сумма не совпала", release)
            } catch (e: IOException) {
                _state.value = UpdateState.Failed("Загрузка прервана: нет связи. Повторите, она продолжится", release)
            } catch (e: ApiException) {
                _state.value = UpdateState.Failed("Сервер вернул ошибку (код ${e.code})", release)
            } catch (e: Exception) {
                AppLog.e("Сбой при загрузке обновления", e)
                _state.value = UpdateState.Failed("Не удалось скачать обновление", release)
            }
        }
    }

    fun install(release: Release, file: File) {
        if (isBusy()) return
        if (!installer.canInstall()) {
            _state.value = UpdateState.NeedsInstallPermission(release, file)
            return
        }
        AppLog.action("Запуск установки версии ${release.versionName} (${release.versionCode})")
        _state.value = UpdateState.Installing(release)
        scope.launch(Dispatchers.IO) {
            try {
                installer.install(file)
            } catch (e: Exception) {
                AppLog.e("Не удалось начать установку", e)
                _state.value = UpdateState.Failed("Не удалось начать установку", release)
            }
        }
    }

    /** Сброс состояния при выходе из аккаунта. */
    fun reset() {
        _state.value = UpdateState.Idle
        _history.value = emptyList()
    }

    fun installPermissionIntent(): Intent = installer.permissionSettingsIntent()

    /** Вызывается из InstallResultReceiver, если система не установила обновление. */
    fun onInstallFailed(message: String) {
        val release = (_state.value as? UpdateState.Installing)?.release
        _state.value = UpdateState.Failed(message, release)
    }

    private suspend fun runCheck(notify: Boolean): Boolean {
        _state.value = UpdateState.Checking
        try {
            val token = auth.validAccessToken()
            if (token == null) {
                _state.value = UpdateState.Failed("Нужен вход в аккаунт")
                return true
            }
            val list = releases.fetch(BuildConfig.CHANNEL, token)
            _history.value = list
            val newer = VersionPolicy.latest(list)
                ?.takeIf { VersionPolicy.isNewer(BuildConfig.VERSION_CODE, it.versionCode) }
            withContext(Dispatchers.IO) { downloader.cleanup(newer) }
            if (newer != null) {
                AppLog.i("Найдена новая версия ${newer.versionName} (${newer.versionCode})")
                _state.value = UpdateState.Available(newer)
                if (notify) notifyOnce(newer)
            } else {
                AppLog.i("Проверка обновлений: новых версий нет")
                _state.value = UpdateState.UpToDate(System.currentTimeMillis())
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            _state.value = UpdateState.Failed("Нет связи с сервером. Проверьте интернет")
            return false
        } catch (e: ApiException) {
            _state.value = UpdateState.Failed("Сервер вернул ошибку (код ${e.code})")
            return true
        } catch (e: Exception) {
            AppLog.e("Сбой при проверке обновлений", e)
            _state.value = UpdateState.Failed("Не удалось проверить обновления")
            return true
        }
    }

    private fun notifyOnce(release: Release) {
        if (release.versionCode <= prefs.getInt(KEY_LAST_NOTIFIED, 0)) return
        if (notifier.notifyUpdate(release)) {
            prefs.edit().putInt(KEY_LAST_NOTIFIED, release.versionCode).apply()
        }
    }

    private fun isBusy(): Boolean = when (_state.value) {
        UpdateState.Checking,
        is UpdateState.Downloading,
        is UpdateState.Verifying,
        is UpdateState.Installing,
        -> true
        else -> false
    }

    /** Пользователь уже в середине установки: фоновая проверка не должна сбрасывать это состояние. */
    private fun isWaitingForUser(): Boolean = when (_state.value) {
        is UpdateState.ReadyToInstall, is UpdateState.NeedsInstallPermission -> true
        else -> false
    }

    private companion object {
        const val KEY_LAST_NOTIFIED = "last_notified_version_code"
    }
}
