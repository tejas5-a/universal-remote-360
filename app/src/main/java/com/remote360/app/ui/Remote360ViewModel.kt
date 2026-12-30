package com.remote360.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.remote360.app.data.discovery.NsdMdnsDiscoveryProvider
import com.remote360.app.data.discovery.SsdpDiscoveryProvider
import com.remote360.app.domain.manager.AutomationEngine
import com.remote360.app.domain.manager.CommandRouter
import com.remote360.app.domain.manager.ConnectionManager
import com.remote360.app.domain.manager.DeviceCapabilityManager
import com.remote360.app.domain.model.AcState
import com.remote360.app.domain.model.AppSettings
import com.remote360.app.domain.model.AutomationSequence
import com.remote360.app.domain.model.AutomationStep
import com.remote360.app.domain.model.CommandHistoryEntry
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.DiscoveredDevice
import com.remote360.app.domain.model.IrHardwareStatus
import com.remote360.app.domain.model.IrProfile
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.model.SmartHomeEntity
import com.remote360.app.domain.model.ThemeMode
import com.remote360.app.domain.repository.AutomationRepository
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.domain.repository.HistoryRepository
import com.remote360.app.domain.repository.ProfileRepository
import com.remote360.app.domain.repository.SettingsRepository
import com.remote360.app.protocol.ble.BleServiceSummary
import com.remote360.app.protocol.ble.BluetoothBleAdapter
import com.remote360.app.protocol.btclassic.BluetoothClassicAdapter
import com.remote360.app.protocol.infrared.InfraredAdapter
import com.remote360.app.protocol.smarthome.HomeAssistantAdapter
import com.remote360.app.protocol.smarthome.MatterAdapter
import com.remote360.app.security.NetworkSafetyGuard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class UiToast(
    val message: String,
    val isError: Boolean = false,
    val isOneWayWarning: Boolean = false
)

@HiltViewModel
class Remote360ViewModel @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val profileRepository: ProfileRepository,
    private val historyRepository: HistoryRepository,
    private val automationRepository: AutomationRepository,
    private val settingsRepository: SettingsRepository,
    private val connectionManager: ConnectionManager,
    private val commandRouter: CommandRouter,
    val capabilityManager: DeviceCapabilityManager,
    private val automationEngine: AutomationEngine,
    private val nsdProvider: NsdMdnsDiscoveryProvider,
    private val ssdpProvider: SsdpDiscoveryProvider,
    private val bleAdapter: BluetoothBleAdapter,
    private val btClassicAdapter: BluetoothClassicAdapter,
    private val infraredAdapter: InfraredAdapter,
    private val homeAssistantAdapter: HomeAssistantAdapter,
    private val matterAdapter: MatterAdapter
) : ViewModel() {

    val devices: StateFlow<List<Device>> = deviceRepository.observeDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val irProfiles: StateFlow<List<IrProfile>> = profileRepository.observeIrProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<CommandHistoryEntry>> = historyRepository.observeRecentHistory(60)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val automations: StateFlow<List<AutomationSequence>> = automationRepository.observeSequences()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val connectionStates: StateFlow<Map<String, ConnectionState>> = connectionManager.states
    val smartHomeEntities: StateFlow<List<SmartHomeEntity>> = homeAssistantAdapter.entities

    private val _selectedDeviceId = MutableStateFlow<String?>(null)
    val selectedDeviceId: StateFlow<String?> = _selectedDeviceId.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredDevice>> = _discoveredDevices.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _irHardwareStatus = MutableStateFlow(infraredAdapter.checkHardware())
    val irHardwareStatus: StateFlow<IrHardwareStatus> = _irHardwareStatus.asStateFlow()

    private val _pairingResult = MutableStateFlow<PairingResult?>(null)
    val pairingResult: StateFlow<PairingResult?> = _pairingResult.asStateFlow()

    private val _acStates = MutableStateFlow<Map<String, AcState>>(emptyMap())
    val acStates: StateFlow<Map<String, AcState>> = _acStates.asStateFlow()

    private val _toasts = MutableSharedFlow<UiToast>(extraBufferCapacity = 16)
    val toasts = _toasts.asSharedFlow()

    val isMatterSdkAvailable: Boolean get() = matterAdapter.isMatterRuntimeAvailable()
    val isBtHidSupported: Boolean get() = btClassicAdapter.isHidDeviceProfileSupported
    val isBluetoothAvailable: Boolean get() = bleAdapter.isBluetoothAvailable()

    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            profileRepository.ensureDefaultProfilesSeeded()
            _irHardwareStatus.value = infraredAdapter.checkHardware()
        }
    }

    fun selectDevice(deviceId: String) {
        _selectedDeviceId.value = deviceId
    }

    fun getBleServices(deviceId: String): List<BleServiceSummary> = bleAdapter.getDiscoveredServices(deviceId)
    fun getBleBattery(deviceId: String): Int? = bleAdapter.getBatteryLevel(deviceId)
    fun refreshIrHardware() {
        _irHardwareStatus.value = infraredAdapter.checkHardware()
    }

    fun startDiscovery(includeWifi: Boolean = true, includeBluetooth: Boolean = true) {
        scanJob?.cancel()
        _discoveredDevices.value = emptyList()
        _isScanning.value = true
        scanJob = viewModelScope.launch {
            val flows = buildList {
                if (includeWifi) {
                    add(nsdProvider.discover())
                    add(ssdpProvider.discover())
                }
                if (includeBluetooth) {
                    add(bleAdapter.discover())
                    add(btClassicAdapter.discover())
                }
            }
            if (flows.isEmpty()) {
                _isScanning.value = false
                return@launch
            }
            try {
                merge(*flows.toTypedArray()).collect { found ->
                    _discoveredDevices.update { list ->
                        if (list.any { it.discoveryId == found.discoveryId }) list else list + found
                    }
                }
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun stopDiscovery() {
        scanJob?.cancel()
        _isScanning.value = false
    }

    fun addDiscoveredDevice(discovered: DiscoveredDevice, onAdded: (Device) -> Unit = {}) {
        viewModelScope.launch {
            val device = Device(
                id = UUID.randomUUID().toString(),
                name = discovered.name,
                manufacturer = discovered.manufacturer,
                model = discovered.model,
                category = discovered.category,
                protocol = discovered.protocol,
                host = discovered.host,
                port = discovered.port,
                macAddress = discovered.macAddress,
                isPaired = false
            )
            val caps = capabilityManager.getCapabilities(device)
            val saved = device.copy(capabilities = caps)
            deviceRepository.saveDevice(saved)
            _selectedDeviceId.value = saved.id
            _toasts.tryEmit(UiToast("Added ${saved.name} (${saved.protocol.displayName})"))
            onAdded(saved)
        }
    }

    fun addManualDevice(
        name: String,
        hostOrUrl: String,
        port: Int?,
        protocol: ProtocolType,
        category: DeviceCategory,
        room: String = "Living Room",
        macAddress: String? = null,
        onAdded: (Device) -> Unit = {}
    ) {
        val trimmedHost = hostOrUrl.trim()
        if (protocol.transport == com.remote360.app.domain.model.TransportType.WIFI && !NetworkSafetyGuard.isValidLocalHost(trimmedHost)) {
            _toasts.tryEmit(UiToast("Enter a valid local private IP (e.g. 192.168.1.45) or .local hostname.", isError = true))
            return
        }
        viewModelScope.launch {
            val device = Device(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "${protocol.displayName} Device" },
                manufacturer = protocol.displayName.substringBefore(" "),
                model = category.displayName,
                category = category,
                protocol = protocol,
                host = trimmedHost.ifBlank { null },
                port = port,
                macAddress = macAddress?.takeIf { it.isNotBlank() },
                room = room.ifBlank { "Living Room" }
            )
            val saved = device.copy(capabilities = capabilityManager.getCapabilities(device))
            deviceRepository.saveDevice(saved)
            _selectedDeviceId.value = saved.id
            _toasts.tryEmit(UiToast("Added ${saved.name}"))
            onAdded(saved)
        }
    }

    fun addIrDevice(
        name: String,
        profile: IrProfile,
        room: String,
        hubHost: String?,
        onAdded: (Device) -> Unit = {}
    ) {
        viewModelScope.launch {
            val device = Device(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "${profile.manufacturer} ${profile.category.displayName}" },
                manufacturer = profile.manufacturer,
                model = profile.modelSeries,
                category = profile.category,
                protocol = ProtocolType.INFRARED,
                irProfileId = profile.id,
                irHubHost = hubHost?.takeIf { it.isNotBlank() },
                room = room.ifBlank { "Living Room" },
                isPaired = true
            )
            val saved = device.copy(capabilities = capabilityManager.getCapabilities(device))
            deviceRepository.saveDevice(saved)
            _selectedDeviceId.value = saved.id
            _toasts.tryEmit(
                UiToast(
                    "Added ${saved.name} (${profile.protocol.label}). IR is one-way.",
                    isOneWayWarning = true
                )
            )
            onAdded(saved)
        }
    }

    fun clearPairingResult() {
        _pairingResult.value = null
    }

    fun pairDevice(
        device: Device,
        pinCode: String? = null,
        preSharedKey: String? = null,
        token: String? = null,
        useTls: Boolean = true
    ) {
        viewModelScope.launch {
            val req = PairingRequest(
                device = device,
                pinCode = pinCode,
                preSharedKey = preSharedKey,
                token = token,
                useTls = useTls,
                allowLocalHttpFallback = settings.value.allowLocalHttpFallback
            )
            val res = connectionManager.pair(req)
            _pairingResult.value = res
            when (res) {
                is PairingResult.Success -> _toasts.tryEmit(UiToast(res.summary))
                is PairingResult.Failed -> _toasts.tryEmit(UiToast(res.reason, isError = true))
                is PairingResult.Unsupported -> _toasts.tryEmit(UiToast(res.reason, isError = true))
                is PairingResult.AwaitingPin -> _toasts.tryEmit(UiToast(res.prompt))
                is PairingResult.AwaitingDeviceConfirmation -> _toasts.tryEmit(UiToast(res.prompt))
            }
        }
    }

    fun connectDevice(device: Device) {
        viewModelScope.launch {
            val res = connectionManager.connect(device)
            res.onSuccess {
                _toasts.tryEmit(UiToast("Connected to ${device.name}"))
            }.onFailure { err ->
                _toasts.tryEmit(UiToast(err.message ?: "Connection failed", isError = true))
            }
        }
    }

    fun disconnectDevice(device: Device) {
        viewModelScope.launch {
            connectionManager.disconnect(device)
            _toasts.tryEmit(UiToast("Disconnected from ${device.name}"))
        }
    }

    fun forgetDevice(device: Device) {
        viewModelScope.launch {
            connectionManager.forget(device)
            if (_selectedDeviceId.value == device.id) _selectedDeviceId.value = null
            _toasts.tryEmit(UiToast("Removed ${device.name} and deleted pairing credentials"))
        }
    }

    fun toggleFavorite(device: Device) {
        viewModelScope.launch {
            deviceRepository.updateFavorite(device.id, !device.isFavorite)
        }
    }

    fun sendCommand(device: Device, command: RemoteCommand) {
        viewModelScope.launch {
            when (val res = commandRouter.send(device, command)) {
                is CommandResult.Acknowledged -> Unit // subtle success, avoid noisy toasts per button press
                is CommandResult.TransmittedUnconfirmed -> _toasts.tryEmit(
                    UiToast("IR sent (one-way, state unconfirmed)", isOneWayWarning = true)
                )
                is CommandResult.Unsupported -> _toasts.tryEmit(UiToast(res.reason, isError = true))
                is CommandResult.NotConnected -> _toasts.tryEmit(UiToast(res.reason, isError = true))
                is CommandResult.PairingRequired -> _toasts.tryEmit(UiToast(res.reason, isError = true))
                is CommandResult.PermissionDenied -> _toasts.tryEmit(UiToast(res.reason, isError = true))
                is CommandResult.Failed -> _toasts.tryEmit(UiToast(res.reason, isError = true))
            }
        }
    }

    fun updateAcState(device: Device, transform: (AcState) -> AcState) {
        val current = _acStates.value[device.id] ?: AcState()
        val next = transform(current)
        _acStates.update { it + (device.id to next) }
        sendCommand(device, RemoteCommand.AcSetState(next))
    }

    fun saveAutomation(name: String, description: String, steps: List<AutomationStep>) {
        if (name.isBlank()) {
            _toasts.tryEmit(UiToast("Give your automation sequence a name.", isError = true))
            return
        }
        viewModelScope.launch {
            automationRepository.saveSequence(
                AutomationSequence(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    description = description.trim(),
                    steps = steps
                )
            )
            _toasts.tryEmit(UiToast("Saved automation '$name'"))
        }
    }

    fun runAutomation(sequence: AutomationSequence) {
        viewModelScope.launch {
            val report = automationEngine.execute(sequence.id)
            val summary = buildString {
                append("${report.sequenceName}: ${report.succeededSteps}/${report.totalSteps} step(s) executed")
                if (report.unconfirmedIrSteps > 0) append(" (${report.unconfirmedIrSteps} one-way IR)")
                if (report.failedMessages.isNotEmpty()) append(" • ${report.failedMessages.first()}")
            }
            _toasts.tryEmit(
                UiToast(
                    summary,
                    isError = report.failedMessages.isNotEmpty(),
                    isOneWayWarning = report.unconfirmedIrSteps > 0 && report.failedMessages.isEmpty()
                )
            )
        }
    }

    fun deleteAutomation(id: String) {
        viewModelScope.launch {
            automationRepository.deleteSequence(id)
        }
    }

    fun updateTheme(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.updateSettings { it.copy(themeMode = mode) } }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepository.updateSettings(transform) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
            _toasts.tryEmit(UiToast("Command history cleared"))
        }
    }

    fun capabilitiesFor(device: Device): Set<DeviceCapability> = capabilityManager.getCapabilities(device)
}
