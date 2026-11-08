package com.dairyfarm.app.ui.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.ui.components.DairyPasswordField
import com.dairyfarm.app.ui.components.DairyTextField
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.DairyFarmSpacing

@Composable
fun OnboardingFlow(
    viewModel: OnboardingViewModel,
    onFinished: (SessionSnapshot) -> Unit,
    onCancel: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val title = when (state.step) {
        OnboardingStep.FarmInfo -> "Farm Information"
        OnboardingStep.OwnerInfo -> "Owner Information"
        OnboardingStep.Security -> "Password & Security"
        OnboardingStep.Config -> "Initial Farm Configuration"
        OnboardingStep.Complete -> "Setup Complete"
    }
    val subtitle = when (state.step) {
        OnboardingStep.FarmInfo -> "Create Your Farm — step 1 of 4"
        OnboardingStep.OwnerInfo -> "Create Your Farm — step 2 of 4"
        OnboardingStep.Security -> "Create Your Farm — step 3 of 4"
        OnboardingStep.Config -> "Create Your Farm — step 4 of 4"
        OnboardingStep.Complete -> "Your farm is ready"
    }
    val onBack: (() -> Unit)? = when (state.step) {
        OnboardingStep.FarmInfo -> onCancel
        OnboardingStep.Complete -> null
        else -> ({ viewModel.back() })
    }

    AuthScaffold(title = title, subtitle = subtitle, onBack = onBack) {
        when (state.step) {
            OnboardingStep.FarmInfo -> {
                DairyTextField(state.farmName, { v -> viewModel.update { it.copy(farmName = v) } }, "Farm name")
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(state.address, { v -> viewModel.update { it.copy(address = v) } }, "Address / location")
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(state.farmType, { v -> viewModel.update { it.copy(farmType = v) } }, "Farm type")
            }
            OnboardingStep.OwnerInfo -> {
                DairyTextField(
                    state.ownerFullName,
                    { v -> viewModel.update { it.copy(ownerFullName = v) } },
                    "Full name",
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(
                    state.email,
                    { v -> viewModel.update { it.copy(email = v) } },
                    "Email (optional if phone set)",
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(
                    state.phone,
                    { v -> viewModel.update { it.copy(phone = v) } },
                    "Phone (optional if email set)",
                )
            }
            OnboardingStep.Security -> {
                DairyPasswordField(
                    value = state.password,
                    onValueChange = { v -> viewModel.update { it.copy(password = v) } },
                    label = "Password",
                    visible = state.passwordVisible,
                    onToggleVisibility = viewModel::togglePasswordVisible,
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyPasswordField(
                    value = state.confirmPassword,
                    onValueChange = { v -> viewModel.update { it.copy(confirmPassword = v) } },
                    label = "Confirm password",
                    visible = state.passwordVisible,
                    onToggleVisibility = viewModel::togglePasswordVisible,
                )
            }
            OnboardingStep.Config -> {
                DairyTextField(
                    state.currencyCode,
                    { v -> viewModel.update { it.copy(currencyCode = v.uppercase()) } },
                    "Currency",
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(
                    state.volumeUnit,
                    { v -> viewModel.update { it.copy(volumeUnit = v) } },
                    "Volume unit",
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(
                    state.defaultMilkRate,
                    { v -> viewModel.update { it.copy(defaultMilkRate = v) } },
                    "Default milk rate",
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                DairyTextField(
                    state.herdSizeEstimate,
                    { v -> viewModel.update { it.copy(herdSizeEstimate = v) } },
                    "Approx. herd size",
                )
            }
            OnboardingStep.Complete -> {
                val farm = state.completedSession?.farm?.name.orEmpty()
                val owner = state.completedSession?.user?.fullName.orEmpty()
                Text(
                    text = "Welcome, $owner. “$farm” is set up as an Owner account.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                Text(
                    text = "You can start using the dashboard. Team invites and daily modules arrive in later phases.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        state.error?.let {
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        Spacer(Modifier.height(DairyFarmSpacing.lg))

        when (state.step) {
            OnboardingStep.FarmInfo -> PrimaryLoadingButton(
                text = "Continue",
                loading = false,
                onClick = { viewModel.nextFromFarmInfo() },
            )
            OnboardingStep.OwnerInfo -> PrimaryLoadingButton(
                text = "Continue",
                loading = false,
                onClick = { viewModel.nextFromOwnerInfo() },
            )
            OnboardingStep.Security -> PrimaryLoadingButton(
                text = "Continue",
                loading = false,
                onClick = { viewModel.nextFromSecurity() },
            )
            OnboardingStep.Config -> PrimaryLoadingButton(
                text = "Create farm",
                loading = state.submitting,
                onClick = { viewModel.submit() },
            )
            OnboardingStep.Complete -> PrimaryLoadingButton(
                text = "Go to dashboard",
                loading = false,
                onClick = { state.completedSession?.let(onFinished) },
            )
        }

        if (state.step != OnboardingStep.Complete) {
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}
