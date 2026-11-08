package com.dairyfarm.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.ui.components.DairyPasswordField
import com.dairyfarm.app.ui.components.DairyTextField
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.DairyFarmSpacing

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    onLogin: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(DairyFarmSpacing.lg),
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "DairyFarm",
                style = MaterialTheme.typography.displayLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(
                text = "Manage Today, Grow Tomorrow.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(DairyFarmSpacing.md))
            Text(
                text = "Create your farm, invite your team later, and keep daily milk, expenses, and cattle records in one place.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            PrimaryLoadingButton(text = "Create Your Farm", loading = false, onClick = onGetStarted)
            TextButton(onClick = onLogin, modifier = Modifier.fillMaxWidth()) {
                Text("I already have an account")
            }
        }
    }
}

@Composable
fun LoginScreen(
    viewModel: AuthViewModel,
    onLoggedIn: (SessionSnapshot) -> Unit,
    onForgotPassword: () -> Unit,
    onCreateFarm: () -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.login.collectAsStateWithLifecycle()
    AuthScaffold(title = "Welcome Back", subtitle = "Login to your farm account", onBack = onBack) {
        DairyTextField(
            value = state.identifier,
            onValueChange = viewModel::updateLoginIdentifier,
            label = "Email or phone",
        )
        Spacer(Modifier.height(DairyFarmSpacing.sm))
        DairyPasswordField(
            value = state.password,
            onValueChange = viewModel::updateLoginPassword,
            label = "Password",
            visible = state.passwordVisible,
            onToggleVisibility = viewModel::toggleLoginPasswordVisible,
        )
        state.error?.let {
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(DairyFarmSpacing.md))
        PrimaryLoadingButton(
            text = "Login",
            loading = state.loading,
            onClick = { viewModel.login(onLoggedIn) },
        )
        TextButton(onClick = onForgotPassword, modifier = Modifier.fillMaxWidth()) {
            Text("Forgot password?")
        }
        TextButton(onClick = onCreateFarm, modifier = Modifier.fillMaxWidth()) {
            Text("New here? Create Your Farm")
        }
    }
}

@Composable
fun ForgotPasswordScreen(
    viewModel: AuthViewModel,
    onContinueToReset: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.forgot.collectAsStateWithLifecycle()
    AuthScaffold(title = "Forgot Password", subtitle = "We'll issue a reset token for your account", onBack = onBack) {
        DairyTextField(
            value = state.identifier,
            onValueChange = viewModel::updateForgotIdentifier,
            label = "Email or phone",
        )
        state.error?.let {
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        state.message?.let {
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(it, color = MaterialTheme.colorScheme.primary)
        }
        state.devResetToken?.let { token ->
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(
                text = "DEV reset token (local only):\n$token",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(DairyFarmSpacing.md))
        PrimaryLoadingButton(
            text = "Request reset",
            loading = state.loading,
            onClick = { viewModel.submitForgot() },
        )
        if (state.message != null) {
            TextButton(
                onClick = { onContinueToReset(state.devResetToken) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Enter reset token")
            }
        }
        Text(
            text = "Production password recovery requires an email/SMS provider. In local development, a one-time token may be shown above.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ResetPasswordScreen(
    viewModel: AuthViewModel,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.reset.collectAsStateWithLifecycle()
    AuthScaffold(title = "Reset Password", subtitle = "Enter your token and a new password", onBack = onBack) {
        DairyTextField(
            value = state.token,
            onValueChange = viewModel::updateResetToken,
            label = "Reset token",
            singleLine = false,
        )
        Spacer(Modifier.height(DairyFarmSpacing.sm))
        DairyPasswordField(
            value = state.newPassword,
            onValueChange = viewModel::updateResetPassword,
            label = "New password",
            visible = state.passwordVisible,
            onToggleVisibility = viewModel::toggleResetPasswordVisible,
        )
        Spacer(Modifier.height(DairyFarmSpacing.sm))
        DairyPasswordField(
            value = state.confirmPassword,
            onValueChange = viewModel::updateResetConfirm,
            label = "Confirm password",
            visible = state.passwordVisible,
            onToggleVisibility = viewModel::toggleResetPasswordVisible,
        )
        state.error?.let {
            Spacer(Modifier.height(DairyFarmSpacing.sm))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(DairyFarmSpacing.md))
        PrimaryLoadingButton(
            text = "Update password",
            loading = state.loading,
            onClick = { viewModel.submitReset(onDone) },
        )
    }
}

@Composable
fun AuthScaffold(
    title: String,
    subtitle: String,
    onBack: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(DairyFarmSpacing.lg),
    ) {
        if (onBack != null) {
            TextButton(onClick = onBack) { Text("Back") }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(DairyFarmSpacing.xs))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(DairyFarmSpacing.lg))
        content()
    }
}
