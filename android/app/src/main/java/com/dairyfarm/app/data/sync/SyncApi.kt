package com.dairyfarm.app.data.sync

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface SyncApi {
    @POST("v1/sync/push")
    suspend fun push(@Body body: SyncPushRequest): SyncPushResponse

    @GET("v1/sync/pull")
    suspend fun pull(
        @Query("cursor") cursor: Long,
        @Query("limit") limit: Int = 100,
    ): SyncPullResponse
}
