package app.platform.base.logging

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException

/** Итог отправки одной пачки событий. */
sealed interface SendOutcome {
    /** Сервер принял пачку (2xx): её можно удалить из очереди. */
    data object Accepted : SendOutcome

    /** Сервер отверг содержимое (400/422): повтор бессмыслен, пачка отбрасывается, иначе она заблокирует очередь. */
    data class Rejected(val code: Int) : SendOutcome

    /** Временный сбой (нет сети, 401/403, 5xx и прочее): пачка остаётся в очереди. */
    data class Retry(val reason: String) : SendOutcome
}

/** Транспорт отправки. Реализация сама ничего не пишет в журнал событий (иначе возможен цикл). */
interface EventSender {
    /** IOException допустим и трактуется как Retry. */
    suspend fun send(events: List<AppEvent>, accessToken: String): SendOutcome
}

/** Политика ответов сервера на вставку в events. */
object UploadPolicy {
    fun classify(code: Int): SendOutcome = when (code) {
        in 200..299 -> SendOutcome.Accepted
        400, 422 -> SendOutcome.Rejected(code)
        else -> SendOutcome.Retry("код $code")
    }
}

/**
 * JSON-тело для POST /rest/v1/events: массив объектов. Во всех объектах одинаковый набор ключей
 * (неизвестные значения передаются как null): иначе PostgREST отвечает 400 «All object keys must match».
 * user_id и created_at не передаются, их ставит сервер.
 */
object EventBatchJson {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
    }

    fun encode(events: List<AppEvent>): String =
        json.encodeToString(ListSerializer(AppEvent.serializer()), events)
}

sealed interface FlushResult {
    /** Очередь пуста (или стала пустой). */
    data class Done(val sent: Int, val dropped: Int) : FlushResult

    /** Пользователь не вошёл: события остаются в очереди до входа. */
    data object NotSignedIn : FlushResult

    /** Остались неотправленные события: повторить позже. */
    data class Retry(val sent: Int, val dropped: Int) : FlushResult
}

/**
 * Отправляет накопленные события пачками. Одновременно работает только один flush.
 * Удаление из очереди идёт по номеру последнего события пачки, поэтому события,
 * добавленные во время отправки, не теряются.
 * Правило: этот класс не пишет в EventLogger и не вызывает AppLog.e/w (сбой отправки не должен порождать новые события).
 */
class EventUploader(
    private val store: EventStore,
    private val sender: EventSender,
    /** null: не вошёл. IOException: нет связи, повторить позже. */
    private val accessToken: suspend () -> String?,
    private val onRejected: (code: Int, count: Int) -> Unit = { _, _ -> },
    private val batchSize: Int = DEFAULT_BATCH_SIZE,
    private val maxBatchesPerFlush: Int = DEFAULT_MAX_BATCHES,
) {
    private val mutex = Mutex()

    suspend fun flush(): FlushResult = mutex.withLock {
        var sent = 0
        var dropped = 0
        var batches = 0
        while (batches < maxBatchesPerFlush) {
            val batch = store.peek(batchSize)
            if (batch.isEmpty()) return@withLock FlushResult.Done(sent, dropped)

            val token: String? = try {
                accessToken()
            } catch (e: IOException) {
                return@withLock FlushResult.Retry(sent, dropped)
            }
            if (token == null) return@withLock FlushResult.NotSignedIn

            val outcome: SendOutcome = try {
                sender.send(batch.map { it.event }, token)
            } catch (e: IOException) {
                SendOutcome.Retry("нет связи")
            }
            when (outcome) {
                is SendOutcome.Accepted -> {
                    store.removeUpTo(batch.last().seq)
                    sent += batch.size
                }
                is SendOutcome.Rejected -> {
                    store.removeUpTo(batch.last().seq)
                    dropped += batch.size
                    onRejected(outcome.code, batch.size)
                }
                is SendOutcome.Retry -> return@withLock FlushResult.Retry(sent, dropped)
            }
            batches++
        }
        if (store.peek(1).isEmpty()) FlushResult.Done(sent, dropped) else FlushResult.Retry(sent, dropped)
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 50
        const val DEFAULT_MAX_BATCHES = 20
    }
}
