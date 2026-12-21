package app.platform.base.feedback

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FeedbackRepositoryTest {
    private val calls = ArrayList<String>()
    private var uploadOutcome: ApiOutcome = ApiOutcome.Done
    private var insertOutcome: ApiOutcome = ApiOutcome.Done
    private var listOutcome: ListOutcome = ListOutcome.Body("[]")
    private var networkDown = false
    private var lastInsert: FeedbackInsert? = null
    private var lastUploadPath: String? = null
    private var token: String? = "t"
    private var tokenError: IOException? = null
    private var userId: String? = "u-1"
    private var flushError: Exception? = null

    private val api = object : FeedbackApi {
        override suspend fun uploadScreenshot(path: String, jpeg: ByteArray, accessToken: String): ApiOutcome {
            calls.add("upload")
            lastUploadPath = path
            if (networkDown) throw IOException("offline")
            return uploadOutcome
        }

        override suspend fun insert(insert: FeedbackInsert, accessToken: String): ApiOutcome {
            calls.add("insert")
            lastInsert = insert
            if (networkDown) throw IOException("offline")
            return insertOutcome
        }

        override suspend fun list(userId: String, accessToken: String): ListOutcome {
            calls.add("list")
            if (networkDown) throw IOException("offline")
            return listOutcome
        }
    }

    private val repository = FeedbackRepository(
        api = api,
        userId = { userId },
        accessToken = {
            tokenError?.let { throw it }
            token
        },
        flushEvents = {
            calls.add("flush")
            flushError?.let { throw it }
        },
    )

    private fun draft(hasScreenshot: Boolean = true) =
        FeedbackDraft("f-1", FeedbackKind.BUG, "текст", "sess", 5, hasScreenshot)

    private val jpeg = byteArrayOf(1, 2, 3)

    @Test
    fun orderIsFlushThenScreenshotThenInsert() = runBlocking {
        val result = repository.submit(draft(), jpeg)
        assertEquals(SubmitResult.Sent, result)
        assertEquals(listOf("flush", "upload", "insert"), calls)
        assertEquals("u-1/f-1.jpg", lastUploadPath)
        assertEquals("u-1/f-1.jpg", lastInsert?.screenshotPath)
    }

    @Test
    fun withoutScreenshotNothingIsUploaded() = runBlocking {
        val result = repository.submit(draft(hasScreenshot = false), null)
        assertEquals(SubmitResult.Sent, result)
        assertEquals(listOf("flush", "insert"), calls)
        assertNull(lastInsert?.screenshotPath)
    }

    @Test
    fun actualBytesDecideWhetherThereIsAScreenshot() = runBlocking {
        repository.submit(draft(hasScreenshot = true), null)
        assertNull(lastInsert?.screenshotPath)
        assertTrue(!calls.contains("upload"))
    }

    @Test
    fun screenshotFailureStopsBeforeInsert() = runBlocking {
        uploadOutcome = ApiOutcome.Failed(403)
        val result = repository.submit(draft(), jpeg)
        assertEquals(SubmitResult.Failed("скриншот", 403), result)
        assertTrue(!calls.contains("insert"))
    }

    @Test
    fun insertFailureIsReportedWithCode() = runBlocking {
        insertOutcome = ApiOutcome.Failed(400)
        val result = repository.submit(draft(), jpeg)
        assertEquals(SubmitResult.Failed("обращение", 400), result)
    }

    @Test
    fun networkErrorMeansNoNetwork() = runBlocking {
        networkDown = true
        assertEquals(SubmitResult.NoNetwork, repository.submit(draft(), jpeg))
        assertEquals(SubmitResult.NoNetwork, repository.submit(draft(false), null))
    }

    @Test
    fun notSignedInSendsNothing() = runBlocking {
        token = null
        assertEquals(SubmitResult.NotSignedIn, repository.submit(draft(), jpeg))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun missingUserIdMeansNotSignedIn() = runBlocking {
        userId = null
        assertEquals(SubmitResult.NotSignedIn, repository.submit(draft(), jpeg))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun tokenNetworkErrorMeansNoNetwork() = runBlocking {
        tokenError = IOException("offline")
        assertEquals(SubmitResult.NoNetwork, repository.submit(draft(), jpeg))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun eventFlushFailureDoesNotBlockTheFeedback() = runBlocking {
        flushError = IllegalStateException("boom")
        assertEquals(SubmitResult.Sent, repository.submit(draft(), jpeg))
        assertTrue(calls.contains("insert"))
    }

    @Test
    fun historyIsParsed() = runBlocking {
        listOutcome = ListOutcome.Body("""[{"id":"a","kind":"bug","body":"текст","created_at":"2026-12-21T00:26:42+00:00"}]""")
        val result = repository.history()
        assertEquals("a", (result as HistoryResult.Items).items.single().id)
    }

    @Test
    fun historyServerErrorKeepsCode() = runBlocking {
        listOutcome = ListOutcome.Failed(500)
        assertEquals(HistoryResult.Failed(500), repository.history())
    }

    @Test
    fun historyBrokenJsonIsFailedWithZeroCode() = runBlocking {
        listOutcome = ListOutcome.Body("""{"message":"oops"}""")
        assertEquals(HistoryResult.Failed(0), repository.history())
    }

    @Test
    fun historyNetworkAndAuthStates() = runBlocking {
        networkDown = true
        assertEquals(HistoryResult.NoNetwork, repository.history())
        networkDown = false
        token = null
        assertEquals(HistoryResult.NotSignedIn, repository.history())
    }

    @Test
    fun alreadyExistsIsSuccess() {
        assertEquals(ApiOutcome.Done, FeedbackHttpPolicy.classify(200))
        assertEquals(ApiOutcome.Done, FeedbackHttpPolicy.classify(201))
        assertEquals(ApiOutcome.Done, FeedbackHttpPolicy.classify(409))
        assertEquals(ApiOutcome.Failed(400), FeedbackHttpPolicy.classify(400))
        assertEquals(ApiOutcome.Failed(403), FeedbackHttpPolicy.classify(403))
        assertEquals(ApiOutcome.Failed(503), FeedbackHttpPolicy.classify(503))
    }

    @Test
    fun storageDuplicateIsSuccessInBothForms() {
        val duplicate = """{"statusCode":"409","error":"Duplicate","message":"The resource already exists"}"""
        assertEquals(ApiOutcome.Done, FeedbackHttpPolicy.classifyStorage(400, duplicate))
        assertEquals(ApiOutcome.Done, FeedbackHttpPolicy.classifyStorage(409, ""))
        assertEquals(ApiOutcome.Failed(400), FeedbackHttpPolicy.classifyStorage(400, "invalid mime type"))
        assertEquals(ApiOutcome.Failed(403), FeedbackHttpPolicy.classifyStorage(403, "Unauthorized"))
    }
}
