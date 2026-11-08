package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.auth.FarmDto
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH

data class FarmProfileDto(
    val id: String,
    val name: String,
    val address: String? = null,
    val currencyCode: String? = null,
    val volumeUnit: String? = null,
    val defaultMilkRate: String? = null,
    val herdSizeEstimate: Int? = null,
    val farmType: String? = null,
    val timezone: String? = null,
    val contactPhone: String? = null,
    val contactEmail: String? = null,
)

data class UpdateFarmRequest(
    val name: String? = null,
    val address: String? = null,
    val timezone: String? = null,
    val currencyCode: String? = null,
    val volumeUnit: String? = null,
    val defaultMilkRate: String? = null,
    val herdSizeEstimate: Int? = null,
    val farmType: String? = null,
    val contactPhone: String? = null,
    val contactEmail: String? = null,
)

data class UpdateFarmResponse(val farm: FarmProfileDto)

interface FarmSettingsApi {
    @GET("v1/farm")
    suspend fun getFarm(): FarmProfileDto

    @PATCH("v1/farm")
    suspend fun updateFarm(@Body body: UpdateFarmRequest): UpdateFarmResponse
}

fun FarmProfileDto.toFarmDto(): FarmDto =
    FarmDto(
        id = id,
        name = name,
        currencyCode = currencyCode,
        volumeUnit = volumeUnit,
        defaultMilkRate = defaultMilkRate,
        herdSizeEstimate = herdSizeEstimate,
        address = address,
        farmType = farmType,
        timezone = timezone,
    )
