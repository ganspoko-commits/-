package app.platform.base.logging

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactorTest {

    @Test
    fun hidesEmails() {
        assertEquals("вход [email] ok", Redactor.clean("вход a.b@example.com ok"))
    }

    @Test
    fun hidesJwtAndBearer() {
        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.abc123"
        val result = Redactor.clean("Authorization: Bearer $jwt и ещё $jwt")
        assertFalse(result.contains("eyJ"))
    }

    @Test
    fun hidesSupabaseKeys() {
        assertEquals("key [redacted]", Redactor.clean("key sb_secret_AbCdEf123456"))
    }

    @Test
    fun hidesKeyValueSecrets() {
        assertEquals(
            "password=[redacted] invite_code=[redacted]",
            Redactor.clean("password=hunter2 invite_code: ABCD1234"),
        )
    }

    @Test
    fun hidesLongTokensButKeepsNormalText() {
        val token = "a1B2c3D4e5F6g7H8i9J0k1L2m3N4o5P6q7R8"
        assertEquals("[redacted]", Redactor.clean(token))
        assertEquals("Версия 0.1.3 установлена", Redactor.clean("Версия 0.1.3 установлена"))
    }

    @Test
    fun truncatesLongMessage() {
        val result = Redactor.clean("word ".repeat(1000))
        assertEquals(Redactor.MAX_MESSAGE + 1, result.length)
        assertTrue(result.endsWith("…"))
    }

    @Test
    fun cleanDataRedactsSensitiveKeysAndNestedValues() {
        val data = buildJsonObject {
            put("email", "a@b.co")
            put("step", "download")
            put("count", 3)
            putJsonObject("nested") {
                put("password", "x")
                put("code", 5)
            }
        }
        val result = Redactor.cleanData(data)
        assertEquals("[redacted]", result["email"]!!.jsonPrimitive.content)
        assertEquals("download", result["step"]!!.jsonPrimitive.content)
        assertEquals(3, result["count"]!!.jsonPrimitive.int)
        val nested = result["nested"]!!.jsonObject
        assertEquals("[redacted]", nested["password"]!!.jsonPrimitive.content)
        assertEquals(5, nested["code"]!!.jsonPrimitive.int)
    }

    @Test
    fun oversizedDataIsReplacedWithTruncatedMarker() {
        val data = buildJsonObject {
            for (i in 0 until 100) put("field$i", "word ".repeat(100))
        }
        val result = Redactor.cleanData(data)
        assertEquals(1, result.size)
        assertTrue(result["truncated"]!!.jsonPrimitive.boolean)
    }
}
