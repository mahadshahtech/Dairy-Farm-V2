package com.dairyfarm.app.ui.settings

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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dairyfarm.app.R
import com.dairyfarm.app.data.auth.AuthRepository
import com.dairyfarm.app.data.sync.FarmProfileDto
import com.dairyfarm.app.data.sync.FarmSettingsRepository
import com.dairyfarm.app.data.sync.UpdateFarmRequest
import com.dairyfarm.app.ui.components.DairyTextField
import com.dairyfarm.app.ui.components.PrimaryLoadingButton
import com.dairyfarm.core.designsystem.ColorfulIconTile
import com.dairyfarm.core.designsystem.DairyFarmColors
import com.dairyfarm.core.designsystem.DairyFarmIconKind
import com.dairyfarm.core.designsystem.DairyFarmSectionLabel
import com.dairyfarm.core.designsystem.DairyFarmSpacing
import com.dairyfarm.core.designsystem.DairyFarmSurfaceCard
import com.dairyfarm.core.designsystem.ErrorState
import com.dairyfarm.core.designsystem.LoadingSkeleton
import com.dairyfarm.core.designsystem.SuccessFeedback
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException

@HiltViewModel
class FarmSettingsViewModel @Inject constructor(
    private val repo: FarmSettingsRepository,
    private val authRepository: AuthRepository,
) : ViewModel() {
    private val _farm = MutableStateFlow<FarmProfileDto?>(null)
    val farm: StateFlow<FarmProfileDto?> = _farm
    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    val canEdit: Boolean get() = repo.canEditSettings()

    fun clearSaved() {
        _saved.value = false
    }

    /** Session snapshot used to paint fields before/without network. */
    fun sessionFarmSeed(): FarmProfileDto? {
        val farm = authRepository.session.value?.farm ?: return null
        return FarmProfileDto(
            id = farm.id,
            name = farm.name,
            address = farm.address,
            currencyCode = farm.currencyCode,
            volumeUnit = farm.volumeUnit,
            defaultMilkRate = farm.defaultMilkRate,
            herdSizeEstimate = farm.herdSizeEstimate,
            farmType = farm.farmType,
            timezone = farm.timezone,
            contactPhone = null,
            contactEmail = null,
        )
    }

    fun load() {
        viewModelScope.launch {
            _error.value = null
            _saved.value = false
            if (_farm.value == null) {
                sessionFarmSeed()?.let { _farm.value = it }
            }
            _loading.value = _farm.value == null
            try {
                val remote = withTimeoutOrNull(12_000) { repo.getFarm() }
                if (remote != null) {
                    _farm.value = remote
                    _error.value = null
                } else if (_farm.value == null) {
                    _error.value = "Could not load farm settings (timeout)"
                } else {
                    _error.value = "Showing saved session values — server refresh timed out"
                }
            } catch (e: Exception) {
                if (_farm.value == null) {
                    _error.value = httpMessage(e)
                } else {
                    _error.value = "Showing saved session values — ${httpMessage(e)}"
                }
            } finally {
                _loading.value = false
            }
        }
    }

    fun save(request: UpdateFarmRequest) {
        if (!canEdit) {
            _error.value = "Missing settingsFarm permission"
            return
        }
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            _saved.value = false
            try {
                _farm.value = repo.updateFarm(request)
                _saved.value = true
            } catch (e: Exception) {
                _error.value = httpMessage(e)
            } finally {
                _busy.value = false
            }
        }
    }

    private fun httpMessage(e: Exception): String {
        if (e is HttpException) {
            return e.response()?.errorBody()?.string()?.takeIf { it.isNotBlank() }
                ?: (e.message() ?: "Request failed")
        }
        return e.message ?: "Request failed"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmSettingsScreen(
    onBack: () -> Unit,
    vm: FarmSettingsViewModel = hiltViewModel(),
) {
    val farm by vm.farm.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()

    var name by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var timezone by remember { mutableStateOf("Asia/Karachi") }
    var currencyCode by remember { mutableStateOf("PKR") }
    var volumeUnit by remember { mutableStateOf("L") }
    var defaultMilkRate by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var contactEmail by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(farm) {
        farm?.let {
            name = it.name
            address = it.address.orEmpty()
            timezone = it.timezone ?: "Asia/Karachi"
            currencyCode = it.currencyCode ?: "PKR"
            volumeUnit = it.volumeUnit ?: "L"
            defaultMilkRate = it.defaultMilkRate.orEmpty()
            contactPhone = it.contactPhone.orEmpty()
            contactEmail = it.contactEmail.orEmpty()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_farm_title), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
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
                Row(horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm)) {
                    ColorfulIconTile(kind = DairyFarmIconKind.Settings, size = 40.dp)
                    Column {
                        Text(
                            stringResource(R.string.settings_farm_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = DairyFarmColors.MutedText,
                        )
                        if (!vm.canEdit) {
                            Spacer(Modifier.height(DairyFarmSpacing.xxs))
                            Text(
                                stringResource(R.string.settings_farm_readonly),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (loading && farm == null) {
                LoadingSkeleton(lines = 4)
            }

            SuccessFeedback(
                visible = saved,
                message = stringResource(R.string.settings_farm_saved),
                onDismiss = { vm.clearSaved() },
            )
            if (saved) {
                Text(
                    stringResource(R.string.settings_farm_saved),
                    color = DairyFarmColors.ForestGreen,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            error?.let {
                if (farm == null) {
                    ErrorState(message = it, onRetry = { vm.load() })
                } else {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            if (farm != null || !loading) {
                DairyFarmSectionLabel("Farm profile")
                DairyTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.settings_farm_name),
                    enabled = vm.canEdit,
                )
                DairyTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = stringResource(R.string.settings_farm_address),
                    enabled = vm.canEdit,
                )

                DairyFarmSectionLabel("Units & defaults")
                DairyTextField(
                    value = timezone,
                    onValueChange = { timezone = it },
                    label = stringResource(R.string.settings_farm_timezone),
                    enabled = vm.canEdit,
                )
                DairyTextField(
                    value = currencyCode,
                    onValueChange = { currencyCode = it.uppercase().take(3) },
                    label = stringResource(R.string.settings_farm_currency),
                    enabled = vm.canEdit,
                )
                DairyTextField(
                    value = volumeUnit,
                    onValueChange = { volumeUnit = it },
                    label = stringResource(R.string.settings_farm_volume),
                    enabled = vm.canEdit,
                )
                DairyTextField(
                    value = defaultMilkRate,
                    onValueChange = { defaultMilkRate = it },
                    label = stringResource(R.string.settings_farm_rate),
                    enabled = vm.canEdit,
                )

                DairyFarmSectionLabel("Contact")
                DairyTextField(
                    value = contactPhone,
                    onValueChange = { contactPhone = it },
                    label = stringResource(R.string.settings_farm_phone),
                    enabled = vm.canEdit,
                )
                DairyTextField(
                    value = contactEmail,
                    onValueChange = { contactEmail = it },
                    label = stringResource(R.string.settings_farm_email),
                    enabled = vm.canEdit,
                )

                if (vm.canEdit) {
                    PrimaryLoadingButton(
                        text = stringResource(R.string.settings_farm_save),
                        loading = busy,
                        enabled = name.isNotBlank(),
                        onClick = {
                            vm.save(
                                UpdateFarmRequest(
                                    name = name.trim(),
                                    address = address.trim().ifBlank { null },
                                    timezone = timezone.trim(),
                                    currencyCode = currencyCode.trim().uppercase(),
                                    volumeUnit = volumeUnit.trim().ifBlank { "L" },
                                    defaultMilkRate = defaultMilkRate.trim().ifBlank { null },
                                    contactPhone = contactPhone.trim().ifBlank { null },
                                    contactEmail = contactEmail.trim().ifBlank { null },
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(DairyFarmSpacing.md))
        }
    }
}
