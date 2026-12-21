package app.platform.base.logging

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

/**
 * Собирает события, чистит их от конфиденциального и кладёт в локальную очередь.
 * Привязка к версии, каналу, устройству и сессии (один запуск процесса) добавляется здесь.
 * Сбой самого журнала никогда не должен ломать приложение, поэтому исключения проглатываются.
 * ВАЖНО: код отправки не должен писать события уровня error о собственных сбоях сети: это вызовет цикл.
 */
class EventLogger(
    private val store: EventStore,
    private val deviceId: String,
    private val deviceInfo: JsonObject?,
    private val appVersionCode: Int,
    private val channel: String,
    private val minLevel: () -> LogLevel,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    val sessionId: String = UUID.randomUUID().toString()

    /** Вызывается после записи события error/fatal: сюда подключается досрочная отправка. */
    @Volatile
    var onUrgent: (() -> Unit)? = null

    fun action(message: String, data: JsonObject? = null) =
        log(LogLevel.INFO, EventType.ACTION, message, data)

    fun system(message: String, level: LogLevel = LogLevel.INFO, data: JsonObject? = null) =
        log(level, EventType.SYSTEM, message, data)

    fun error(message: String, error: Throwable? = null, data: JsonObject? = null) =
        log(LogLevel.ERROR, EventType.ERROR, message, data, error)

    /** Краш: пишется всегда, независимо от настроенного уровня. */
    fun crash(threadName: String, error: Throwable) =
        log(LogLevel.FATAL, EventType.CRASH, "Крах в потоке $threadName", null, error)

    fun log(
        level: LogLevel,
        type: EventType,
        message: String,
        data: JsonObject? = null,
        error: Throwable? = null,
    ) {
        val isCrash = type == EventType.CRASH
        if (!isCrash && !level.atLeast(minLevel())) return
        try {
            store.append(buildEvent(level, type, message, data, error))
        } catch (e: Exception) {
            return
        }
        if (!isCrash && (type == EventType.ERROR || level.atLeast(LogLevel.ERROR))) {
            try {
                onUrgent?.invoke()
            } catch (e: Exception) {
                // Досрочная отправка не удалась: события остались в очереди, уйдут по расписанию.
            }
        }
    }

    private fun buildEvent(
        level: LogLevel,
        type: EventType,
        message: String,
        data: JsonObject?,
        error: Throwable?,
    ): AppEvent {
        val fullMessage = if (error != null) {
            message + ": " + error.javaClass.simpleName + ": " + (error.message ?: "")
        } else {
            message
        }
        val extra = LinkedHashMap<String, JsonElement>()
        if (data != null) {
            for ((key, value) in data) extra[key] = value
        }
        if (error != null) {
            extra["exception"] = JsonPrimitive(error.javaClass.name)
            extra["stack"] = JsonArray(error.stackTrace.take(MAX_STACK_LINES).map { JsonPrimitive(it.toString()) })
        }
        val isErrorType = type == EventType.ERROR || type == EventType.CRASH
        val fingerprint = when {
            isErrorType && error != null -> Fingerprint.of(error)
            isErrorType -> Fingerprint.of("log-error", listOf(NUMBERS.replace(message, "#")))
            else -> null
        }
        return AppEvent(
            sessionId = sessionId,
            deviceId = deviceId,
            deviceInfo = deviceInfo,
            appVersionCode = appVersionCode,
            channel = channel.ifBlank { null },
            level = level.wire,
            type = type.wire,
            message = Redactor.clean(fullMessage),
            data = if (extra.isEmpty()) null else Redactor.cleanData(JsonObject(extra)),
            fingerprint = fingerprint,
            occurredAt = Iso.format(clock()),
        )
    }

    private companion object {
        const val MAX_STACK_LINES = 15
        val NUMBERS = Regex("[0-9]+")
    }
}
