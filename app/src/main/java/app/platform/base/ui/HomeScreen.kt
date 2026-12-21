package app.platform.base.ui

import android.content.Intent
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import app.platform.base.core.AppLog
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.platform.base.BuildConfig
import app.platform.base.core.AppContainer
import app.platform.base.game.GameActivity
import app.platform.base.updater.UpdateManager
import app.platform.base.updater.UpdateState
import app.platform.base.updater.changelogTitle
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(container: AppContainer, onOpenChangelog: () -> Unit, onOpenFeedbackList: () -> Unit, onGameReport: () -> Unit) {
    val manager = container.updateManager
    val state by manager.state.collectAsStateWithLifecycle()
    val session by container.auth.session.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (manager.state.value is UpdateState.Idle) manager.check()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Android Platform", style = MaterialTheme.typography.headlineMedium)
        Text("Версия: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Text("Канал: ${BuildConfig.CHANNEL}")
        Text("Аккаунт: ${session?.email.orEmpty()}")
        Spacer(Modifier.height(8.dp))
        UpdateCard(state, manager)
        LoggingCard(container)
        GameCard(container, onGameReport)
        TextButton(onClick = onOpenChangelog) { Text("История изменений") }
        TextButton(onClick = onOpenFeedbackList) { Text("Мои обращения") }
        TextButton(
            onClick = {
                scope.launch {
                    container.auth.signOut()
                    manager.reset()
                }
            },
        ) { Text("Выйти") }
    }
}

@Composable
private fun UpdateCard(state: UpdateState, manager: UpdateManager) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (state) {
                UpdateState.Idle, UpdateState.Checking -> {
                    Text("Проверяем обновления…")
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.UpToDate -> {
                    Text("Установлена последняя версия")
                    OutlinedButton(onClick = { manager.check() }) { Text("Проверить снова") }
                }
                is UpdateState.Available -> {
                    val release = state.release
                    Text(
                        "Доступна версия ${release.versionName} (${release.versionCode})",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(release.changelogTitle())
                    release.sizeBytes?.let { Text("Размер: ${formatSize(it)}") }
                    Button(onClick = { manager.download(release) }) { Text("Скачать") }
                }
                is UpdateState.Downloading -> {
                    Text("Скачиваем версию ${state.release.versionName}")
                    if (state.total > 0) {
                        LinearProgressIndicator(
                            progress = { (state.downloaded.toFloat() / state.total).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("${formatSize(state.downloaded)} из ${formatSize(state.total)}")
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(formatSize(state.downloaded))
                    }
                }
                is UpdateState.Verifying -> {
                    Text("Проверяем целостность и подпись…")
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.ReadyToInstall -> {
                    Text("Версия ${state.release.versionName} скачана и проверена")
                    Button(onClick = { manager.install(state.release, state.file) }) { Text("Установить") }
                }
                is UpdateState.NeedsInstallPermission -> {
                    Text(
                        "Разрешите приложению устанавливать обновления: в открывшихся настройках " +
                            "включите переключатель, затем вернитесь и нажмите «Продолжить».",
                    )
                    OutlinedButton(onClick = { context.startActivity(manager.installPermissionIntent()) }) {
                        Text("Открыть настройки")
                    }
                    Button(onClick = { manager.install(state.release, state.file) }) { Text("Продолжить") }
                }
                is UpdateState.Installing -> {
                    Text("Подтвердите установку в системном окне…")
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.Failed -> {
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                    val release = state.release
                    if (release != null) {
                        Button(onClick = { manager.download(release) }) { Text("Повторить") }
                    } else {
                        OutlinedButton(onClick = { manager.check() }) { Text("Проверить снова") }
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = "%.1f МБ".format(bytes / 1_048_576.0)

@Composable
private fun LoggingCard(container: AppContainer) {
    var verbose by remember { mutableStateOf(container.logConfig.verbose) }
    val enabledFlags by container.featureFlags.enabled.collectAsStateWithLifecycle()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Журнал", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Подробные логи")
                Switch(
                    checked = verbose,
                    onCheckedChange = { enabled ->
                        verbose = enabled
                        container.logConfig.verbose = enabled
                        AppLog.action(if (enabled) "Подробные логи включены" else "Подробные логи выключены")
                    },
                )
            }
            // Диагностика цепочки «событие, очередь, отправка, error_summary». Включается флагом diagnostics
            // в таблице feature_flags (сейчас только для канала beta), без выпуска новой версии.
            if ("diagnostics" in enabledFlags) {
                OutlinedButton(
                    onClick = { AppLog.e("Тестовая ошибка", IllegalStateException("diagnostic test error")) },
                ) { Text("Тестовая ошибка") }
                OutlinedButton(
                    onClick = { throw IllegalStateException("diagnostic test crash") },
                ) { Text("Тестовый краш") }
            }
        }
    }
}

/** Игра «Пупу» (Godot внутри приложения). Показывается только при включённом флаге pupu в feature_flags. */
@Composable
private fun GameCard(container: AppContainer, onGameReport: () -> Unit) {
    val scope = rememberCoroutineScope()
    val enabledFlags by container.featureFlags.enabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data?.getBooleanExtra(GameActivity.REPORT_EXTRA, false) == true) {
            onGameReport()
        }
    }
    if ("pupu" !in enabledFlags) return
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Пупу", style = MaterialTheme.typography.titleMedium)
            Text("Полигон: платформа, кубы и шары с физикой. Выход из игры: кнопка «Назад».")
            Button(
                onClick = {
                    AppLog.action("Открыта игра Пупу")
                    File(context.cacheDir, GameActivity.REPORT_FILE).delete()
                    scope.launch {
                        val admin = try {
                            val token = container.auth.validAccessToken()
                            val userId = container.auth.session.value?.userId
                            token != null && userId != null && container.http.call(container.http.request("/rest/v1/profiles?select=role&id=eq.$userId&role=eq.admin", token).get().build()) { response ->
                                response.isSuccessful && org.json.JSONArray(response.body?.string().orEmpty()).length() > 0
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { false }
                        launcher.launch(Intent(context, GameActivity::class.java).putExtra("balance_admin", admin))
                    }
                },
            ) { Text("Открыть игру") }
        }
    }
}
