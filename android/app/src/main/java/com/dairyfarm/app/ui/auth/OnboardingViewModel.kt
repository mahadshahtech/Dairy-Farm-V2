package com.dairyfarm.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.AuthResult
import com.dairyfarm.app.data.auth.RegisterFarmRequest
import com.dairyfarm.app.data.auth.SessionSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class OnboardingStep {
    FarmInfo,
    OwnerInfo,
    Security,
    Config,
    Complete,
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.FarmInfo,
    val farmName: String = "",
    val address: String = "",
    val farmType: String = "Dairy",
    val ownerFullName: String = "",
    val email: String = "",
    val phone: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val passwordVisible: Boolean = false,
    val currencyCode: String = "PKR",
    val volumeUnit: String = "L",
    val defaultMilkRate: String = "170.00",
    val herdSizeEstimate: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val submitting: Boolean = false,
    val completedSession: SessionSnapshot? = null,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingUiState())
    val state: StateFlow<OnboardingUiState> = _state.asStateFlow()

    fun update(transform: (OnboardingUiState) -> OnboardingUiState) {
        _state.update { transform(it).copy(error = null) }
    }

    fun togglePasswordVisible() = update { it.copy(passwordVisible = !it.passwordVisible) }

    fun nextFromFarmInfo(): Boolean {
        val s = _state.value
        if (s.farmName.trim().length < 2) {
            _state.update { it.copy(error = "Enter a farm name") }
            return false
        }
        _state.update { it.copy(step = OnboardingStep.OwnerInfo, error = null) }
        return true
    }

    fun nextFromOwnerInfo(): Boolean {
        val s = _state.value
        if (s.ownerFullName.trim().length < 2) {
            _state.update { it.copy(error = "Enter owner full name") }
            return false
        }
        if (s.email.isBlank() && s.phone.isBlank()) {
            _state.update { it.copy(error = "Provide an email or phone number") }
            return false
        }
        _state.update { it.copy(step = OnboardingStep.Security, error = null) }
        return true
    }

    fun nextFromSecurity(): Boolean {
        val s = _state.value
        if (s.password.length < 8) {
            _state.update { it.copy(error = "Password must be at least 8 characters") }
            return false
        }
        if (!s.password.any { it.isLetter() } || !s.password.any { it.isDigit() }) {
            _state.update { it.copy(error = "Password must include letters and numbers") }
            return false
        }
        if (s.password != s.confirmPassword) {
            _state.update { it.copy(error = "Passwords do not match") }
            return false
        }
        _state.update { it.copy(step = OnboardingStep.Config, error = null) }
        return true
    }

    fun back() {
        val step = when (_state.value.step) {
            OnboardingStep.FarmInfo -> return
            OnboardingStep.OwnerInfo -> OnboardingStep.FarmInfo
            OnboardingStep.Security -> OnboardingStep.OwnerInfo
            OnboardingStep.Config -> OnboardingStep.Security
            OnboardingStep.Complete -> OnboardingStep.Config
        }
        _state.update { it.copy(step = step, error = null) }
    }

    fun submit() {
        val s = _state.value
        if (s.submitting) return
        val herd = s.herdSizeEstimate.trim().toIntOrNull()
        if (s.herdSizeEstimate.isNotBlank() && herd == null) {
            _state.update { it.copy(error = "Herd size must be a whole number") }
            return
        }
        if (s.defaultMilkRate.isNotBlank() &&
            !s.defaultMilkRate.matches(Regex("^\\d+(\\.\\d{1,2})?$"))
        ) {
            _state.update { it.copy(error = "Milk rate must be a valid amount (e.g. 170.00)") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(submitting = true, error = null) }
            val request = RegisterFarmRequest(
                farmName = s.farmName.trim(),
                address = s.address.trim().ifBlank { null },
                farmType = s.farmType.trim().ifBlank { null },
                herdSizeEstimate = herd,
                currencyCode = s.currencyCode.trim().ifBlank { "PKR" },
                volumeUnit = s.volumeUnit.trim().ifBlank { "L" },
                defaultMilkRate = s.defaultMilkRate.trim().ifBlank { null },
                ownerFullName = s.ownerFullName.trim(),
                email = s.email.trim().ifBlank { null },
                phone = s.phone.trim().ifBlank { null },
                password = s.password,
            )
            when (val result = authRepository.registerFarm(request)) {
                is AuthResult.Ok -> {
                    _state.update {
                        it.copy(
                            submitting = false,
                            step = OnboardingStep.Complete,
                            password = "",
                            confirmPassword = "",
                            completedSession = result.value,
                        )
                    }
                }
                is AuthResult.Err -> {
                    _state.update { it.copy(submitting = false, error = result.message) }
                }
            }
        }
    }
}
