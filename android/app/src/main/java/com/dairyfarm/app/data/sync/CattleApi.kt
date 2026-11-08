package com.dairyfarm.app.data.sync

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

interface CattleApi {
    @GET("v1/cattle")
    suspend fun listCattle(
        @Query("status") status: String? = null,
        @Query("q") q: String? = null,
        @Query("includeArchived") includeArchived: Boolean = false,
    ): Map<String, Any?>

    @GET("v1/cattle/{id}")
    suspend fun getCattle(@Path("id") id: String): Map<String, Any?>

    @GET("v1/cattle/{id}/production")
    suspend fun cattleProduction(
        @Path("id") id: String,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
    ): Map<String, Any?>

    @POST("v1/cattle/{id}/photo")
    suspend fun uploadPhoto(
        @Path("id") id: String,
        @Body body: CattlePhotoUploadRequest,
    ): CattlePhotoUploadResponse

    /** Authenticated binary download — never public URLs. */
    @Streaming
    @GET("v1/cattle/{id}/photo")
    suspend fun downloadPhoto(@Path("id") id: String): Response<ResponseBody>

    @GET("v1/production/daily")
    suspend fun daily(@Query("date") date: String? = null): Map<String, Any?>

    @GET("v1/production/monthly")
    suspend fun monthly(@Query("yearMonth") yearMonth: String? = null): Map<String, Any?>

    @GET("v1/production/analytics")
    suspend fun analytics(
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
        @Query("yearMonth") yearMonth: String? = null,
    ): Map<String, Any?>
}

data class CattlePhotoUploadRequest(
    val contentType: String,
    val dataBase64: String,
    val expectedVersion: Long,
)

data class CattlePhotoUploadResponse(val cattle: Map<String, Any?>)
