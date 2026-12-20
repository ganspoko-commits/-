package app.platform.base.auth

import app.platform.base.core.AppLog
import app.platform.base.core.SupabaseHttp
import app.platform.base.core.nowSec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

sealed interface AuthResult {
    data object Success : AuthResult
    data object ConfirmEmail : AuthResult
    data object NoNetwork : AuthResult
    data class Failure(val reason: AuthFailure) : AuthResult
}

/** Вход, регистрация по коду приглашения, обновление токена и выход (Supabase Auth, REST). */
class AuthRepository(
    private val http: SupabaseHttp,
    private val store: SessionStore,
) {
    private val _session = MutableStateFlow(store.load())
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val refreshMutex = Mutex()

    suspend fun signIn(email: String, password: String): AuthResult {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
        }
        val request = http.request("/auth/v1/token?grant_type=password")
            .post(jsonBody(body.toString()))
            .build()
        return try {
            http.call(request) { r -> handleTokenResponse(r.code, r.body?.string().orEmpty(), email, false) }
        } catch (e: IOException) {
            AuthResult.NoNetwork
        }
    }

    suspend fun signUp(email: String, password: String, inviteCode: String): AuthResult {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
            putJsonObject("data") {
                put("invite_code", inviteCode.trim())
            }
        }
        val request = http.request("/auth/v1/signup")
            .post(jsonBody(body.toString()))
            .build()
        return try {
            http.call(request) { r -> handleTokenResponse(r.code, r.body?.string().orEmpty(), email, true) }
        } catch (e: IOException) {
            AuthResult.NoNetwork
        }
    }

    /**
     * Возвращает действующий access token, при необходимости обновляя его.
     * null: пользователь не вошёл или сессия отозвана (тогда она сбрасывается).
     * IOException: нет связи, сессия остаётся, можно повторить позже.
     */
    suspend fun validAccessToken(): String? = refreshMutex.withLock {
        val current = _session.value ?: return@withLock null
        if (!SessionPolicy.needsRefresh(current.expiresAtSec, nowSec())) {
            return@withLock current.accessToken
        }
        refreshLocked(current)
    }

    suspend fun signOut() {
        val current = _session.value
        clearLocal()
        if (current == null) return
        try {
            val request = http.request("/auth/v1/logout", current.accessToken)
                .post(ByteArray(0).toRequestBody())
                .build()
            http.call(request) { }
        } catch (e: Exception) {
            AppLog.w("Серверный выход не выполнен, локальная сессия уже сброшена", e)
        }
    }

    private suspend fun refreshLocked(current: Session): String? {
        val body = buildJsonObject { put("refresh_token", current.refreshToken) }
        val request = http.request("/auth/v1/token?grant_type=refresh_token")
            .post(jsonBody(body.toString()))
            .build()
        return http.call(request) { r ->
            val text = r.body?.string().orEmpty()
            if (r.isSuccessful) {
                val refreshed = AuthParsing.parseSession(text, nowSec(), current.email)
                if (refreshed != null) {
                    apply(refreshed)
                    refreshed.accessToken
                } else {
                    throw IOException("Пустой ответ при обновлении токена")
                }
            } else if (r.code == 400 || r.code == 401 || r.code == 403) {
                AppLog.w("Сессия отозвана сервером (код ${r.code}), нужен новый вход")
                clearLocal()
                null
            } else {
                throw IOException("Обновление токена: код ${r.code}")
            }
        }
    }

    private fun handleTokenResponse(code: Int, text: String, email: String, signUp: Boolean): AuthResult {
        if (code in 200..299) {
            val session = AuthParsing.parseSession(text, nowSec(), email)
            if (session != null) {
                apply(session)
                return AuthResult.Success
            }
            return if (signUp) AuthResult.ConfirmEmail else AuthResult.Failure(AuthFailure.Unknown)
        }
        return AuthResult.Failure(AuthErrorMapper.map(code, text))
    }

    private fun apply(session: Session) {
        store.save(session)
        _session.value = session
    }

    private fun clearLocal() {
        store.clear()
        _session.value = null
    }

    private fun jsonBody(text: String): RequestBody = text.toRequestBody(JSON)

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
