package com.dairyfarm.app.ui.team

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun TeamNavHost(
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "team_overview", modifier = modifier) {
        composable("team_overview") {
            TeamOverviewScreen(
                onBack = onExit,
                onMember = { id -> nav.navigate("team_member/$id") },
                onInvite = { nav.navigate("team_invite") },
                onInvitations = { nav.navigate("team_invitations") },
                onAudit = { nav.navigate("team_audit") },
            )
        }
        composable(
            "team_member/{membershipId}",
            arguments = listOf(navArgument("membershipId") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("membershipId")!!
            MemberDetailScreen(
                membershipId = id,
                onBack = { if (!nav.popBackStack()) onExit() },
                onEditPermissions = { nav.navigate("team_permissions/$id") },
                onRemoved = {
                    nav.popBackStack("team_overview", inclusive = false)
                },
            )
        }
        composable("team_invite") {
            InviteMemberScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable("team_invitations") {
            PendingInvitationsScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
        composable(
            "team_permissions/{membershipId}",
            arguments = listOf(navArgument("membershipId") { type = NavType.StringType }),
        ) { entry ->
            val id = entry.arguments?.getString("membershipId")!!
            PermissionEditorScreen(
                membershipId = id,
                onBack = { if (!nav.popBackStack()) onExit() },
            )
        }
        composable("team_audit") {
            TeamAuditScreen(onBack = { if (!nav.popBackStack()) onExit() })
        }
    }
}
