package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.FarmDatabaseManager
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MonthClosingRepository @Inject constructor(
    private val api: MonthClosingApi,
    private val authRepository: AuthRepository,
    private val deviceIdentity: DeviceIdentity,
    private val dbManager: FarmDatabaseManager,
) {
    fun isOwner(): Boolean =
        authRepository.session.value?.membership?.role == "OWNER"

    suspend fun listMonths(months: Int = 12): MonthListResponse = api.listMonths(months)

    suspend fun getMonth(yearMonth: String): MonthDetailResponse = api.getMonth(yearMonth)

    suspend fun preview(yearMonth: String): ClosePreviewResponse = api.preview(yearMonth)

    suspend fun acknowledgeThisDevice(yearMonth: String): DeviceAckResponse {
        val farmId = authRepository.session.value?.farm?.id
            ?: error("Not signed in")
        val pending = dbManager.dbForFarm(farmId).syncOutboxDao().countPendingOrAttention()
        return api.deviceAck(
            DeviceAckRequest(
                deviceId = deviceIdentity.deviceId,
                yearMonth = yearMonth,
                pendingOpsCount = pending,
                unresolvedConflicts = 0,
                label = deviceIdentity.label,
            ),
        )
    }

    suspend fun close(
        yearMonth: String,
        overrideMissingAcks: Boolean = false,
        overrideReason: String? = null,
    ): MonthSnapshotDto {
        val response = api.close(
            yearMonth,
            CloseMonthRequest(
                overrideMissingAcks = overrideMissingAcks.takeIf { it },
                overrideReason = overrideReason,
            ),
        )
        return response.snapshot
    }

    suspend fun reopen(yearMonth: String, reason: String) {
        api.reopen(yearMonth, ReopenMonthRequest(reason = reason.trim()))
    }

    suspend fun snapshots(yearMonth: String): List<MonthSnapshotDto> =
        api.snapshots(yearMonth).snapshots

    suspend fun events(yearMonth: String? = null): List<PeriodEventDto> =
        api.events(yearMonth = yearMonth).events

    suspend fun getSettings(): MonthCloseSettingsResponse = api.getSettings()

    suspend fun updateSettings(body: UpdateMonthCloseSettingsRequest): MonthCloseSettingsResponse =
        api.updateSettings(body)

    fun thisDeviceId(): String = deviceIdentity.deviceId
}
