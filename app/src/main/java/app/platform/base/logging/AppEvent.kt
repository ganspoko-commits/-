package app.platform.base.logging

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.time.Instant

/** Уровни важности. Значения wire совпадают с CHECK в таблице events. */
enum class LogLevel(val wire: String) {
    DEBUG("debug"),
    INFO("info"),
    WARN("warn"),
    ERROR("error"),
    FATAL("fatal"),
    ;

    fun atLeast(min: LogLevel): Boolean = ordinal >= min.ordinal

    companion object {
        fun fromWire(value: String?): LogLevel? = values().firstOrNull { it.wire == value }
    }
}

/** Типы событий. Значения wire совпадают с CHECK в таблице events. */
enum class EventType(val wire: String) {
    ACTION("action"),
    SYSTEM("system"),
    ERROR("error"),
    CRASH("crash"),
}

/**
 * Одна строка таблицы events («-свалка»). user_id и created_at ставит сервер, с клиента их слать нельзя.
 * Поля null и значения по умолчанию в JSON не попадают.
 */
@Serializable
data class AppEvent(
    @SerialName("session_id") val sessionId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("device_info") val deviceInfo: JsonObject? = null,
    @SerialName("app_version_code") val appVersionCode: Int,
    val channel: String? = null,
    val level: String,
    val type: String,
    val message: String,
    val data: JsonObject? = null,
    val fingerprint: String? = null,
    @SerialName("occurred_at") val occurredAt: String,
)

object Iso {
    /** Время в формате ISO-8601 UTC, который принимает Postgres (timestamptz). */
    fun format(epochMillis: Long): String = Instant.ofEpochMilli(epochMillis).toString()
}
