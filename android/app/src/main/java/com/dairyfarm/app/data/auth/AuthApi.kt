package com.dairyfarm.app.data.auth

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST

interface AuthApi {
    @POST("v1/auth/register-farm")
    suspend fun registerFarm(@Body body: RegisterFarmRequest): AuthSessionDto

    @POST("v1/auth/login")
    suspend fun login(@Body body: LoginRequest): AuthSessionDto

    @POST("v1/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): AuthSessionDto

    @POST("v1/auth/logout")
    suspend fun logout(@Body body: RefreshRequest): Response<Unit>

    @POST("v1/auth/forgot-password")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequest): ForgotPasswordResponse

    @POST("v1/auth/reset-password")
    suspend fun resetPassword(@Body body: ResetPasswordRequest): Response<Unit>

    @GET("v1/me")
    suspend fun me(@Header("Authorization") authorization: String): MeResponse
}
