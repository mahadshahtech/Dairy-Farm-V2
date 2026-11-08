package com.dairyfarm.app.data.auth

import com.dairyfarm.app.data.local.FarmDatabaseManager
import com.dairyfarm.app.data.sync.SyncScheduler
import com.squareup.moshi.Moshi
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException

sealed class AuthResult<out T> {
    data class Ok<T>(val value: T) : AuthResult<T>()
    data class Err(val message: String) : AuthResult<Nothing>()
}

/**
 * Offline revocation: API/sync 401 handling clears or refreshes the local session (see [clearLocalSession],
 * OkHttp authenticator, [SyncEngine]). Access tokens expire by server TTL; permission changes are always
 * enforced on the server on each request — client-side permission checks are UX hints only.
 */
@Singleton
class AuthRepository @Inject constructor(
    private val api: AuthApi,
    private val tokenStore: SecureTokenStore,
    private val moshi: Moshi,
    private val dbManager: FarmDatabaseManager,
    private val syncScheduler: SyncScheduler,
) {
    private val refreshMutex = Mutex()

    private val _session = MutableStateFlow(tokenStore.readSession())
    val session: StateFlow<SessionSnapshot?> = _session.asStateFlow()

    fun currentAccessToken(): String? = _session.value?.accessToken

    private suspend fun persist(dto: AuthSessionDto): SessionSnapshot {
        val previousFarm = _session.value?.farm?.id
        val snap = SessionSnapshot(
            accessToken = dto.accessToken,
            refreshToken = dto.refreshToken,
            user = dto.user,
            farm = dto.farm,
            membership = dto.membership,
        )
        if (previousFarm != null && previousFarm != snap.farm.id) {
            dbManager.wipeFarm(previousFarm)
        }
        tokenStore.saveSession(snap)
        _session.value = snap
        dbManager.bindSession(
            farmId = snap.farm.id,
            userId = snap.user.id,
            membershipId = snap.membership.id,
            role = snap.membership.role,
        )
        syncScheduler.ensurePeriodicSync()
        return snap
    }

    fun clearLocalSession() {
        _session.value = null
        tokenStore.clear()
    }

    /** Updates cached farm profile after a successful server settings PATCH. */
    fun patchLocalFarm(farm: FarmDto) {
        val current = _session.value ?: return
        val next = current.copy(farm = farm)
        tokenStore.saveSession(next)
        _session.value = next
    }

    suspend fun registerFarm(request: RegisterFarmRequest): AuthResult<SessionSnapshot> =
        runCatchingApi { persist(api.registerFarm(request)) }

    suspend fun login(identifier: String, password: String): AuthResult<SessionSnapshot> =
        runCatchingApi { persist(api.login(LoginRequest(identifier, password))) }

    /** Full session bind after invite accept or similar server-issued session payloads. */
    suspend fun establishSessionFromServer(dto: AuthSessionDto): SessionSnapshot = persist(dto)

    data class PendingLocalData(
        val pendingOutbox: Int,
        val pendingReceipts: Int,
    ) {
        val hasPending: Boolean get() = pendingOutbox > 0 || pendingReceipts > 0
    }

    /** Inspect unsynced local work before wiping the farm database. */
    suspend fun pendingLocalData(): PendingLocalData {
        val farmId = _session.value?.farm?.id ?: return PendingLocalData(0, 0)
        val db = dbManager.dbForFarm(farmId)
        return PendingLocalData(
            pendingOutbox = db.syncOutboxDao().countPendingOrAttention(),
            pendingReceipts = db.expenseDao().countPendingReceipts(farmId) +
                db.cattleDao().countPendingPhotos(farmId),
        )
    }

    /**
     * @param discardUnsynced when true, explicitly discards local outbox/receipts by wiping.
     *        When false and pending data exists, caller should not invoke this — use UI guard.
     * Auth tokens are always cleared and server logout is attempted for isolation.
     */
    suspend fun logout(discardUnsynced: Boolean = true) {
        val farmId = _session.value?.farm?.id
        val refresh = _session.value?.refreshToken
        // Revoke auth first so credentials cannot be reused while wiping.
        clearLocalSession()
        if (refresh != null) {
            runCatching { api.logout(RefreshRequest(refresh)) }
        }
        if (discardUnsynced) {
            if (farmId != null) {
                dbManager.wipeFarm(farmId)
            } else {
                dbManager.wipeCurrentIfAny()
            }
        } else if (farmId != null) {
            // Keep Room file but close handle; next login to same farm reopens it.
            dbManager.closeFarm(farmId)
        }
    }

    suspend fun refreshSessionIfNeeded(): Boolean = refreshMutex.withLock {
        val current = _session.value ?: tokenStore.readSession() ?: return false
        return try {
            val dto = api.refresh(RefreshRequest(current.refreshToken))
            persist(dto)
            true
        } catch (_: Exception) {
            val farmId = current.farm.id
            clearLocalSession()
            dbManager.wipeFarm(farmId)
            false
        }
    }

    suspend fun restoreSession(): SessionSnapshot? {
        val local = tokenStore.readSession() ?: return null
        _session.value = local
        dbManager.bindSession(
            farmId = local.farm.id,
            userId = local.user.id,
            membershipId = local.membership.id,
            role = local.membership.role,
        )
        syncScheduler.ensurePeriodicSync()
        return try {
            api.me("Bearer ${local.accessToken}")
            local
        } catch (e: HttpException) {
            if (e.code() == 401) {
                if (refreshSessionIfNeeded()) _session.value else null
            } else {
                local
            }
        } catch (_: IOException) {
            local
        }
    }

    suspend fun forgotPassword(identifier: String): AuthResult<ForgotPasswordResponse> =
        runCatchingApi { api.forgotPassword(ForgotPasswordRequest(identifier)) }

    suspend fun resetPassword(token: String, newPassword: String): AuthResult<Unit> =
        runCatchingApi {
            val response = api.resetPassword(ResetPasswordRequest(token, newPassword))
            if (!response.isSuccessful) {
                throw HttpException(response)
            }
        }

    suspend fun refreshWithToken(refreshToken: String): AuthSessionDto {
        return api.refresh(RefreshRequest(refreshToken))
    }

    fun applyRefreshedSession(dto: AuthSessionDto) {
        val snap = SessionSnapshot(
            accessToken = dto.accessToken,
            refreshToken = dto.refreshToken,
            user = dto.user,
            farm = dto.farm,
            membership = dto.membership,
        )
        tokenStore.saveSession(snap)
        _session.value = snap
    }

    private suspend fun <T> runCatchingApi(block: suspend () -> T): AuthResult<T> {
        return try {
            AuthResult.Ok(block())
        } catch (e: HttpException) {
            AuthResult.Err(parseError(e))
        } catch (_: IOException) {
            AuthResult.Err("Unable to reach the server. Check your connection and API URL.")
        } catch (e: Exception) {
            AuthResult.Err(e.message ?: "Something went wrong")
        }
    }

    private fun parseError(e: HttpException): String {
        val raw = e.response()?.errorBody()?.string().orEmpty()
        val parsed = runCatching {
            moshi.adapter(ApiErrorBody::class.java).fromJson(raw)
        }.getOrNull()
        return parsed?.message ?: when (e.code()) {
            401 -> "Invalid email/phone or password"
            409 -> "An account with this email or phone already exists"
            429 -> "Too many attempts. Please try again later."
            else -> "Request failed (${e.code()})"
        }
    }
}
