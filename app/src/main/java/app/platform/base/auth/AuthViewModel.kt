package app.platform.base.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.platform.base.core.AppLog
import kotlinx.coroutines.launch

/** Состояние формы входа и регистрации. После успеха экран переключается по auth.session. */
class AuthViewModel(private val auth: AuthRepository) : ViewModel() {
    var email by mutableStateOf("")
    var password by mutableStateOf("")
    var inviteCode by mutableStateOf("")
    var registerMode by mutableStateOf(false)
    var loading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun toggleMode() {
        registerMode = !registerMode
        message = null
    }

    fun submit() {
        if (loading) return
        val mail = email.trim()
        if (mail.isEmpty() || password.isEmpty()) {
            message = "Введите почту и пароль"
            return
        }
        if (registerMode && inviteCode.isBlank()) {
            message = AuthFailure.InviteRequired.userMessage()
            return
        }
        loading = true
        AppLog.action(if (registerMode) "Регистрация: форма отправлена" else "Вход: форма отправлена")
        message = null
        viewModelScope.launch {
            val result = if (registerMode) {
                auth.signUp(mail, password, inviteCode)
            } else {
                auth.signIn(mail, password)
            }
            loading = false
            when (result) {
                AuthResult.Success -> {
                    password = ""
                    AppLog.action(if (registerMode) "Регистрация выполнена" else "Вход выполнен")
                }
                AuthResult.ConfirmEmail -> {
                    registerMode = false
                    message = "Письмо отправлено. Подтвердите почту и войдите"
                }
                AuthResult.NoNetwork -> {
                    message = "Нет связи с сервером"
                    AppLog.w("Вход или регистрация: нет связи с сервером")
                }
                is AuthResult.Failure -> {
                    message = result.reason.userMessage()
                    AppLog.w("Вход или регистрация отклонены: ${result.reason.javaClass.simpleName}")
                }
            }
        }
    }
}
