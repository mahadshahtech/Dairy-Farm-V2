package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.auth.SessionSnapshot
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TeamRepository @Inject constructor(
    private val teamApi: TeamApi,
    private val authRepository: AuthRepository,
) {
    fun canManageTeam(): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get("teamManage") == true
    }

    suspend fun listMembers(): List<TeamMemberDto> = try {
        teamApi.listMembers().members
    } catch (e: retrofit2.HttpException) {
        val body = e.response()?.errorBody()?.string()?.takeIf { it.isNotBlank() }
        throw IllegalStateException(body ?: "Team members request failed (${e.code()})")
    }

    suspend fun getMember(membershipId: String): TeamMemberDto = try {
        teamApi.getMember(membershipId).member
    } catch (e: retrofit2.HttpException) {
        val body = e.response()?.errorBody()?.string()?.takeIf { it.isNotBlank() }
        throw IllegalStateException(body ?: "Member request failed (${e.code()})")
    }

    suspend fun listInvitations(): List<TeamInvitationDto> =
        teamApi.listInvitations().invitations

    suspend fun invite(
        email: String?,
        phone: String?,
        role: String,
        permissions: MembershipPermissions? = null,
    ): InviteMemberResponse = teamApi.createInvitation(
        InviteMemberRequest(
            email = email?.trim()?.takeIf { it.isNotEmpty() },
            phone = phone?.trim()?.takeIf { it.isNotEmpty() },
            role = role,
            permissions = permissions,
        ),
    )

    suspend fun cancelInvitation(invitationId: String) {
        teamApi.cancelInvitation(invitationId)
    }

    suspend fun resendInvitation(invitationId: String): ResendInvitationResponse =
        teamApi.resendInvitation(invitationId)

    suspend fun acceptInvitation(
        token: String,
        fullName: String?,
        password: String?,
    ): SessionSnapshot {
        val response = teamApi.acceptInvitation(
            AcceptInvitationRequest(
                token = token.trim(),
                fullName = fullName?.trim()?.takeIf { it.isNotEmpty() },
                password = password?.takeIf { it.isNotEmpty() },
            ),
        )
        return authRepository.establishSessionFromServer(response.session)
    }

    suspend fun updateRole(membershipId: String, role: String) {
        teamApi.updateRole(membershipId, UpdateRoleRequest(role))
    }

    suspend fun updatePermissions(
        membershipId: String,
        permissions: MembershipPermissions,
    ): MembershipPermissions =
        teamApi.updatePermissions(
            membershipId,
            UpdatePermissionsRequest(permissions),
        ).permissions

    suspend fun setStatus(membershipId: String, status: String) {
        teamApi.updateStatus(membershipId, UpdateStatusRequest(status))
    }

    suspend fun removeMember(membershipId: String) {
        teamApi.removeMember(membershipId)
    }

    suspend fun permissionTemplates(): PermissionTemplatesResponse =
        teamApi.permissionTemplates()

    suspend fun audit(
        fromDate: String? = null,
        toDate: String? = null,
        limit: Int? = 50,
    ): List<AuditEventDto> = teamApi.audit(fromDate, toDate, limit).events
}
