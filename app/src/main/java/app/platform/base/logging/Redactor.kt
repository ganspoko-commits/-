package app.platform.base.logging

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Вырезает конфиденциальное из текста и данных события до записи в очередь:
 * почты, токены (JWT, Bearer), ключи Supabase, пароли и коды приглашения, длинные случайные строки.
 * Лучше убрать лишнее, чем отправить секрет: проверка консервативная.
 */
object Redactor {
    const val MAX_MESSAGE = 1000
    const val MAX_DATA_BYTES = 4096
    private const val MAX_DATA_STRING = 300

    private val SENSITIVE_KEY = Regex("(?i)password|passwd|pwd|token|secret|authorization|invite|api_?key|e-?mail|cookie")
    private val KEY_VALUE = Regex("(?i)\\b(password|passwd|pwd|token|secret|invite_code|api_?key|authorization)\\b\\s*[=:]\\s*\\S+")
    private val JWT = Regex("eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]*")
    private val BEARER = Regex("(?i)bearer\\s+\\S+")
    private val SUPABASE_KEY = Regex("sb_[A-Za-z]+_[A-Za-z0-9_-]+")
    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val LONG_TOKEN = Regex("[A-Za-z0-9+/_-]{32,}={0,2}")

    fun clean(text: String, maxLen: Int = MAX_MESSAGE): String {
        var s = text
        s = KEY_VALUE.replace(s) { it.groupValues[1] + "=[redacted]" }
        s = JWT.replace(s, "[redacted]")
        s = BEARER.replace(s, "Bearer [redacted]")
        s = SUPABASE_KEY.replace(s, "[redacted]")
        s = EMAIL.replace(s, "[email]")
        s = LONG_TOKEN.replace(s, "[redacted]")
        return if (s.length > maxLen) s.take(maxLen) + "…" else s
    }

    /** Чистит данные события. Если после очистки данных больше maxBytes, вместо них остаётся {"truncated": true}. */
    fun cleanData(data: JsonObject, maxBytes: Int = MAX_DATA_BYTES): JsonObject {
        val cleaned = cleanObject(data)
        val size = cleaned.toString().toByteArray(Charsets.UTF_8).size
        return if (size > maxBytes) JsonObject(mapOf("truncated" to JsonPrimitive(true))) else cleaned
    }

    private fun cleanObject(obj: JsonObject): JsonObject =
        JsonObject(
            obj.mapValues { entry ->
                if (SENSITIVE_KEY.containsMatchIn(entry.key)) {
                    JsonPrimitive("[redacted]")
                } else {
                    cleanElement(entry.value)
                }
            },
        )

    private fun cleanElement(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> cleanObject(element)
        is JsonArray -> JsonArray(element.map { cleanElement(it) })
        is JsonPrimitive -> if (element.isString) JsonPrimitive(clean(element.content, MAX_DATA_STRING)) else element
    }
}
