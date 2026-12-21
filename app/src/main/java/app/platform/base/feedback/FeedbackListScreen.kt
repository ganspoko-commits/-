package app.platform.base.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun FeedbackListScreen(viewModel: FeedbackListViewModel, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        TextButton(onClick = onBack) { Text("Назад") }
        Text("Мои обращения", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        when (val state = viewModel.state) {
            HistoryState.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            is HistoryState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { viewModel.load() }) { Text("Повторить") }
            }
            is HistoryState.Loaded -> {
                if (state.items.isEmpty()) {
                    Text("Вы пока ничего не отправляли.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.items, key = { it.id }) { item -> HistoryItem(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryItem(item: FeedbackItem) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val title = (item.kind?.label ?: "Обращение") + " · " + FeedbackRules.formatCreatedAt(item.createdAt)
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(FeedbackRules.preview(item.body))
            Text("Отправлено", style = MaterialTheme.typography.bodySmall)
        }
    }
}
