package com.dairyfarm.app.data.sync

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

data class MonthListItemDto(
    val yearMonth: String,
    val fromDate: String? = null,
    val toDate: String? = null,
    val status: String,
    val currentSnapshotVersion: Int = 0,
    val closedAt: String? = null,
)

data class MonthListResponse(
    val timezone: String,
    val today: String,
    val months: List<MonthListItemDto>,
)

data class MonthTotalsDto(
    val billedRevenue: String? = null,
    val paymentsCollected: String? = null,
    val operatingExpenses: String? = null,
    val operatingProfit: String? = null,
    val litresSold: String? = null,
    val litresProduced: String? = null,
    val costPerLitreSold: String? = null,
    val costPerLitreProduced: String? = null,
    val outstandingReceivables: String? = null,
)

data class MonthRecordCountsDto(
    val milkSales: Int = 0,
    val customerPayments: Int = 0,
    val expenses: Int = 0,
    val milkProductionEntries: Int = 0,
)

data class MonthSnapshotDto(
    val id: String,
    val farmId: String? = null,
    val yearMonth: String,
    val snapshotVersion: Int,
    val closureMode: String? = null,
    val closedAt: String,
    val timezone: String? = null,
    val periodFrom: String? = null,
    val periodTo: String? = null,
    val billedRevenue: String,
    val paymentsCollected: String,
    val operatingExpenses: String,
    val operatingProfit: String,
    val litresSold: String,
    val litresProduced: String,
    val costPerLitreSold: String? = null,
    val costPerLitreProduced: String? = null,
    val outstandingReceivables: String,
    val recordCounts: MonthRecordCountsDto? = null,
    val reconciliation: Map<String, Any?>? = null,
)

data class PeriodEventDto(
    val id: String,
    val yearMonth: String? = null,
    val action: String,
    val reason: String? = null,
    val snapshotVersion: Int? = null,
    val overrideAcks: Boolean = false,
    val createdAt: String,
)

data class SyncDeviceDto(
    val deviceId: String,
    val label: String? = null,
    val lastSeenAt: String? = null,
    val acknowledged: Boolean = false,
    val acknowledgedAt: String? = null,
    val pendingOpsCount: Int? = null,
    val unresolvedConflicts: Int? = null,
    val ready: Boolean = false,
)

data class SyncStatusDto(
    val knownActiveDevices: List<SyncDeviceDto> = emptyList(),
    val blockingDevices: List<SyncDeviceDto> = emptyList(),
    val requireDeviceAcks: Boolean = true,
)

data class ClosePreviewResponse(
    val yearMonth: String,
    val timezone: String,
    val today: String,
    val status: String,
    val totals: MonthTotalsDto,
    val recordCounts: MonthRecordCountsDto,
    val assumptions: List<String> = emptyList(),
    val sync: SyncStatusDto,
    val warnings: List<String> = emptyList(),
    val canCloseWithoutOverride: Boolean,
    val policy: Map<String, Any?>? = null,
)

data class MonthDetailResponse(
    val yearMonth: String,
    val timezone: String,
    val status: String,
    val currentSnapshotVersion: Int = 0,
    val closedAt: String? = null,
    val liveTotals: MonthTotalsDto? = null,
    val recordCounts: MonthRecordCountsDto? = null,
    val snapshots: List<MonthSnapshotDto> = emptyList(),
    val events: List<PeriodEventDto> = emptyList(),
)

data class CloseMonthRequest(
    val overrideMissingAcks: Boolean? = null,
    val overrideReason: String? = null,
)

data class CloseMonthResponse(val snapshot: MonthSnapshotDto)

data class ReopenMonthRequest(val reason: String)

data class SnapshotsResponse(
    val yearMonth: String,
    val snapshots: List<MonthSnapshotDto>,
)

data class PeriodEventsResponse(val events: List<PeriodEventDto>)

data class MonthCloseSettingsDto(
    val autoCloseEnabled: Boolean = false,
    val graceDays: Int = 3,
    val requireDeviceAcks: Boolean = true,
    val deviceStalenessHours: Int = 336,
    val updatedAt: String? = null,
)

data class MonthCloseSettingsResponse(
    val settings: MonthCloseSettingsDto,
    val notes: List<String> = emptyList(),
)

data class UpdateMonthCloseSettingsRequest(
    val autoCloseEnabled: Boolean? = null,
    val graceDays: Int? = null,
    val requireDeviceAcks: Boolean? = null,
    val deviceStalenessHours: Int? = null,
)

data class DeviceAckRequest(
    val deviceId: String,
    val yearMonth: String,
    val pendingOpsCount: Int = 0,
    val unresolvedConflicts: Int = 0,
    val label: String? = null,
)

data class DeviceAckResponse(
    val deviceId: String,
    val yearMonth: String,
    val pendingOpsCount: Int,
    val unresolvedConflicts: Int,
    val acknowledgedAt: String,
    val ready: Boolean,
)

interface MonthClosingApi {
    @GET("v1/month-closing/months")
    suspend fun listMonths(@Query("months") months: Int? = null): MonthListResponse

    @GET("v1/month-closing/months/{yearMonth}")
    suspend fun getMonth(@Path("yearMonth") yearMonth: String): MonthDetailResponse

    @GET("v1/month-closing/months/{yearMonth}/preview")
    suspend fun preview(@Path("yearMonth") yearMonth: String): ClosePreviewResponse

    @POST("v1/month-closing/months/{yearMonth}/close")
    suspend fun close(
        @Path("yearMonth") yearMonth: String,
        @Body body: CloseMonthRequest,
    ): CloseMonthResponse

    @POST("v1/month-closing/months/{yearMonth}/reopen")
    suspend fun reopen(
        @Path("yearMonth") yearMonth: String,
        @Body body: ReopenMonthRequest,
    ): Map<String, String>

    @GET("v1/month-closing/months/{yearMonth}/snapshots")
    suspend fun snapshots(@Path("yearMonth") yearMonth: String): SnapshotsResponse

    @GET("v1/month-closing/events")
    suspend fun events(
        @Query("yearMonth") yearMonth: String? = null,
        @Query("limit") limit: Int? = null,
    ): PeriodEventsResponse

    @GET("v1/month-closing/settings")
    suspend fun getSettings(): MonthCloseSettingsResponse

    @PATCH("v1/month-closing/settings")
    suspend fun updateSettings(@Body body: UpdateMonthCloseSettingsRequest): MonthCloseSettingsResponse

    @POST("v1/month-closing/device-ack")
    suspend fun deviceAck(@Body body: DeviceAckRequest): DeviceAckResponse
}
