package app.platform.base.feedback

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Тип обращения. wire совпадает с check feedback_kind_check на сервере. */
enum class FeedbackKind(val wire: String, val label: String) {
    BUG("bug", "Ошибка"),
    IDEA("idea", "Пожелание"),
    ;

    companion object {
        fun fromWire(value: String): FeedbackKind? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * Готовое к отправке обращение. body уже прошёл FeedbackRules.validateBody.
 * id создаёт приложение: повторная отправка того же id не создаёт дубль (сервер отвечает 409).
 */
data class FeedbackDraft(
    val id: String,
    val kind: FeedbackKind,
    val body: String,
    val sessionId: String?,
    val appVersionCode: Int?,
    val hasScreenshot: Boolean,
)

/** Строка истории обращений. Статус тестировщику не показывается. */
data class FeedbackItem(
    val id: String,
    val kind: FeedbackKind?,
    val body: String,
    val createdAt: String,
)

/**
 * Тело POST /rest/v1/feedback. Только 6 колонок, на которые у роли authenticated есть право insert.
 * user_id, status и created_at слать нельзя: сервер ответит 42501 на весь запрос.
 * Все ключи присутствуют всегда, пустые значения идут как null.
 */
@Serializable
data class FeedbackInsert(
    val id: String,
    val kind: String,
    val body: String,
    @SerialName("screenshot_path") val screenshotPath: String?,
    @SerialName("session_id") val sessionId: String?,
    @SerialName("app_version_code") val appVersionCode: Int?,
)

@Serializable
private data class FeedbackRow(
    val id: String,
    val kind: String,
    val body: String,
    @SerialName("created_at") val createdAt: String,
)

sealed interface BodyResult {
    data class Ok(val text: String) : BodyResult
    data object Empty : BodyResult
    data class TooLong(val length: Int) : BodyResult
}

data class ImageSize(val width: Int, val height: Int)

object FeedbackRules {
    /** Совпадает с check feedback_body_len (char_length считает символы Unicode, не UTF-16). */
    const val MAX_BODY = 4000
    const val MAX_IMAGE_SIDE = 1280

    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

    fun validateBody(raw: String): BodyResult {
        val text = raw.trim()
        if (text.isEmpty()) return BodyResult.Empty
        val length = text.codePointCount(0, text.length)
        return if (length > MAX_BODY) BodyResult.TooLong(length) else BodyResult.Ok(text)
    }

    /** Папка скриншота равна user_id: так требует политика screenshots_insert_own и check feedback_shot_own. */
    fun screenshotPath(userId: String, feedbackId: String): String = "$userId/$feedbackId.jpg"

    fun toInsert(draft: FeedbackDraft, userId: String): FeedbackInsert = FeedbackInsert(
        id = draft.id,
        kind = draft.kind.wire,
        body = draft.body,
        screenshotPath = if (draft.hasScreenshot) screenshotPath(userId, draft.id) else null,
        sessionId = draft.sessionId,
        appVersionCode = draft.appVersionCode,
    )

    /** Размер снимка после уменьшения: длинная сторона не больше max, пропорции сохраняются, меньше 1 не бывает. */
    fun scaleSize(width: Int, height: Int, max: Int = MAX_IMAGE_SIDE): ImageSize {
        val longest = maxOf(width, height)
        if (longest <= max) return ImageSize(width, height)
        val factor = max.toDouble() / longest
        return ImageSize(
            width = maxOf(1, Math.round(width * factor).toInt()),
            height = maxOf(1, Math.round(height * factor).toInt()),
        )
    }

    /** Первая непустая строка текста, не длиннее max символов (с «…» в конце, если обрезано). */
    fun preview(body: String, max: Int = 80): String {
        val line = body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
        return if (line.length <= max) line else line.take(max - 1).trimEnd() + "…"
    }

    /** Дата для списка в часовом поясе устройства. Если строку не разобрать, возвращается как есть. */
    fun formatCreatedAt(iso: String, zone: ZoneId = ZoneId.systemDefault()): String = try {
        OffsetDateTime.parse(iso).atZoneSameInstant(zone).format(dateFormat)
    } catch (e: Exception) {
        iso
    }
}

object FeedbackJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeInsert(insert: FeedbackInsert): String =
        json.encodeToString(FeedbackInsert.serializer(), insert)

    /** Ответ GET /rest/v1/feedback?select=id,kind,body,created_at. Неизвестный kind даёт kind = null, не ошибку. */
    fun parseList(text: String): List<FeedbackItem> =
        json.decodeFromString(ListSerializer(FeedbackRow.serializer()), text).map {
            FeedbackItem(id = it.id, kind = FeedbackKind.fromWire(it.kind), body = it.body, createdAt = it.createdAt)
        }
}
