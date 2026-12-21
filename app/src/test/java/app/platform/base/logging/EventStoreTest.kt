package app.platform.base.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EventStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(): File = File(tmp.root, "events.queue")

    private fun event(message: String) = AppEvent(
        sessionId = "s",
        deviceId = "d",
        appVersionCode = 3,
        level = LogLevel.INFO.wire,
        type = EventType.ACTION.wire,
        message = message,
        occurredAt = "2026-12-21T00:00:00Z",
    )

    @Test
    fun appendAndPeekKeepOrder() {
        val store = FileEventStore(file())
        store.append(event("a"))
        store.append(event("b"))
        store.append(event("c"))
        assertEquals(listOf("a", "b", "c"), store.peek(10).map { it.event.message })
        assertEquals(listOf("a", "b"), store.peek(2).map { it.event.message })
        assertEquals(3, store.size())
    }

    @Test
    fun removeUpToDropsOnlyOlderEvents() {
        val store = FileEventStore(file())
        store.append(event("a"))
        store.append(event("b"))
        val sent = store.peek(2)
        store.append(event("c"))
        store.removeUpTo(sent.last().seq)
        assertEquals(listOf("c"), store.peek(10).map { it.event.message })
    }

    @Test
    fun overflowDropsOldestEvents() {
        val store = FileEventStore(file(), maxEvents = 5)
        for (i in 0 until 8) store.append(event("m$i"))
        assertEquals(5, store.size())
        assertEquals(listOf("m3", "m4", "m5", "m6", "m7"), store.peek(10).map { it.event.message })
    }

    @Test
    fun queueSurvivesRestartAndKeepsSequenceGrowing() {
        val first = FileEventStore(file())
        first.append(event("a"))
        first.append(event("b"))
        val lastSeqBefore = first.peek(10).last().seq

        val second = FileEventStore(file())
        assertEquals(2, second.size())
        second.append(event("c"))
        val all = second.peek(10)
        assertEquals(listOf("a", "b", "c"), all.map { it.event.message })
        assertTrue(all.last().seq > lastSeqBefore)
    }

    @Test
    fun corruptLinesAreSkipped() {
        file().writeText("not a line\n12\t{broken\n")
        val store = FileEventStore(file())
        store.append(event("ok"))
        assertEquals(listOf("ok"), store.peek(10).map { it.event.message })
    }

    @Test
    fun truncatedLastLineDoesNotBreakNextAppend() {
        val store = FileEventStore(file())
        store.append(event("a"))
        file().appendText("\n99\t{\"session_id\":\"s\"")
        val restarted = FileEventStore(file())
        restarted.append(event("b"))
        assertEquals(listOf("a", "b"), restarted.peek(10).map { it.event.message })
    }

    @Test
    fun specialCharactersInMessageSurviveRoundTrip() {
        val store = FileEventStore(file())
        store.append(event("строка 1\nстрока 2\tс табом \"в кавычках\""))
        assertEquals("строка 1\nстрока 2\tс табом \"в кавычках\"", store.peek(1).single().event.message)
    }
}
