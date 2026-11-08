package com.dairyfarm.app.ui.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.local.entity.SyncOutboxEntity
import com.dairyfarm.app.data.local.entity.SyncProbeEntity
import com.dairyfarm.app.data.sync.SyncEngine
import com.dairyfarm.app.data.sync.SyncProbeRepository
import com.dairyfarm.app.data.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncStatusUiState(
    val online: Boolean = false,
    val pendingCount: Int = 0,
    val needsAttentionCount: Int = 0,
    val lastSuccessfulSyncAtMillis: Long? = null,
    val isSyncing: Boolean = false,
    val lastErrorMessage: String? = null,
    val needsAttention: List<SyncOutboxEntity> = emptyList(),
    val probes: List<SyncProbeEntity> = emptyList(),
    val message: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SyncStatusViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val syncProbeRepository: SyncProbeRepository,
    private val syncEngine: SyncEngine,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    private val refreshOnline = MutableStateFlow(0)

    val uiState: StateFlow<SyncStatusUiState> = combine(
        authRepository.session,
        refreshOnline,
    ) { session, _ -> session }
        .flatMapLatest { session ->
            if (session == null) {
                flowOf(SyncStatusUiState(online = isOnline()))
            } else {
                val farmId = session.farm.id
                combine(
                    syncProbeRepository.observePendingCount(farmId),
                    syncProbeRepository.observeNeedsAttentionCount(farmId),
                    syncProbeRepository.observeNeedsAttention(farmId),
                    syncProbeRepository.observeSyncState(farmId),
                    syncProbeRepository.observeProbes(farmId),
                ) { pending, attentionCount, attention, state, probes ->
                    SyncStatusUiState(
                        online = isOnline(),
                        pendingCount = pending,
                        needsAttentionCount = attentionCount,
                        lastSuccessfulSyncAtMillis = state?.lastSuccessfulSyncAtMillis,
                        isSyncing = state?.isSyncing == true,
                        lastErrorMessage = state?.lastErrorMessage,
                        needsAttention = attention,
                        probes = probes,
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncStatusUiState(online = isOnline()))

    fun refreshConnectivity() {
        refreshOnline.value = refreshOnline.value + 1
    }

    fun createProbe(title: String, body: String) {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            syncProbeRepository.createOfflineProbe(farmId, title, body)
            refreshConnectivity()
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            syncScheduler.enqueueImmediateSync()
            syncEngine.syncNow()
            refreshConnectivity()
        }
    }

    fun retryNeedsAttention() {
        val farmId = authRepository.session.value?.farm?.id ?: return
        viewModelScope.launch {
            syncProbeRepository.retryNeedsAttention(farmId)
            syncEngine.syncNow()
            refreshConnectivity()
        }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
