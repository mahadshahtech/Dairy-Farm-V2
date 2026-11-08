package com.dairyfarm.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.AuthResult
import com.dairyfarm.app.data.auth.SessionSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val identifier: String = "",
    val password: String = "",
    val passwordVisible: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
)

data class ForgotUiState(
    val identifier: String = "",
    val loading: Boolean = false,
    val message: String? = null,
    val error: String? = null,
    val devResetToken: String? = null,
)

data class ResetUiState(
    val token: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val passwordVisible: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val success: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _login = MutableStateFlow(LoginUiState())
    val login: StateFlow<LoginUiState> = _login.asStateFlow()

    private val _forgot = MutableStateFlow(ForgotUiState())
    val forgot: StateFlow<ForgotUiState> = _forgot.asStateFlow()

    private val _reset = MutableStateFlow(ResetUiState())
    val reset: StateFlow<ResetUiState> = _reset.asStateFlow()

    fun updateLoginIdentifier(value: String) = _login.update { it.copy(identifier = value, error = null) }
    fun updateLoginPassword(value: String) = _login.update { it.copy(password = value, error = null) }
    fun toggleLoginPasswordVisible() = _login.update { it.copy(passwordVisible = !it.passwordVisible) }

    fun login(onSuccess: (SessionSnapshot) -> Unit) {
        val state = _login.value
        if (state.loading) return
        if (state.identifier.isBlank() || state.password.isBlank()) {
            _login.update { it.copy(error = "Enter email/phone and password") }
            return
        }
        viewModelScope.launch {
            _login.update { it.copy(loading = true, error = null) }
            when (val result = authRepository.login(state.identifier.trim(), state.password)) {
                is AuthResult.Ok -> {
                    _login.update { it.copy(loading = false, password = "") }
                    onSuccess(result.value)
                }
                is AuthResult.Err -> {
                    _login.update { it.copy(loading = false, error = result.message) }
                }
            }
        }
    }

    fun updateForgotIdentifier(value: String) =
        _forgot.update { it.copy(identifier = value, error = null, message = null) }

    fun submitForgot() {
        val state = _forgot.value
        if (state.loading) return
        if (state.identifier.isBlank()) {
            _forgot.update { it.copy(error = "Enter your email or phone") }
            return
        }
        viewModelScope.launch {
            _forgot.update { it.copy(loading = true, error = null, message = null, devResetToken = null) }
            when (val result = authRepository.forgotPassword(state.identifier.trim())) {
                is AuthResult.Ok -> {
                    _forgot.update {
                        it.copy(
                            loading = false,
                            message = result.value.message,
                            devResetToken = result.value.devResetToken,
                        )
                    }
                }
                is AuthResult.Err -> {
                    _forgot.update { it.copy(loading = false, error = result.message) }
                }
            }
        }
    }

    fun updateResetToken(value: String) = _reset.update { it.copy(token = value, error = null) }
    fun updateResetPassword(value: String) = _reset.update { it.copy(newPassword = value, error = null) }
    fun updateResetConfirm(value: String) = _reset.update { it.copy(confirmPassword = value, error = null) }
    fun toggleResetPasswordVisible() = _reset.update { it.copy(passwordVisible = !it.passwordVisible) }
    fun prefillResetToken(token: String) = _reset.update { it.copy(token = token) }

    fun submitReset(onSuccess: () -> Unit) {
        val state = _reset.value
        if (state.loading) return
        if (state.token.isBlank()) {
            _reset.update { it.copy(error = "Reset token is required") }
            return
        }
        if (state.newPassword.length < 8) {
            _reset.update { it.copy(error = "Password must be at least 8 characters") }
            return
        }
        if (state.newPassword != state.confirmPassword) {
            _reset.update { it.copy(error = "Passwords do not match") }
            return
        }
        viewModelScope.launch {
            _reset.update { it.copy(loading = true, error = null) }
            when (val result = authRepository.resetPassword(state.token.trim(), state.newPassword)) {
                is AuthResult.Ok -> {
                    _reset.update { it.copy(loading = false, success = true, newPassword = "", confirmPassword = "") }
                    onSuccess()
                }
                is AuthResult.Err -> {
                    _reset.update { it.copy(loading = false, error = result.message) }
                }
            }
        }
    }
}
