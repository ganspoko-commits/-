package app.platform.base.auth

enum class AuthFailure {
    InvalidCredentials,
    EmailNotConfirmed,
    InviteRequired,
    InviteInvalid,
    UserExists,
    WeakPassword,
    InvalidEmail,
    RateLimited,
    Server,
    Unknown,
}

object AuthErrorMapper {
    /**
     * Сопоставляет ответ Supabase Auth с причиной отказа.
     * Триггер регистрации бросает invite_code_required / invite_code_invalid, но GoTrue может
     * скрыть текст за общим «Database error saving new user»: тогда считаем причиной код приглашения.
     */
    fun map(httpStatus: Int, body: String): AuthFailure {
        val b = body.lowercase()
        return when {
            "invite_code_required" in b -> AuthFailure.InviteRequired
            "invite_code_invalid" in b -> AuthFailure.InviteInvalid
            "invalid_credentials" in b || "invalid login credentials" in b -> AuthFailure.InvalidCredentials
            "email_not_confirmed" in b || "email not confirmed" in b -> AuthFailure.EmailNotConfirmed
            "user_already_exists" in b || "already registered" in b -> AuthFailure.UserExists
            "weak_password" in b -> AuthFailure.WeakPassword
            "validation_failed" in b || "unable to validate email" in b -> AuthFailure.InvalidEmail
            httpStatus == 429 || "rate_limit" in b || "rate limit" in b -> AuthFailure.RateLimited
            "database error saving new user" in b -> AuthFailure.InviteInvalid
            httpStatus >= 500 -> AuthFailure.Server
            else -> AuthFailure.Unknown
        }
    }
}

fun AuthFailure.userMessage(): String = when (this) {
    AuthFailure.InvalidCredentials -> "Неверная почта или пароль"
    AuthFailure.EmailNotConfirmed -> "Почта не подтверждена. Откройте письмо со ссылкой"
    AuthFailure.InviteRequired -> "Введите код приглашения"
    AuthFailure.InviteInvalid -> "Код приглашения не подходит, истёк или исчерпан"
    AuthFailure.UserExists -> "Эта почта уже зарегистрирована. Войдите"
    AuthFailure.WeakPassword -> "Пароль слишком простой, придумайте подлиннее"
    AuthFailure.InvalidEmail -> "Проверьте адрес почты"
    AuthFailure.RateLimited -> "Слишком много попыток, подождите несколько минут"
    AuthFailure.Server -> "Ошибка сервера, попробуйте позже"
    AuthFailure.Unknown -> "Не удалось выполнить запрос"
}
