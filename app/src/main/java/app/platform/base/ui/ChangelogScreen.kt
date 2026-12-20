package app.platform.base.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.platform.base.BuildConfig
import app.platform.base.updater.Release
import app.platform.base.updater.UpdateManager

@Composable
fun ChangelogScreen(manager: UpdateManager, onBack: () -> Unit) {
    val history by manager.history.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        TextButton(onClick = onBack) { Text("Назад") }
        Text("История изменений", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        if (history.isEmpty()) {
            Text("Данных пока нет. Вернитесь назад: проверка обновлений загрузит список.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(history, key = { it.id }) { release -> ReleaseItem(release) }
            }
        }
    }
}

@Composable
private fun ReleaseItem(release: Release) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val installed = if (release.versionCode == BuildConfig.VERSION_CODE) " · установлена" else ""
        Text(
            "${release.versionName} (${release.versionCode})$installed",
            style = MaterialTheme.typography.titleMedium,
        )
        release.createdAt?.take(10)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        Text(release.changelog?.trim().takeUnless { it.isNullOrEmpty() } ?: "Без описания")
    }
}
