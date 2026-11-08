package com.dairyfarm.app.data.sync

import com.dairyfarm.app.data.auth.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FarmSettingsRepository @Inject constructor(
    private val api: FarmSettingsApi,
    private val authRepository: AuthRepository,
) {
    fun canEditSettings(): Boolean {
        val s = authRepository.session.value ?: return false
        if (s.membership.role == "OWNER") return true
        return s.membership.permissions?.get("settingsFarm") == true
    }

    suspend fun getFarm(): FarmProfileDto = api.getFarm()

    suspend fun updateFarm(body: UpdateFarmRequest): FarmProfileDto {
        val response = api.updateFarm(body)
        authRepository.patchLocalFarm(response.farm.toFarmDto())
        return response.farm
    }
}
