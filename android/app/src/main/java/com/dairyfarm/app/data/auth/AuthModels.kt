package com.dairyfarm.app.data.auth

data class AuthSessionDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Int,
    val tokenType: String,
    val user: UserDto,
    val farm: FarmDto,
    val membership: MembershipDto,
)

data class UserDto(
    val id: String,
    val fullName: String,
    val email: String?,
    val phone: String?,
)

data class FarmDto(
    val id: String,
    val name: String,
    val currencyCode: String? = null,
    val volumeUnit: String? = null,
    val defaultMilkRate: String? = null,
    val herdSizeEstimate: Int? = null,
    val address: String? = null,
    val farmType: String? = null,
    val timezone: String? = null,
)

data class MembershipDto(
    val id: String,
    val role: String,
    val permissions: Map<String, Boolean>? = null,
)

data class RegisterFarmRequest(
    val farmName: String,
    val address: String? = null,
    val farmType: String? = null,
    val herdSizeEstimate: Int? = null,
    val currencyCode: String? = null,
    val volumeUnit: String? = null,
    val defaultMilkRate: String? = null,
    val ownerFullName: String,
    val email: String? = null,
    val phone: String? = null,
    val password: String,
)

data class LoginRequest(
    val identifier: String,
    val password: String,
)

data class RefreshRequest(
    val refreshToken: String,
)

data class ForgotPasswordRequest(
    val identifier: String,
)

data class ForgotPasswordResponse(
    val message: String,
    val devResetToken: String? = null,
)

data class ResetPasswordRequest(
    val token: String,
    val newPassword: String,
)

data class MeResponse(
    val user: UserDto,
    val farm: FarmDto,
    val membership: MembershipDto,
)

data class ApiErrorBody(
    val error: String? = null,
    val message: String? = null,
)

data class SessionSnapshot(
    val accessToken: String,
    val refreshToken: String,
    val user: UserDto,
    val farm: FarmDto,
    val membership: MembershipDto,
)
