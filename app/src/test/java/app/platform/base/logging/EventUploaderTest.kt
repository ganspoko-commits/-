package app.platform.base.logging

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class EventUploaderTest {
    private val store = InMemoryEventStore()
    private val sentBatches = ArrayList<List<AppEvent>>()
    private val rejected = ArrayList<Pair<Int, Int>>()
    private val outcomes = ArrayList<SendOutcome>()
    private var token: String? = "t"
    private var tokenError: IOException? = null
    private var sendError: IOException? = null

    private val sender = object : EventSender {
        override suspend fun send(events: List<AppEvent>, accessToken: String): SendOutcome {
            sendError?.let { throw it }
            sentBatches.add(events)
            return if (outcomes.isEmpty()) SendOutcome.Accepted else outcomes.removeAt(0)
        }
    }

    private fun uploader(batchSize: Int = 50, maxBatches: Int = 20) = EventUploader(
        store = store,
        sender = sender,
        accessToken = {
            tokenError?.let { throw it }
            token
        },
        onRejected = { code, count -> rejected.add(code to count) },
        batchSize = batchSize,
        maxBatchesPerFlush = maxBatches,
    )

    private fun fill(count: Int) {
        for (i in 1..count) {
            store.append(
                AppEvent(
                    sessionId = "s",
                    deviceId = "d",
                    appVersionCode = 1,
                    level = "info",
                    type = "system",
                    message = "m$i",
                    occurredAt = "2027-01-15T08:00:00Z",
                ),
            )
        }
    }

    @Test
    fun sendsInBatchesOfFiftyAndEmptiesQueue() = runBlocking {
        fill(120)
        val result = uploader().flush()
        assertEquals(FlushResult.Done(120, 0), result)
        assertEquals(listOf(50, 50, 20), sentBatches.map { it.size })
        assertEquals(0, store.size())
    }

    @Test
    fun emptyQueueDoesNotTouchNetwork() = runBlocking {
        val result = uploader().flush()
        assertEquals(FlushResult.Done(0, 0), result)
        assertTrue(sentBatches.isEmpty())
    }

    @Test
    fun rejectedBatchIsDroppedAndNextOneIsStillSent() = runBlocking {
        fill(60)
        outcomes.add(SendOutcome.Rejected(400))
        val result = uploader().flush()
        assertEquals(FlushResult.Done(10, 50), result)
        assertEquals(listOf(400 to 50), rejected)
        assertEquals(0, store.size())
    }

    @Test
    fun temporaryFailureKeepsEvents() = runBlocking {
        fill(10)
        outcomes.add(SendOutcome.Retry("код 503"))
        val result = uploader().flush()
        assertEquals(FlushResult.Retry(0, 0), result)
        assertEquals(10, store.size())
    }

    @Test
    fun networkErrorFromSenderKeepsEvents() = runBlocking {
        fill(10)
        sendError = IOException("offline")
        val result = uploader().flush()
        assertEquals(FlushResult.Retry(0, 0), result)
        assertEquals(10, store.size())
    }

    @Test
    fun notSignedInKeepsEventsAndSendsNothing() = runBlocking {
        fill(10)
        token = null
        val result = uploader().flush()
        assertEquals(FlushResult.NotSignedIn, result)
        assertEquals(10, store.size())
        assertTrue(sentBatches.isEmpty())
    }

    @Test
    fun tokenNetworkErrorMeansRetry() = runBlocking {
        fill(10)
        tokenError = IOException("offline")
        val result = uploader().flush()
        assertEquals(FlushResult.Retry(0, 0), result)
        assertEquals(10, store.size())
    }

    @Test
    fun failureAfterSuccessfulBatchKeepsOnlyTheRest() = runBlocking {
        fill(60)
        outcomes.add(SendOutcome.Accepted)
        outcomes.add(SendOutcome.Retry("код 500"))
        val result = uploader().flush()
        assertEquals(FlushResult.Retry(50, 0), result)
        assertEquals(10, store.size())
        assertEquals("m51", store.events.first().event.message)
    }

    @Test
    fun stopsAfterMaxBatchesAndAsksForRetry() = runBlocking {
        fill(50)
        val result = uploader(batchSize = 10, maxBatches = 2).flush()
        assertEquals(FlushResult.Retry(20, 0), result)
        assertEquals(30, store.size())
    }
}
