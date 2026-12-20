package app.platform.base.auth

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Сессия пользователя Supabase Auth. Хранится только в зашифрованном виде (см. SessionStore). */
@Serializable
data class Session(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtSec: Long,
    val userId: String,
    val email: String,
)

object SessionPolicy {
    const val REFRESH_SKEW_SEC = 60L

    /** Токен обновляется заранее, чтобы запрос не ушёл с истекающим токеном. */
    fun needsRefresh(expiresAtSec: Long, nowSec: Long): Boolean =
        expiresAtSec - nowSec <= REFRESH_SKEW_SEC
}

@Serializable
internal data class AuthUser(
    val id: String,
    val email: String? = null,
)

@Serializable
internal data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long? = null,
    @SerialName("expires_at") val expiresAt: Long? = null,
    val user: AuthUser,
)

object AuthParsing {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Разбирает ответ /auth/v1/token и /auth/v1/signup.
     * Возвращает null, если в ответе нет сессии (например, регистрация ждёт подтверждения почты).
     */
    fun parseSession(body: String, nowSec: Long, fallbackEmail: String): Session? {
        val obj = try {
            json.parseToJsonElement(body).jsonObject
        } catch (e: Exception) {
            return null
        }
        if (obj["access_token"] == null) return null
        val token = try {
            json.decodeFromJsonElement(TokenResponse.serializer(), obj)
        } catch (e: Exception) {
            return null
        }
        val expiresAt = token.expiresAt ?: (nowSec + (token.expiresIn ?: 3600L))
        return Session(
            accessToken = token.accessToken,
            refreshToken = token.refreshToken,
            expiresAtSec = expiresAt,
            userId = token.user.id,
            email = token.user.email ?: fallbackEmail,
        )
    }
}
