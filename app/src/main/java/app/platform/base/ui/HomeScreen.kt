package app.platform.base.ui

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.platform.base.BuildConfig
import app.platform.base.core.AppContainer
import app.platform.base.updater.UpdateManager
import app.platform.base.updater.UpdateState
import app.platform.base.updater.changelogTitle
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(container: AppContainer, onOpenChangelog: () -> Unit) {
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
        TextButton(onClick = onOpenChangelog) { Text("История изменений") }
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
