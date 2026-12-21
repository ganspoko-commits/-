package app.platform.base.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashHandlerTest {

    @Test
    fun crashIsStoredAndPreviousHandlerStillRuns() {
        val store = InMemoryEventStore()
        val logger = EventLogger(
            store = store,
            deviceId = "dev",
            deviceInfo = null,
            appVersionCode = 3,
            channel = "beta",
            minLevel = { LogLevel.INFO },
        )
        var previousCalled = false
        val previous = Thread.UncaughtExceptionHandler { _, _ -> previousCalled = true }

        CrashHandler(logger, previous).uncaughtException(Thread.currentThread(), IllegalStateException("boom"))

        val event = store.events.single().event
        assertEquals("crash", event.type)
        assertEquals("fatal", event.level)
        assertNotNull(event.fingerprint)
        assertTrue(event.message.contains("IllegalStateException: boom"))
        assertTrue(previousCalled)
    }

    @Test
    fun crashIsRecordedEvenWhenLevelIsHigherThanFatalWouldNeed() {
        val store = InMemoryEventStore()
        val logger = EventLogger(
            store = store,
            deviceId = "dev",
            deviceInfo = null,
            appVersionCode = 3,
            channel = "beta",
            minLevel = { LogLevel.FATAL },
        )
        CrashHandler(logger, null).uncaughtException(Thread.currentThread(), RuntimeException("x"))
        assertEquals(1, store.size())
    }
}
