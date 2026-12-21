package app.platform.base

import android.app.Application
import android.os.Build
import app.platform.base.core.AppContainer
import app.platform.base.core.AppLog
import app.platform.base.flags.RefreshResult
import app.platform.base.logging.CrashHandler
import app.platform.base.logging.EventType
import app.platform.base.logging.EventUploadScheduler
import app.platform.base.logging.LogLevel
import app.platform.base.updater.UpdateScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class App : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Игра живёт в процессе :game. Платформенную инициализацию (контейнер, логи, воркеры) там пропускаем.
        if (!isMainProcess()) return
        container = AppContainer(this)
        // Перехватчик крахов ставится первым, чтобы поймать сбои дальнейшего запуска.
        CrashHandler.install(container.eventLogger)
        AppLog.sink = container.eventLogger
        // error/fatal отправляются досрочно, не дожидаясь расписания.
        container.eventLogger.onUrgent = { EventUploadScheduler.uploadNow(this) }
        container.eventLogger.log(LogLevel.INFO, EventType.SYSTEM, "Запуск приложения")
        container.updateNotifier.createChannel()
        UpdateScheduler.schedule(this)
        EventUploadScheduler.schedule(this)
        // Краш прошлого запуска и накопленные события уходят при старте.
        EventUploadScheduler.uploadNow(this)
        // События, накопленные до входа, уходят сразу после входа.
        appScope.launch {
            container.auth.session
                .map { it?.userId }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { EventUploadScheduler.uploadNow(this@App) }
        }
        // Флаги функций: сразу после входа и затем каждые 15 минут, пока приложение живо.
        // Без сети и между запусками действует кэш.
        appScope.launch {
            container.auth.session
                .map { it?.userId }
                .distinctUntilChanged()
                .collectLatest { userId ->
                    if (userId != null) {
                        while (true) {
                            refreshFlagsOnce()
                            if (container.featureFlags.isEnabled("pupu")) {
                                try {
                                    container.auth.validAccessToken()?.let { container.balanceFeed.refresh(it) }
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    AppLog.w("Баланс Пупу недоступен, сохранены последние настройки")
                                }
                            }
                            delay(FLAGS_REFRESH_MS)
                        }
                    }
                }
        }
    }

    private fun isMainProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= 28) {
            Application.getProcessName()
        } else {
            try {
                java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ')
            } catch (e: Exception) {
                packageName
            }
        }
        return name == packageName
    }

    private suspend fun refreshFlagsOnce() {
        when (val result = container.flagsRepository.refresh()) {
            is RefreshResult.Updated -> if (result.changed) {
                AppLog.action(
                    "Флаги функций обновлены",
                    buildJsonObject {
                        put("enabled", container.featureFlags.enabled.value.sorted().joinToString(","))
                    },
                )
            }
            RefreshResult.NotSignedIn, RefreshResult.NoNetwork -> Unit
            is RefreshResult.Failed -> AppLog.w("Не удалось обновить флаги функций (код ${result.code})")
        }
    }

    private companion object {
        const val FLAGS_REFRESH_MS = 15 * 60 * 1000L
    }
}
