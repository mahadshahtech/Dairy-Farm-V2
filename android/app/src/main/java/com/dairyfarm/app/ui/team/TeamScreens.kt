package com.dairyfarm.app.ui.team

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.data.auth.SessionSnapshot
import com.dairyfarm.app.data.sync.AuditEventDto
import com.dairyfarm.app.data.sync.MembershipPermissions
import com.dairyfarm.app.data.sync.TeamInvitationDto
import com.dairyfarm.app.data.sync.TeamMemberDto
import com.dairyfarm.app.data.sync.TeamRepository
import com.dairyfarm.app.ui.components.DairyPasswordField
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
import com.dairyfarm.core.designsystem.ErrorState
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.ModuleNavCard
import com.dairyfarm.core.designsystem.SectionHeader
import com.dairyfarm.core.designsystem.StatusBadge
import com.dairyfarm.core.designsystem.StatusTone
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal val PERMISSION_LABELS: List<Pair<String, String>> = listOf(
    "customersView" to "View customers",
    "customersEdit" to "Edit customers",
    "milkSalesView" to "View milk sales",
    "milkSalesEdit" to "Edit milk sales",
    "expensesView" to "View expenses",
    "expensesEdit" to "Edit expenses",
    "expenseCategoriesEdit" to "Manage expense categories",
    "cattleView" to "View cattle",
    "cattleEdit" to "Edit cattle",
    "productionEdit" to "Milk production",
    "healthEdit" to "Health & veterinary",
    "breedingEdit" to "Breeding",
    "feedEdit" to "Feed",
    "financeView" to "Finance dashboards",
    "reportsExport" to "Reports & exports",
    "paymentsEdit" to "Customer payments",
    "settingsFarm" to "Farm settings",
    "teamManage" to "Team management",
)

internal fun MembershipPermissions.getField(key: String): Boolean = when (key) {
    "customersView" -> customersView
    "customersEdit" -> customersEdit
    "milkSalesView" -> milkSalesView
    "milkSalesEdit" -> milkSalesEdit
    "expensesView" -> expensesView
    "expensesEdit" -> expensesEdit
    "expenseCategoriesEdit" -> expenseCategoriesEdit
    "cattleView" -> cattleView
    "cattleEdit" -> cattleEdit
    "productionEdit" -> productionEdit
    "healthEdit" -> healthEdit
    "breedingEdit" -> breedingEdit
    "feedEdit" -> feedEdit
    "financeView" -> financeView
    "reportsExport" -> reportsExport
    "paymentsEdit" -> paymentsEdit
    "settingsFarm" -> settingsFarm
    "teamManage" -> teamManage
    else -> false
}

internal fun MembershipPermissions.withField(key: String, value: Boolean): MembershipPermissions =
    when (key) {
        "customersView" -> copy(customersView = value)
        "customersEdit" -> copy(customersEdit = value)
        "milkSalesView" -> copy(milkSalesView = value)
        "milkSalesEdit" -> copy(milkSalesEdit = value)
        "expensesView" -> copy(expensesView = value)
        "expensesEdit" -> copy(expensesEdit = value)
        "expenseCategoriesEdit" -> copy(expenseCategoriesEdit = value)
        "cattleView" -> copy(cattleView = value)
        "cattleEdit" -> copy(cattleEdit = value)
        "productionEdit" -> copy(productionEdit = value)
        "healthEdit" -> copy(healthEdit = value)
        "breedingEdit" -> copy(breedingEdit = value)
        "feedEdit" -> copy(feedEdit = value)
        "financeView" -> copy(financeView = value)
        "reportsExport" -> copy(reportsExport = value)
        "paymentsEdit" -> copy(paymentsEdit = value)
        "settingsFarm" -> copy(settingsFarm = value)
        "teamManage" -> copy(teamManage = value)
        else -> this
    }

@HiltViewModel
class TeamViewModel @Inject constructor(
    private val teamRepository: TeamRepository,
) : ViewModel() {
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _members = MutableStateFlow<List<TeamMemberDto>>(emptyList())
    val members: StateFlow<List<TeamMemberDto>> = _members
    private val _membersLoaded = MutableStateFlow(false)
    val membersLoaded: StateFlow<Boolean> = _membersLoaded
    private val _member = MutableStateFlow<TeamMemberDto?>(null)
    val member: StateFlow<TeamMemberDto?> = _member
    private val _invitations = MutableStateFlow<List<TeamInvitationDto>>(emptyList())
    val invitations: StateFlow<List<TeamInvitationDto>> = _invitations
    private val _audit = MutableStateFlow<List<AuditEventDto>>(emptyList())
    val audit: StateFlow<List<AuditEventDto>> = _audit
    private val _draftPermissions = MutableStateFlow<MembershipPermissions?>(null)
    val draftPermissions: StateFlow<MembershipPermissions?> = _draftPermissions
    private val _invitationLink = MutableStateFlow<String?>(null)
    val invitationLink: StateFlow<String?> = _invitationLink

    fun canManage() = teamRepository.canManageTeam()

    fun clearError() {
        _error.value = null
    }

    fun clearInvitationLink() {
        _invitationLink.value = null
    }

    fun loadMembers() {
        if (!canManage()) {
            _error.value = "Missing team management permission"
            _membersLoaded.value = true
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _members.value = teamRepository.listMembers()
                _membersLoaded.value = true
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not load team"
                _membersLoaded.value = true
            } finally {
                _busy.value = false
            }
        }
    }

    fun loadMember(membershipId: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _member.value = teamRepository.getMember(membershipId)
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not load member"
            } finally {
                _busy.value = false
            }
        }
    }

    fun loadInvitations() {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _invitations.value = teamRepository.listInvitations()
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not load invitations"
            } finally {
                _busy.value = false
            }
        }
    }

    fun loadAudit() {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                _audit.value = teamRepository.audit(limit = 80)
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not load audit log"
            } finally {
                _busy.value = false
            }
        }
    }

    fun invite(email: String, phone: String, role: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                val res = teamRepository.invite(
                    email = email.ifBlank { null },
                    phone = phone.ifBlank { null },
                    role = role,
                )
                _invitationLink.value = res.invitationLink
                loadInvitations()
                onDone()
            } catch (e: Exception) {
                _error.value = e.message ?: "Invite failed"
            } finally {
                _busy.value = false
            }
        }
    }

    fun cancelInvitation(id: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                teamRepository.cancelInvitation(id)
                loadInvitations()
            } catch (e: Exception) {
                _error.value = e.message ?: "Cancel failed"
            } finally {
                _busy.value = false
            }
        }
    }

    fun resendInvitation(id: String) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                val res = teamRepository.resendInvitation(id)
                _invitationLink.value = res.invitationLink
                loadInvitations()
            } catch (e: Exception) {
                _error.value = e.message ?: "Resend failed"
            } finally {
                _busy.value = false
            }
        }
    }

    fun setStatus(membershipId: String, status: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                teamRepository.setStatus(membershipId, status)
                loadMember(membershipId)
                loadMembers()
                onDone()
            } catch (e: Exception) {
                _error.value = e.message ?: "Status update failed"
            } finally {
                _busy.value = false
            }
        }
    }

    fun removeMember(membershipId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                teamRepository.removeMember(membershipId)
                onDone()
            } catch (e: Exception) {
                _error.value = e.message ?: "Remove failed"
            } finally {
                _busy.value = false
            }
        }
    }

    fun resetPermissionDraft() {
        _draftPermissions.value = null
    }

    fun beginPermissionEdit(member: TeamMemberDto) {
        _draftPermissions.value = member.permissions
    }

    fun togglePermission(key: String, enabled: Boolean) {
        val current = _draftPermissions.value ?: return
        _draftPermissions.value = current.withField(key, enabled)
    }

    fun savePermissions(membershipId: String, onDone: () -> Unit) {
        val perms = _draftPermissions.value ?: return
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                teamRepository.updatePermissions(membershipId, perms)
                loadMember(membershipId)
                onDone()
            } catch (e: Exception) {
                _error.value = e.message ?: "Save failed"
            } finally {
                _busy.value = false
            }
        }
    }

    fun acceptInvite(
        token: String,
        fullName: String,
        password: String,
        onAccepted: (SessionSnapshot) -> Unit,
    ) {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            try {
                val snap = teamRepository.acceptInvitation(
                    token = token,
                    fullName = fullName.ifBlank { null },
                    password = password.ifBlank { null },
                )
                onAccepted(snap)
            } catch (e: Exception) {
                _error.value = e.message ?: "Could not accept invitation"
            } finally {
                _busy.value = false
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamOverviewScreen(
    onBack: () -> Unit,
    onMember: (String) -> Unit,
    onInvite: () -> Unit,
    onInvitations: () -> Unit,
    onAudit: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    val members by vm.members.collectAsStateWithLifecycle()
    val membersLoaded by vm.membersLoaded.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.loadMembers() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Team", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            SectionHeader(
                title = "Team & access",
                subtitle = "Members, invitations, and permissions. Changes apply on the server immediately. Owner is included in the member list.",
            )
            CompactMetricCard(
                label = "Members",
                value = when {
                    !membersLoaded || (busy && members.isEmpty()) -> "—"
                    else -> members.size.toString()
                },
                iconKind = DairyFarmIconKind.Team,
            )
            ModuleNavCard(
                title = "Invite member",
                subtitle = "Email or phone invitation",
                iconKind = DairyFarmIconKind.Invite,
                onClick = onInvite,
            )
            ModuleNavCard(
                title = "Pending invitations",
                subtitle = "Cancel or resend open invites",
                iconKind = DairyFarmIconKind.Alert,
                onClick = onInvitations,
            )
            ModuleNavCard(
                title = "Audit history",
                subtitle = "Team actions on this farm",
                iconKind = DairyFarmIconKind.History,
                onClick = onAudit,
            )
            DairyFarmSectionLabel("Members")
            when {
                error != null && members.isEmpty() -> ErrorState(
                    message = error ?: "Could not load team",
                    onRetry = { vm.loadMembers() },
                )
                !membersLoaded || (busy && members.isEmpty()) -> LoadingSkeleton(lines = 4)
                members.isEmpty() -> EmptyState(
                    title = "No members on this farm",
                    message = "The server returned an empty membership list. Invite someone to join.",
                    actionLabel = if (vm.canManage()) "Invite member" else null,
                    onAction = if (vm.canManage()) onInvite else null,
                )
                else -> {
                    error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    members.forEach { m ->
                        val tone = when (m.status.uppercase()) {
                            "ACTIVE" -> StatusTone.Positive
                            "DISABLED", "SUSPENDED" -> StatusTone.Danger
                            else -> StatusTone.Neutral
                        }
                        DairyFarmSurfaceCard(onClick = { onMember(m.membershipId) }) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
                            ) {
                                ColorfulIconTile(kind = DairyFarmIconKind.Team, size = 40.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(m.fullName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        m.role,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DairyFarmColors.MutedText,
                                    )
                                    m.email?.let {
                                        Text(it, style = MaterialTheme.typography.labelSmall, color = DairyFarmColors.MutedText)
                                    }
                                }
                                StatusBadge(text = m.status, tone = tone)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun MemberDetailScreen(
    membershipId: String,
    onBack: () -> Unit,
    onEditPermissions: () -> Unit,
    onRemoved: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    val member by vm.member.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var confirmSuspend by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    LaunchedEffect(membershipId) { vm.loadMember(membershipId) }

    val m = member
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(m?.fullName ?: "Member", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            error?.let { ErrorState(message = it) }
            if (busy && m == null) {
                LoadingSkeleton(lines = 4)
            } else if (m != null) {
                DairyFarmSurfaceCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                        ColorfulIconTile(kind = DairyFarmIconKind.Team, size = 44.dp)
                        Column {
                            Text(m.fullName, style = MaterialTheme.typography.titleMedium)
                            Text(m.role, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                            StatusBadge(
                                text = m.status,
                                tone = if (m.status == "ACTIVE") StatusTone.Positive else StatusTone.Danger,
                            )
                        }
                    }
                    Spacer(Modifier.height(DairyFarmSpacing.sm))
                    m.email?.let { Text("Email · $it", style = MaterialTheme.typography.bodySmall) }
                    m.phone?.let { Text("Phone · $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (m.role == "OWNER") {
                    DairyFarmSurfaceCard {
                        Text(
                            "Owner permissions are implicit and cannot be edited here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                    }
                } else {
                    PrimaryLoadingButton(
                        text = "Edit permissions",
                        loading = false,
                        onClick = {
                            vm.beginPermissionEdit(m)
                            onEditPermissions()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (m.status == "ACTIVE") {
                        TextButton(onClick = { confirmSuspend = true }) {
                            Text("Suspend member", color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        PrimaryLoadingButton(
                            text = "Reactivate member",
                            loading = busy,
                            onClick = { vm.setStatus(membershipId, "ACTIVE") {} },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(onClick = { confirmRemove = true }) {
                        Text("Remove from farm", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }

    if (confirmSuspend) {
        AlertDialog(
            onDismissRequest = { confirmSuspend = false },
            title = { Text("Suspend member?") },
            text = { Text("They will lose access until reactivated. Active sessions are revoked on the server.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSuspend = false
                        vm.setStatus(membershipId, "DISABLED") {}
                    },
                ) { Text("Suspend") }
            },
            dismissButton = {
                TextButton(onClick = { confirmSuspend = false }) { Text("Cancel") }
            },
        )
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove member?") },
            text = { Text("This disables their farm membership. They must be re-invited to return.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRemove = false
                        vm.removeMember(membershipId, onRemoved)
                    },
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InviteMemberScreen(
    onBack: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("EMPLOYEE") }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val link by vm.invitationLink.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Invite", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            DairyFarmSurfaceCard {
                Text(
                    "Provide email or phone. In development builds, copy the invitation link from the response.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            DairyTextField(email, { email = it }, "Email (optional)")
            DairyTextField(phone, { phone = it }, "Phone (optional)")
            Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs)) {
                FilterChip(selected = role == "EMPLOYEE", onClick = { role = "EMPLOYEE" }, label = { Text("Employee") })
                FilterChip(selected = role == "MANAGER", onClick = { role = "MANAGER" }, label = { Text("Manager") })
            }
            error?.let { ErrorState(message = it) }
            link?.let {
                DairyFarmSurfaceCard {
                    Text("Invitation link", style = MaterialTheme.typography.labelMedium)
                    Text(it, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                    TextButton(onClick = { copyToClipboard(context, it) }) { Text("Copy link") }
                }
            }
            PrimaryLoadingButton(
                text = "Send invitation",
                loading = busy,
                enabled = email.isNotBlank() || phone.isNotBlank(),
                onClick = { vm.invite(email, phone, role) {} },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingInvitationsScreen(
    onBack: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    val invitations by vm.invitations.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val link by vm.invitationLink.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pending = invitations.filter { it.status == "PENDING" }

    LaunchedEffect(Unit) { vm.loadInvitations() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Invitations", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            error?.let { ErrorState(message = it, onRetry = { vm.loadInvitations() }) }
            link?.let {
                DairyFarmSurfaceCard {
                    Text("Latest invitation link", style = MaterialTheme.typography.labelMedium)
                    Text(it, style = MaterialTheme.typography.bodySmall, color = DairyFarmColors.MutedText)
                    Row {
                        TextButton(onClick = { copyToClipboard(context, it) }) { Text("Copy link") }
                        TextButton(onClick = { vm.clearInvitationLink() }) { Text("Dismiss") }
                    }
                }
            }
            when {
                busy && pending.isEmpty() -> LoadingSkeleton(lines = 3)
                pending.isEmpty() -> EmptyState(
                    title = "No pending invitations",
                    message = "New invites appear here until they are accepted or expire.",
                )
                else -> pending.forEach { inv ->
                    DairyFarmSurfaceCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                            ColorfulIconTile(kind = DairyFarmIconKind.Invite, size = 36.dp)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    inv.email ?: inv.phone ?: "Invite",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    "${inv.role ?: "—"} · expires ${inv.expiresAt.take(10)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DairyFarmColors.MutedText,
                                )
                                Row {
                                    TextButton(onClick = { vm.resendInvitation(inv.id) }, enabled = !busy) {
                                        Text("Resend")
                                    }
                                    TextButton(onClick = { vm.cancelInvitation(inv.id) }, enabled = !busy) {
                                        Text("Cancel")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionEditorScreen(
    membershipId: String,
    onBack: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    val draft by vm.draftPermissions.collectAsStateWithLifecycle()
    val member by vm.member.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    LaunchedEffect(membershipId) {
        vm.resetPermissionDraft()
        vm.loadMember(membershipId)
    }
    LaunchedEffect(member, membershipId) {
        val m = member
        if (m != null && m.membershipId == membershipId && draft == null) {
            vm.beginPermissionEdit(m)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Permissions", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.xs),
        ) {
            error?.let { ErrorState(message = it) }
            val perms = draft
            if (perms == null) {
                LoadingSkeleton(lines = 6)
            } else {
                DairyFarmSurfaceCard {
                    Text(
                        "Toggle access for this member. Owner permissions are not edited here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
                PERMISSION_LABELS.forEach { (key, label) ->
                    DairyFarmSurfaceCard {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(label, Modifier.weight(1f).padding(end = DairyFarmSpacing.sm), style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = perms.getField(key),
                                onCheckedChange = { vm.togglePermission(key, it) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(DairyFarmSpacing.sm))
                PrimaryLoadingButton(
                    text = "Save permissions",
                    loading = busy,
                    onClick = { vm.savePermissions(membershipId, onBack) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamAuditScreen(
    onBack: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    val events by vm.audit.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.loadAudit() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Audit", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            error?.let { ErrorState(message = it, onRetry = { vm.loadAudit() }) }
            when {
                busy && events.isEmpty() -> LoadingSkeleton(lines = 4)
                events.isEmpty() -> EmptyState(
                    title = "No audit events",
                    message = "Team actions on this farm will appear here.",
                )
                else -> events.forEach { ev ->
                    DairyFarmSurfaceCard {
                        Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                            ColorfulIconTile(kind = DairyFarmIconKind.History, size = 36.dp)
                            Column {
                                Text(ev.action, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${ev.entityType}${ev.entityId?.let { " · $it" } ?: ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DairyFarmColors.MutedText,
                                )
                                Text(
                                    ev.createdAt.take(19).replace('T', ' '),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DairyFarmColors.MutedText,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

/**
 * Accept farm invitation (deep link `dairyfarm://invite/accept?token=…` or manual token entry).
 * Dev/testing: copy invitationLink from pending invitations when the server exposes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AcceptInviteScreen(
    initialToken: String,
    onAccepted: (SessionSnapshot) -> Unit,
    onBack: () -> Unit,
    vm: TeamViewModel = hiltViewModel(),
) {
    var token by remember(initialToken) { mutableStateOf(initialToken) }
    var fullName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Accept invite", style = MaterialTheme.typography.titleLarge) },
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
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = DairyFarmSpacing.screen, vertical = DairyFarmSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(DairyFarmSpacing.cardGap),
        ) {
            DairyFarmSurfaceCard {
                Text(
                    "New users: enter your name and password. Existing users: sign in first or leave password blank if already authenticated.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DairyFarmColors.MutedText,
                )
            }
            DairyTextField(token, { token = it }, "Invitation token")
            DairyTextField(fullName, { fullName = it }, "Full name (new accounts)")
            DairyPasswordField(
                value = password,
                onValueChange = { password = it },
                label = "Password (new accounts)",
                visible = passwordVisible,
                onToggleVisibility = { passwordVisible = !passwordVisible },
            )
            error?.let { ErrorState(message = it) }
            PrimaryLoadingButton(
                text = "Accept & join farm",
                loading = busy,
                enabled = token.length >= 20,
                onClick = { vm.acceptInvite(token, fullName, password, onAccepted) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Invitation link", text))
}
