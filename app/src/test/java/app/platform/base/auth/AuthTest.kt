package app.platform.base.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {

    @Test
    fun refreshNeededCloseToExpiry() {
        assertTrue(SessionPolicy.needsRefresh(expiresAtSec = 1000, nowSec = 950))
        assertTrue(SessionPolicy.needsRefresh(expiresAtSec = 1000, nowSec = 940))
        assertTrue(SessionPolicy.needsRefresh(expiresAtSec = 1000, nowSec = 2000))
        assertFalse(SessionPolicy.needsRefresh(expiresAtSec = 1000, nowSec = 900))
    }

    @Test
    fun parsesFullTokenResponse() {
        val body = """{"access_token":"AT","token_type":"bearer","expires_in":3600,"expires_at":5000,
            "refresh_token":"RT","user":{"id":"u1","email":"a@b.c","role":"authenticated"}}"""
        val session = AuthParsing.parseSession(body, nowSec = 1000, fallbackEmail = "x@y.z")
        assertNotNull(session)
        assertEquals("AT", session!!.accessToken)
        assertEquals("RT", session.refreshToken)
        assertEquals(5000L, session.expiresAtSec)
        assertEquals("u1", session.userId)
        assertEquals("a@b.c", session.email)
    }

    @Test
    fun usesExpiresInAndFallbackEmailWhenFieldsMissing() {
        val body = """{"access_token":"AT","refresh_token":"RT","expires_in":100,"user":{"id":"u1"}}"""
        val session = AuthParsing.parseSession(body, nowSec = 1000, fallbackEmail = "x@y.z")
        assertNotNull(session)
        assertEquals(1100L, session!!.expiresAtSec)
        assertEquals("x@y.z", session.email)
    }

    @Test
    fun responseWithoutSessionGivesNull() {
        val unconfirmed = """{"id":"u1","email":"a@b.c","confirmation_sent_at":"2026-12-21T00:00:00Z"}"""
        assertNull(AuthParsing.parseSession(unconfirmed, 1000, "a@b.c"))
        assertNull(AuthParsing.parseSession("not json", 1000, "a@b.c"))
        assertNull(AuthParsing.parseSession("[]", 1000, "a@b.c"))
    }

    @Test
    fun mapsKnownAuthErrors() {
        assertEquals(
            AuthFailure.InvalidCredentials,
            AuthErrorMapper.map(400, """{"error_code":"invalid_credentials","msg":"Invalid login credentials"}"""),
        )
        assertEquals(
            AuthFailure.EmailNotConfirmed,
            AuthErrorMapper.map(400, """{"error_code":"email_not_confirmed","msg":"Email not confirmed"}"""),
        )
        assertEquals(
            AuthFailure.UserExists,
            AuthErrorMapper.map(422, """{"error_code":"user_already_exists","msg":"User already registered"}"""),
        )
        assertEquals(
            AuthFailure.WeakPassword,
            AuthErrorMapper.map(422, """{"error_code":"weak_password","msg":"Password should be longer"}"""),
        )
        assertEquals(
            AuthFailure.InvalidEmail,
            AuthErrorMapper.map(400, """{"error_code":"validation_failed","msg":"Unable to validate email address"}"""),
        )
        assertEquals(AuthFailure.RateLimited, AuthErrorMapper.map(429, "{}"))
    }

    @Test
    fun mapsInviteCodeErrors() {
        assertEquals(AuthFailure.InviteRequired, AuthErrorMapper.map(500, """{"msg":"invite_code_required"}"""))
        assertEquals(AuthFailure.InviteInvalid, AuthErrorMapper.map(500, """{"msg":"invite_code_invalid"}"""))
        assertEquals(
            AuthFailure.InviteInvalid,
            AuthErrorMapper.map(
                500,
                """{"code":500,"error_code":"unexpected_failure","msg":"Database error saving new user"}""",
            ),
        )
    }

    @Test
    fun mapsOtherErrorsToServerOrUnknown() {
        assertEquals(AuthFailure.Server, AuthErrorMapper.map(502, "bad gateway"))
        assertEquals(AuthFailure.Unknown, AuthErrorMapper.map(418, ""))
    }

    @Test
    fun everyFailureHasUserMessage() {
        AuthFailure.values().forEach { assertTrue(it.userMessage().isNotBlank()) }
    }
}
