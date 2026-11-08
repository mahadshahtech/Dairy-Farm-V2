package com.dairyfarm.app.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dairyfarm.app.R
import com.dairyfarm.app.ui.components.DairyTextField
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.CompactMetricCard
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.EmptyState
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.StatusTone
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncStatusScreen(
    onBack: () -> Unit,
    viewModel: SyncStatusViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf("Sync probe note") }
    var body by remember { mutableStateOf("Offline-first infrastructure check") }

    LaunchedEffect(Unit) { viewModel.refreshConnectivity() }

    val syncLabel = when {
        state.isSyncing -> "Syncing"
        state.needsAttentionCount > 0 -> "Needs attention"
        state.pendingCount > 0 -> "Pending upload"
        else -> "Synced"
    }
    val syncTone = when {
        state.needsAttentionCount > 0 -> StatusTone.Danger
        state.pendingCount > 0 -> StatusTone.Warning
        state.isSyncing -> StatusTone.Info
        else -> StatusTone.Positive
    }
    // Connectivity is independent of last sync error (e.g. stale "Offline" from IOException).
    val showSyncIssue = state.lastErrorMessage
        ?.takeIf { it.isNotBlank() }
        ?.takeIf { msg ->
            when {
                msg.equals("Offline", ignoreCase = true) -> !state.online
                state.needsAttentionCount > 0 || state.pendingCount > 0 -> true
                state.lastSuccessfulSyncAtMillis == null -> true
                else -> false
            }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Data & Sync", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            DairyFarmSectionLabel("Connectivity")
            DairyFarmSurfaceCard {
                Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                    ColorfulIconTile(kind = DairyFarmIconKind.Sync, size = 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Device network", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Whether this device can reach the internet right now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                        Spacer(Modifier.height(DairyFarmSpacing.xxs))
                        StatusBadge(
                            text = if (state.online) "Online" else "Offline",
                            tone = if (state.online) StatusTone.Positive else StatusTone.Danger,
                        )
                    }
                }
            }

            DairyFarmSectionLabel("Synchronization")
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.metricGap),
            ) {
                CompactMetricCard(
                    label = "Pending",
                    value = state.pendingCount.toString(),
                    iconKind = DairyFarmIconKind.Sync,
                    modifier = Modifier.weight(1f),
                )
                CompactMetricCard(
                    label = "Attention",
                    value = state.needsAttentionCount.toString(),
                    iconKind = DairyFarmIconKind.Alert,
                    modifier = Modifier.weight(1f),
                    enterDelayMs = 40,
                )
            }

            DairyFarmSurfaceCard {
                StatusBadge(text = syncLabel, tone = syncTone)
                Spacer(Modifier.height(DairyFarmSpacing.xs))
                Text(
                    "Last successful sync",
                    style = MaterialTheme.typography.labelMedium,
                    color = DairyFarmColors.MutedText,
                )
                Text(
                    state.lastSuccessfulSyncAtMillis?.let {
                        DateFormat.getDateTimeInstance().format(Date(it))
                    } ?: "Never",
                    style = MaterialTheme.typography.bodyMedium,
                )
                showSyncIssue?.let { issue ->
                    Spacer(Modifier.height(DairyFarmSpacing.xs))
                    Text(
                        "Last sync issue: $issue",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            PrimaryLoadingButton(
                text = "Sync now",
                loading = state.isSyncing,
                onClick = {
                    viewModel.refreshConnectivity()
                    viewModel.syncNow()
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.needsAttentionCount > 0) {
                PrimaryLoadingButton(
                    text = "Retry needs attention",
                    loading = false,
                    onClick = viewModel::retryNeedsAttention,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (state.needsAttention.isNotEmpty()) {
                DairyFarmSectionLabel("Needs attention")
                state.needsAttention.forEach { item ->
                    DairyFarmSurfaceCard {
                        Text("${item.entityType} · ${item.op}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (item.lastErrorCode == "period_closed") {
                                "${stringResource(R.string.sync_error_period_closed)}: ${stringResource(R.string.sync_period_closed_hint)}"
                            } else {
                                "${item.lastErrorCode ?: "error"}: ${item.lastErrorMessage ?: ""}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else if (!state.isSyncing && state.pendingCount == 0 && state.needsAttentionCount == 0) {
                EmptyState(
                    title = "Queue is clear",
                    message = "No pending uploads or conflicts on this device.",
                )
            }

            DairyFarmSectionLabel("Sync probe")
            DairyFarmSurfaceCard {
                Text(
                    "Creates a local note and outbox entry to prove offline sync. Not a farm business module.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            DairyTextField(title, { title = it }, "Title")
            DairyTextField(body, { body = it }, "Body")
            PrimaryLoadingButton(
                text = "Save probe offline",
                loading = false,
                onClick = {
                    if (title.isNotBlank()) {
                        viewModel.createProbe(title.trim(), body.trim())
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.probes.isNotEmpty()) {
                DairyFarmSectionLabel("Local probes")
                state.probes.forEach { probe ->
                    DairyFarmSurfaceCard {
                        Text(probe.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${probe.syncState} · v${probe.serverVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}
