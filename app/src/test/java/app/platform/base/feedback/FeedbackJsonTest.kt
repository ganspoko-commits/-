package app.platform.base.feedback

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class FeedbackJsonTest {

    private fun draft(hasScreenshot: Boolean, sessionId: String? = "sess", version: Int? = 5) =
        FeedbackDraft("f-1", FeedbackKind.BUG, "кнопка не нажимается", sessionId, version, hasScreenshot)

    @Test
    fun insertBodyHasExactlyTheSixAllowedKeys() {
        val text = FeedbackJson.encodeInsert(FeedbackRules.toInsert(draft(true), "u-1"))
        val obj = Json.parseToJsonElement(text).jsonObject
        assertEquals(
            setOf("id", "kind", "body", "screenshot_path", "session_id", "app_version_code"),
            obj.keys,
        )
        assertEquals("u-1/f-1.jpg", obj["screenshot_path"]!!.jsonPrimitive.content)
        assertEquals(5, obj["app_version_code"]!!.jsonPrimitive.int)
    }

    @Test
    fun serverOwnedColumnsAreNeverSent() {
        val text = FeedbackJson.encodeInsert(FeedbackRules.toInsert(draft(true), "u-1"))
        val keys = Json.parseToJsonElement(text).jsonObject.keys
        assertFalse(keys.contains("user_id"))
        assertFalse(keys.contains("status"))
        assertFalse(keys.contains("created_at"))
    }

    @Test
    fun emptyValuesAreExplicitNulls() {
        val text = FeedbackJson.encodeInsert(FeedbackRules.toInsert(draft(false, sessionId = null, version = null), "u-1"))
        val obj = Json.parseToJsonElement(text).jsonObject
        assertEquals(6, obj.keys.size)
        assertTrue(obj["screenshot_path"] is JsonNull)
        assertTrue(obj["session_id"] is JsonNull)
        assertTrue(obj["app_version_code"] is JsonNull)
    }

    @Test
    fun listIsParsedAndUnknownFieldsAreIgnored() {
        val items = FeedbackJson.parseList(
            """[{"id":"a","kind":"bug","body":"текст","created_at":"2026-12-21T00:26:42+00:00","status":"new"},
               {"id":"b","kind":"idea","body":"ещё","created_at":"2026-12-20T10:00:00+00:00"}]""",
        )
        assertEquals(2, items.size)
        assertEquals("a", items[0].id)
        assertEquals(FeedbackKind.BUG, items[0].kind)
        assertEquals(FeedbackKind.IDEA, items[1].kind)
        assertEquals("2026-12-21T00:26:42+00:00", items[0].createdAt)
    }

    @Test
    fun unknownKindIsNullNotAnError() {
        val items = FeedbackJson.parseList("""[{"id":"a","kind":"question","body":"x","created_at":"2026-12-21T00:26:42+00:00"}]""")
        assertNull(items.single().kind)
    }

    @Test
    fun emptyListIsEmpty() {
        assertTrue(FeedbackJson.parseList("[]").isEmpty())
    }

    @Test
    fun brokenJsonThrowsSerializationException() {
        try {
            FeedbackJson.parseList("""{"message":"error"}""")
            fail("ожидалась SerializationException")
        } catch (e: SerializationException) {
            // ожидаемо: репозиторий превратит это в понятную ошибку
        }
    }
}
