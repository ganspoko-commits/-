package app.platform.base.feedback

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun FeedbackScreen(viewModel: FeedbackViewModel, onClose: () -> Unit) {
    if (viewModel.sent) {
        SentContent(onClose)
    } else {
        FormContent(viewModel, onClose)
    }
}

@Composable
private fun SentContent(onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Обращение отправлено", style = MaterialTheme.typography.headlineSmall)
        Text("Спасибо! Сообщение получено.")
        Button(onClick = onClose) { Text("Закрыть") }
    }
}

@Composable
private fun FormContent(viewModel: FeedbackViewModel, onClose: () -> Unit) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.attachFromUri(context, uri)
    }
    val length = viewModel.text.codePointCount(0, viewModel.text.length)
    val busy = viewModel.sending

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onClose, enabled = !busy) { Text("Назад") }
        Text("Сообщить", style = MaterialTheme.typography.headlineSmall)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FeedbackKind.entries.forEach { option ->
                FilterChip(
                    selected = viewModel.kind == option,
                    onClick = { viewModel.kind = option },
                    label = { Text(option.label) },
                    enabled = !busy,
                )
            }
        }

        OutlinedTextField(
            value = viewModel.text,
            onValueChange = { viewModel.text = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 5,
            label = { Text(if (viewModel.kind == FeedbackKind.BUG) "Что пошло не так?" else "Что улучшить?") },
            isError = length > FeedbackRules.MAX_BODY,
            supportingText = { Text("$length / ${FeedbackRules.MAX_BODY}") },
            enabled = !busy,
        )

        val attachment = viewModel.attachment
        if (attachment != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(
                        bitmap = attachment.preview.asImageBitmap(),
                        contentDescription = "Снимок экрана",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { viewModel.removeAttachment() }, enabled = !busy) { Text("Убрать") }
                        TextButton(
                            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            enabled = !busy,
                        ) { Text("Заменить из галереи") }
                    }
                }
            }
        } else {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy,
            ) { Text("Прикрепить из галереи") }
        }

        Text(
            "К обращению автоматически прикрепляется журнал работы приложения. " +
                "Не пишите пароли и другие секреты. На снимке может быть видна ваша почта.",
            style = MaterialTheme.typography.bodySmall,
        )

        viewModel.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        Button(onClick = { viewModel.send() }, enabled = !busy) {
            Text(if (viewModel.error != null) "Повторить" else "Отправить")
        }
        Spacer(Modifier.height(24.dp))
    }
}
