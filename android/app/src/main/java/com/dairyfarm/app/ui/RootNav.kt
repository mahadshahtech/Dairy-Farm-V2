package com.dairyfarm.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.data.sync.SyncEngine
import com.dairyfarm.app.ui.auth.AuthViewModel
import com.dairyfarm.app.ui.auth.ForgotPasswordScreen
import com.dairyfarm.app.ui.auth.LoginScreen
import com.dairyfarm.app.ui.auth.OnboardingFlow
import com.dairyfarm.app.ui.auth.OnboardingViewModel
import com.dairyfarm.app.ui.auth.ResetPasswordScreen
import com.dairyfarm.app.ui.auth.WelcomeScreen
import com.dairyfarm.app.ui.shell.DairyFarmAppShell
import com.dairyfarm.app.ui.team.AcceptInviteScreen
import com.dairyfarm.core.designsystem.ThemeMode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

private object Routes {
    const val Boot = "boot"
    const val Welcome = "welcome"
    const val Login = "login"
    const val Onboarding = "onboarding"
    const val Forgot = "forgot"
    const val Reset = "reset"
    const val Main = "main"
    const val AcceptInvite = "accept_invite"
}

@Composable
fun DairyFarmRoot(
    authRepository: AuthRepository,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    pendingInviteToken: String? = null,
    onConsumeInviteToken: () -> Unit = {},
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<SessionSnapshot?>(authRepository.session.value) }
    var booting by remember { mutableStateOf(true) }

    val authViewModel: AuthViewModel = hiltViewModel()
    val onboardingViewModel: OnboardingViewModel = hiltViewModel()

    LaunchedEffect(Unit) {
        session = authRepository.restoreSession()
        booting = false
        when {
            !pendingInviteToken.isNullOrBlank() -> {
                navController.navigate(Routes.AcceptInvite) {
                    popUpTo(Routes.Boot) { inclusive = true }
                }
            }
            session != null -> {
                navController.navigate(Routes.Main) {
                    popUpTo(Routes.Boot) { inclusive = true }
                }
            }
            else -> {
                navController.navigate(Routes.Welcome) {
                    popUpTo(Routes.Boot) { inclusive = true }
                }
            }
        }
    }

    fun enterMain(snap: SessionSnapshot) {
        session = snap
        navController.navigate(Routes.Main) {
            popUpTo(Routes.Welcome) { inclusive = true }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.Boot,
    ) {
        composable(Routes.Boot) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (booting) CircularProgressIndicator()
            }
        }
        composable(Routes.Welcome) {
            WelcomeScreen(
                onGetStarted = { navController.navigate(Routes.Onboarding) },
                onLogin = { navController.navigate(Routes.Login) },
            )
        }
        composable(Routes.Login) {
            LoginScreen(
                viewModel = authViewModel,
                onLoggedIn = ::enterMain,
                onForgotPassword = { navController.navigate(Routes.Forgot) },
                onCreateFarm = {
                    navController.navigate(Routes.Onboarding) {
                        popUpTo(Routes.Welcome)
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.Onboarding) {
            OnboardingFlow(
                viewModel = onboardingViewModel,
                onFinished = ::enterMain,
                onCancel = { navController.popBackStack() },
            )
        }
        composable(Routes.Forgot) {
            ForgotPasswordScreen(
                viewModel = authViewModel,
                onContinueToReset = { token ->
                    token?.let { authViewModel.prefillResetToken(it) }
                    navController.navigate(Routes.Reset)
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.Reset) {
            ResetPasswordScreen(
                viewModel = authViewModel,
                onDone = {
                    navController.navigate(Routes.Login) {
                        popUpTo(Routes.Welcome)
                    }
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.AcceptInvite) {
            AcceptInviteScreen(
                initialToken = pendingInviteToken.orEmpty(),
                onAccepted = { snap ->
                    onConsumeInviteToken()
                    enterMain(snap)
                },
                onBack = {
                    onConsumeInviteToken()
                    if (session != null) {
                        navController.navigate(Routes.Main) {
                            popUpTo(Routes.AcceptInvite) { inclusive = true }
                        }
                    } else {
                        navController.navigate(Routes.Welcome) {
                            popUpTo(Routes.AcceptInvite) { inclusive = true }
                        }
                    }
                },
            )
        }
        composable(Routes.Main) {
            val current = session ?: authRepository.session.value
            if (current == null) {
                LaunchedEffect(Unit) {
                    navController.navigate(Routes.Welcome) {
                        popUpTo(Routes.Main) { inclusive = true }
                    }
                }
            } else {
                var logoutPending by remember {
                    mutableStateOf<AuthRepository.PendingLocalData?>(null)
                }
                var showDiscardConfirm by remember { mutableStateOf(false) }
                val context = LocalContext.current
                val syncEngine = remember {
                    EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        SyncEngineEntryPoint::class.java,
                    ).syncEngine()
                }

                fun finishLogout(discardUnsynced: Boolean) {
                    scope.launch {
                        authRepository.logout(discardUnsynced = discardUnsynced)
                        session = null
                        navController.navigate(Routes.Welcome) {
                            popUpTo(Routes.Main) { inclusive = true }
                        }
                    }
                }

                DairyFarmAppShell(
                    session = current,
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    onLogout = {
                        scope.launch {
                            val pending = authRepository.pendingLocalData()
                            if (pending.hasPending) {
                                logoutPending = pending
                            } else {
                                finishLogout(discardUnsynced = true)
                            }
                        }
                    },
                )

                logoutPending?.let { pending ->
                    AlertDialog(
                        onDismissRequest = { logoutPending = null },
                        title = { Text("Unsynced farm data") },
                        text = {
                            Text(
                                "You have ${pending.pendingOutbox} pending sync operation(s)" +
                                    (if (pending.pendingReceipts > 0) {
                                        " and ${pending.pendingReceipts} receipt upload(s)"
                                    } else {
                                        ""
                                    }) +
                                    ". Synchronize before logout, cancel, or explicitly discard local unsynced data.",
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        syncEngine.syncNow()
                                        val still = authRepository.pendingLocalData()
                                        if (!still.hasPending) {
                                            logoutPending = null
                                            finishLogout(discardUnsynced = true)
                                        } else {
                                            logoutPending = still
                                        }
                                    }
                                },
                            ) { Text("Sync first") }
                        },
                        dismissButton = {
                            androidx.compose.foundation.layout.Row {
                                TextButton(onClick = { logoutPending = null }) { Text("Cancel") }
                                TextButton(
                                    onClick = {
                                        logoutPending = null
                                        showDiscardConfirm = true
                                    },
                                ) { Text("Discard…") }
                            }
                        },
                    )
                }

                if (showDiscardConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDiscardConfirm = false },
                        title = { Text("Discard unsynced data?") },
                        text = {
                            Text(
                                "This permanently deletes pending offline sales, expenses, payments, and receipts on this device. This cannot be undone.",
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    showDiscardConfirm = false
                                    finishLogout(discardUnsynced = true)
                                },
                            ) { Text("Discard & log out") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDiscardConfirm = false }) { Text("Cancel") }
                        },
                    )
                }
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SyncEngineEntryPoint {
    fun syncEngine(): SyncEngine
}
