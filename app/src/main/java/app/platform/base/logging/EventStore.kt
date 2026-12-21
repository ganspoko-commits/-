package app.platform.base.logging

import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Событие в очереди вместе с порядковым номером (seq растёт, номер не переиспользуется). */
data class StoredEvent(val seq: Long, val event: AppEvent)

/**
 * Локальная очередь событий до отправки на сервер.
 * Интерфейс отделён от реализации: файловую очередь можно заменить на Room без правок остального кода.
 */
interface EventStore {
    fun append(event: AppEvent)

    /** Самые старые события, не больше limit. */
    fun peek(limit: Int): List<StoredEvent>

    /** Удаляет события с номером не больше seq (после успешной отправки). Новые события остаются. */
    fun removeUpTo(seq: Long)

    fun size(): Int
}

/**
 * Очередь в одном файле: каждая запись начинается с перевода строки, дальше номер, табуляция и JSON.
 * Запись в начале с перевода строки изолирует оборванную строку (например, при крахе процесса).
 * Битые строки пропускаются. При переполнении удаляются самые старые события.
 */
class FileEventStore(
    private val file: File,
    private val maxEvents: Int = DEFAULT_MAX_EVENTS,
    private val clock: () -> Long = { System.currentTimeMillis() },
) : EventStore {
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private var nextSeq = -1L
    private var count = 0

    override fun append(event: AppEvent) {
        synchronized(lock) {
            ensureInit()
            val body = json.encodeToString(AppEvent.serializer(), event)
            file.parentFile?.mkdirs()
            file.appendText("\n" + nextSeq + "\t" + body, Charsets.UTF_8)
            nextSeq++
            count++
            if (count > maxEvents) rewrite(readAll().takeLast(maxEvents))
        }
    }

    override fun peek(limit: Int): List<StoredEvent> {
        synchronized(lock) {
            ensureInit()
            return readAll().take(limit)
        }
    }

    override fun removeUpTo(seq: Long) {
        synchronized(lock) {
            ensureInit()
            if (!file.exists()) return
            rewrite(readAll().filter { it.seq > seq })
        }
    }

    override fun size(): Int {
        synchronized(lock) {
            ensureInit()
            return readAll().size
        }
    }

    private fun ensureInit() {
        if (nextSeq >= 0) return
        val all = readAll()
        count = all.size
        nextSeq = maxOf((all.lastOrNull()?.seq ?: 0L) + 1, clock())
    }

    private fun readAll(): List<StoredEvent> {
        if (!file.exists()) return emptyList()
        val result = ArrayList<StoredEvent>()
        file.forEachLine(Charsets.UTF_8) { line ->
            if (line.isBlank()) return@forEachLine
            val seq = line.substringBefore('\t').toLongOrNull() ?: return@forEachLine
            val body = line.substringAfter('\t', "")
            try {
                result.add(StoredEvent(seq, json.decodeFromString(AppEvent.serializer(), body)))
            } catch (e: Exception) {
                // Битая строка пропускается, остальная очередь остаётся рабочей.
            }
        }
        return result
    }

    private fun rewrite(events: List<StoredEvent>) {
        val text = StringBuilder()
        for (stored in events) {
            text.append('\n').append(stored.seq).append('\t')
                .append(json.encodeToString(AppEvent.serializer(), stored.event))
        }
        val tmp = File(file.path + ".tmp")
        file.parentFile?.mkdirs()
        tmp.writeText(text.toString(), Charsets.UTF_8)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        count = events.size
    }

    companion object {
        const val DEFAULT_MAX_EVENTS = 1000
    }
}
