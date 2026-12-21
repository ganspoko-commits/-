package app.platform.base.flags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceFeedTest {
    private val row = """{"version":2,"parameters":{"acceleration":4.5},"characters":{"player":{"mass_kg":120},"npc":{"strength":20}}}"""

    @Test fun singleSnapshot() {
        assertEquals(row, balanceEnvelope("[$row]".encodeToByteArray()))
    }

    @Test fun badEnvelopeDoesNotReachInbox() {
        for (text in listOf("[]", "[$row,$row]", "[{}]", "null", row, " ".repeat(65537), "[$row".dropLast(2))) {
            assertTrue(runCatching { balanceEnvelope(text.encodeToByteArray()) }.isFailure)
        }
    }
}
