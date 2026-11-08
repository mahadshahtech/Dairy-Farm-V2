package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.auth.AuthSessionDto
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

data class MembershipPermissions(
    val customersView: Boolean = false,
    val customersEdit: Boolean = false,
    val milkSalesView: Boolean = false,
    val milkSalesEdit: Boolean = false,
    val expensesView: Boolean = false,
    val expensesEdit: Boolean = false,
    val expenseCategoriesEdit: Boolean = false,
    val cattleView: Boolean = false,
    val cattleEdit: Boolean = false,
    val productionEdit: Boolean = false,
    val healthEdit: Boolean = false,
    val breedingEdit: Boolean = false,
    val feedEdit: Boolean = false,
    val financeView: Boolean = false,
    val reportsExport: Boolean = false,
    val paymentsEdit: Boolean = false,
    val settingsFarm: Boolean = false,
    val teamManage: Boolean = false,
)

data class TeamMemberDto(
    val membershipId: String,
    val userId: String,
    val fullName: String,
    val email: String? = null,
    val phone: String? = null,
    val role: String,
    val status: String,
    /** Null-safe for older rows; treat as empty flags. Owner powers are role-based. */
    val permissions: MembershipPermissions = MembershipPermissions(),
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val disabledAt: String? = null,
)

data class TeamMembersResponse(val members: List<TeamMemberDto>)

data class TeamMemberResponse(val member: TeamMemberDto)

data class TeamInvitationDto(
    val id: String,
    val email: String? = null,
    val phone: String? = null,
    val role: String? = null,
    val status: String,
    val expiresAt: String,
    val createdAt: String? = null,
    val acceptedAt: String? = null,
)

data class TeamInvitationsResponse(val invitations: List<TeamInvitationDto>)

data class InviteMemberRequest(
    val email: String? = null,
    val phone: String? = null,
    val role: String,
    val permissions: MembershipPermissions? = null,
)

data class InviteMemberResponse(
    val invitation: TeamInvitationDto,
    val delivery: Map<String, String>? = null,
    val invitationToken: String? = null,
    val invitationLink: String? = null,
)

data class ResendInvitationResponse(
    val invitation: TeamInvitationDto,
    val delivery: Map<String, String>? = null,
    val invitationToken: String? = null,
    val invitationLink: String? = null,
)

data class OkResponse(val ok: Boolean = true)

data class UpdateRoleRequest(val role: String)

data class UpdatePermissionsRequest(val permissions: MembershipPermissions)

data class UpdatePermissionsResponse(
    val ok: Boolean = true,
    val permissions: MembershipPermissions,
)

data class UpdateStatusRequest(val status: String)

data class AcceptInvitationRequest(
    val token: String,
    val fullName: String? = null,
    val password: String? = null,
)

data class AcceptInvitationResponse(
    val accepted: Any? = null,
    val session: AuthSessionDto,
)

data class PermissionTemplatesResponse(
    val EMPLOYEE: MembershipPermissions,
    val MANAGER: MembershipPermissions,
    val note: String? = null,
)

data class AuditEventDto(
    val id: String,
    val action: String,
    val entityType: String,
    val entityId: String? = null,
    val actorUserId: String? = null,
    val actorMembershipId: String? = null,
    val before: Any? = null,
    val after: Any? = null,
    val createdAt: String,
)

data class AuditListResponse(val events: List<AuditEventDto>)

interface TeamApi {
    @GET("v1/team/members")
    suspend fun listMembers(): TeamMembersResponse

    @GET("v1/team/members/{membershipId}")
    suspend fun getMember(@Path("membershipId") membershipId: String): TeamMemberResponse

    @GET("v1/team/invitations")
    suspend fun listInvitations(): TeamInvitationsResponse

    @POST("v1/team/invitations")
    suspend fun createInvitation(@Body body: InviteMemberRequest): InviteMemberResponse

    @POST("v1/team/invitations/{invitationId}/cancel")
    suspend fun cancelInvitation(@Path("invitationId") invitationId: String): OkResponse

    @POST("v1/team/invitations/{invitationId}/resend")
    suspend fun resendInvitation(@Path("invitationId") invitationId: String): ResendInvitationResponse

    @POST("v1/invitations/accept")
    suspend fun acceptInvitation(@Body body: AcceptInvitationRequest): AcceptInvitationResponse

    @PATCH("v1/team/members/{membershipId}/role")
    suspend fun updateRole(
        @Path("membershipId") membershipId: String,
        @Body body: UpdateRoleRequest,
    ): OkResponse

    @PATCH("v1/team/members/{membershipId}/permissions")
    suspend fun updatePermissions(
        @Path("membershipId") membershipId: String,
        @Body body: UpdatePermissionsRequest,
    ): UpdatePermissionsResponse

    @PATCH("v1/team/members/{membershipId}/status")
    suspend fun updateStatus(
        @Path("membershipId") membershipId: String,
        @Body body: UpdateStatusRequest,
    ): OkResponse

    @DELETE("v1/team/members/{membershipId}")
    suspend fun removeMember(@Path("membershipId") membershipId: String): OkResponse

    @GET("v1/team/permission-templates")
    suspend fun permissionTemplates(): PermissionTemplatesResponse

    @GET("v1/team/audit")
    suspend fun audit(
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
        @Query("limit") limit: Int? = null,
    ): AuditListResponse
}
