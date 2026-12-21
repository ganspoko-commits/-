package app.platform.base.feedback

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.platform.base.core.AppLog
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Состояние формы обращения. id обращения создаётся один раз и меняется только при смене вложения:
 * повторная отправка того же обращения (после сбоя сети) не создаёт дубль.
 * В журнал пишется факт отправки и код ошибки, текст обращения не пишется никогда.
 */
class FeedbackViewModel(
    private val repository: FeedbackRepository,
    holder: AttachmentHolder,
    private val sessionId: String,
    private val appVersionCode: Int,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    var kind by mutableStateOf(FeedbackKind.BUG)
    var text by mutableStateOf("")

    var attachment by mutableStateOf(holder.take())
        private set

    var sending by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var sent by mutableStateOf(false)
        private set

    private var draftId = newId()

    fun attachFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val bitmap = ScreenshotCapture.decodeUri(context.applicationContext, uri)
            if (bitmap == null) {
                error = "Не удалось открыть изображение"
                return@launch
            }
            attachment = ScreenshotCapture.prepare(bitmap)
            draftId = newId()
            error = null
        }
    }

    fun removeAttachment() {
        attachment = null
        draftId = newId()
    }

    fun send() {
        if (sending) return
        val body = when (val checked = FeedbackRules.validateBody(text)) {
            is BodyResult.Ok -> checked.text
            BodyResult.Empty -> {
                error = "Опишите проблему или пожелание"
                return
            }
            is BodyResult.TooLong -> {
                error = "Слишком длинный текст: ${checked.length} из ${FeedbackRules.MAX_BODY}"
                return
            }
        }
        val current = attachment
        val draft = FeedbackDraft(draftId, kind, body, sessionId, appVersionCode, current != null)
        sending = true
        error = null
        viewModelScope.launch {
            when (val result = repository.submit(draft, current?.jpeg)) {
                SubmitResult.Sent -> {
                    AppLog.action(
                        "Обращение отправлено",
                        buildJsonObject {
                            put("feedback_id", draft.id)
                            put("kind", draft.kind.wire)
                            put("screenshot", draft.hasScreenshot)
                        },
                    )
                    sent = true
                }
                SubmitResult.NotSignedIn -> error = "Нужно войти заново"
                SubmitResult.NoNetwork ->
                    error = "Нет связи с сервером. Текст сохранён в форме, повторите отправку."
                is SubmitResult.Failed -> {
                    error = "Не удалось отправить (${result.stage}, код ${result.code}). Повторите позже."
                    val message = "Обращение не отправлено: этап «${result.stage}», код ${result.code}"
                    // 400/401/403/422 означают ошибку конфигурации или кода, а не временный сбой.
                    if (result.code in CONFIG_ERRORS) AppLog.e(message) else AppLog.w(message)
                }
            }
            sending = false
        }
    }

    private companion object {
        val CONFIG_ERRORS = setOf(400, 401, 403, 422)
    }
}
