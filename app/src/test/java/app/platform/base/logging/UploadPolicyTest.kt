package app.platform.base.logging

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadPolicyTest {

    @Test
    fun allEventsInABatchHaveTheSameKeys() {
        val plain = AppEvent(
            sessionId = "s",
            deviceId = "d",
            appVersionCode = 1,
            level = "info",
            type = "system",
            message = "m",
            occurredAt = "2027-01-15T08:00:00Z",
        )
        val rich = plain.copy(
            deviceInfo = buildJsonObject { put("model", "x") },
            channel = "beta",
            data = buildJsonObject { put("stack", "y") },
            fingerprint = "abcd",
        )
        val array = Json.parseToJsonElement(EventBatchJson.encode(listOf(plain, rich))).jsonArray
        // PostgREST отвечает 400 «All object keys must match», если ключи объектов в массиве различаются.
        assertEquals(array[0].jsonObject.keys, array[1].jsonObject.keys)
        assertEquals(11, array[0].jsonObject.keys.size)
    }

    @Test
    fun successCodesAreAccepted() {
        assertEquals(SendOutcome.Accepted, UploadPolicy.classify(200))
        assertEquals(SendOutcome.Accepted, UploadPolicy.classify(201))
        assertEquals(SendOutcome.Accepted, UploadPolicy.classify(204))
    }

    @Test
    fun badContentIsRejectedSoItCannotBlockTheQueue() {
        assertEquals(SendOutcome.Rejected(400), UploadPolicy.classify(400))
        assertEquals(SendOutcome.Rejected(422), UploadPolicy.classify(422))
    }

    @Test
    fun authNetworkAndServerErrorsAreRetried() {
        for (code in listOf(401, 403, 404, 408, 429, 500, 502, 503)) {
            assertTrue("код $code", UploadPolicy.classify(code) is SendOutcome.Retry)
        }
    }

    @Test
    fun batchJsonIsAnArrayWithoutServerOwnedFields() {
        val event = AppEvent(
            sessionId = "sess",
            deviceId = "dev",
            appVersionCode = 3,
            level = "error",
            type = "error",
            message = "boom",
            occurredAt = "2027-01-15T08:00:00Z",
        )
        val text = EventBatchJson.encode(listOf(event, event.copy(message = "second")))
        val array = Json.parseToJsonElement(text).jsonArray
        assertEquals(2, array.size)
        val first = array[0].jsonObject
        assertEquals("sess", first["session_id"]!!.jsonPrimitive.content)
        assertEquals(3, first["app_version_code"]!!.jsonPrimitive.int)
        assertEquals("2027-01-15T08:00:00Z", first["occurred_at"]!!.jsonPrimitive.content)
        assertFalse(first.containsKey("user_id"))
        assertFalse(first.containsKey("created_at"))
        assertTrue(first["fingerprint"] is JsonNull)
        assertTrue(first["data"] is JsonNull)
    }
}
