package app.platform.base.logging

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventLoggerTest {
    private val store = InMemoryEventStore()
    private var level = LogLevel.INFO

    private fun logger(target: EventStore = store) = EventLogger(
        store = target,
        deviceId = "dev",
        deviceInfo = null,
        appVersionCode = 3,
        channel = "beta",
        minLevel = { level },
        clock = { 1_800_000_000_000L },
    )

    @Test
    fun eventsBelowConfiguredLevelAreDropped() {
        val logger = logger()
        logger.log(LogLevel.DEBUG, EventType.SYSTEM, "x")
        assertEquals(0, store.size())
        level = LogLevel.DEBUG
        logger.log(LogLevel.DEBUG, EventType.SYSTEM, "x")
        assertEquals(1, store.size())
    }

    @Test
    fun errorGetsFingerprintStackAndTriggersUrgentCallback() {
        var urgent = 0
        val logger = logger()
        logger.onUrgent = { urgent++ }
        logger.error("Сбой загрузки", RuntimeException("boom"))
        val event = store.events.single().event
        assertEquals("error", event.type)
        assertEquals("error", event.level)
        assertEquals("Сбой загрузки: RuntimeException: boom", event.message)
        assertNotNull(event.fingerprint)
        assertEquals(16, event.fingerprint!!.length)
        assertEquals("java.lang.RuntimeException", event.data!!["exception"]!!.jsonPrimitive.content)
        assertTrue(event.data!!["stack"]!!.jsonArray.isNotEmpty())
        assertEquals(1, urgent)
    }

    @Test
    fun errorWithoutThrowableIgnoresNumbersInFingerprint() {
        val logger = logger()
        logger.error("Код 404")
        logger.error("Код 500")
        val fingerprints = store.events.map { it.event.fingerprint }
        assertNotNull(fingerprints[0])
        assertEquals(fingerprints[0], fingerprints[1])
    }

    @Test
    fun secretsAreRedactedInMessageAndData() {
        val logger = logger()
        logger.action(
            "вход a@b.co",
            buildJsonObject {
                put("password", "x")
                put("step", "login")
            },
        )
        val event = store.events.single().event
        assertEquals("вход [email]", event.message)
        assertEquals("[redacted]", event.data!!["password"]!!.jsonPrimitive.content)
        assertEquals("login", event.data!!["step"]!!.jsonPrimitive.content)
    }

    @Test
    fun eventsCarryVersionChannelDeviceAndStableSession() {
        val logger = logger()
        logger.action("one")
        logger.action("two")
        val first = store.events[0].event
        val second = store.events[1].event
        assertEquals(3, first.appVersionCode)
        assertEquals("beta", first.channel)
        assertEquals("dev", first.deviceId)
        assertEquals("2027-01-15T08:00:00Z", first.occurredAt)
        assertEquals(first.sessionId, second.sessionId)
        assertEquals(logger.sessionId, first.sessionId)
    }

    @Test
    fun failingStoreDoesNotBreakTheApp() {
        val broken = object : EventStore {
            override fun append(event: AppEvent) = throw IllegalStateException("disk full")
            override fun peek(limit: Int): List<StoredEvent> = emptyList()
            override fun removeUpTo(seq: Long) {}
            override fun size(): Int = 0
        }
        logger(broken).action("ничего не должно упасть")
    }
}
