package com.dairyfarm.app.data.sync

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface FarmActivityApi {
    @GET("v1/activities")
    suspend fun listActivities(
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
        @Query("cattleId") cattleId: String? = null,
        @Query("createdByUserId") createdByUserId: String? = null,
        @Query("kind") kind: String? = null,
        @Query("status") status: String? = null,
        @Query("includeVoided") includeVoided: String? = null,
        @Query("limit") limit: Int? = null,
    ): Map<String, Any?>

    @GET("v1/activities/daily-summary")
    suspend fun dailySummary(@Query("date") date: String? = null): Map<String, Any?>

    @GET("v1/cattle/{cattleId}/timeline")
    suspend fun cattleTimeline(
        @Path("cattleId") cattleId: String,
        @Query("fromDate") fromDate: String? = null,
        @Query("toDate") toDate: String? = null,
        @Query("includeVoided") includeVoided: String? = null,
    ): Map<String, Any?>
}
