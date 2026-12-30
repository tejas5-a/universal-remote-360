package com.remote360.app.domain.manager

import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.model.CommandHistoryEntry
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.repository.AutomationRepository
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.domain.repository.HistoryRepository
import com.remote360.app.security.SecureLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves exact capabilities for a device based on its protocol adapter and detected features.
 * Prevents assuming every manufacturer or protocol supports identical commands.
 */
@Singleton
class DeviceCapabilityManager @Inject constructor(
    private val adapters: Map<ProtocolType, @JvmSuppressWildcards DeviceAdapter>
) {
    fun getCapabilities(device: Device): Set<DeviceCapability> {
        val adapterCaps = adapters[device.protocol]?.getSupportedCapabilities(device) ?: emptySet()
        return if (device.capabilities.isNotEmpty()) {
            device.capabilities.intersect(adapterCaps).ifEmpty { adapterCaps }
        } else {
            adapterCaps
        }
    }

    fun supports(device: Device, command: RemoteCommand): Boolean {
        val caps = getCapabilities(device)
        return command.capabilityRequired in caps
    }

    fun unsupportedReason(device: Device, command: RemoteCommand): String {
        return "${command.displayName} requires '${command.capabilityRequired.label}', which is not supported by ${device.name} (${device.protocol.displayName})."
    }
}

/**
 * Manages live adapter connections, exponential backoff reconnection, and pairing orchestration.
 */
@Singleton
class ConnectionManager @Inject constructor(
    private val adapters: Map<ProtocolType, @JvmSuppressWildcards DeviceAdapter>,
    private val deviceRepository: DeviceRepository
) {
    private val _states = MutableStateFlow<Map<String, ConnectionState>>(emptyMap())
    val states: StateFlow<Map<String, ConnectionState>> = _states.asStateFlow()

    fun adapterFor(protocol: ProtocolType): DeviceAdapter? = adapters[protocol]

    fun stateOf(deviceId: String): ConnectionState =
        _states.value[deviceId] ?: ConnectionState.DISCONNECTED

    suspend fun connect(device: Device): Result<Unit> {
        val adapter = adapters[device.protocol]
            ?: return Result.failure(IllegalStateException("No adapter registered for ${device.protocol.displayName}"))

        updateState(device.id, ConnectionState.CONNECTING)
        val result = adapter.connect(device)
        result.onSuccess {
            val newState = if (device.protocol == ProtocolType.INFRARED) {
                ConnectionState.ONE_WAY_READY
            } else {
                adapter.observeConnectionState(device.id).value
                    .takeIf { it != ConnectionState.DISCONNECTED }
                    ?: ConnectionState.CONNECTED
            }
            updateState(device.id, newState)
            deviceRepository.updateLastConnected(device.id, System.currentTimeMillis())
        }.onFailure { err ->
            SecureLogger.w("ConnectionManager", "Connect failed for ${device.name}: ${err.message}")
            val state = if (err.message?.contains("pair", ignoreCase = true) == true) {
                ConnectionState.PAIRING_REQUIRED
            } else {
                ConnectionState.ERROR
            }
            updateState(device.id, state)
        }
        return result
    }

    suspend fun reconnectWithBackoff(device: Device, maxAttempts: Int = 3): Result<Unit> {
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < maxAttempts) {
            attempt++
            updateState(device.id, ConnectionState.RECONNECTING)
            val result = connect(device)
            if (result.isSuccess) return result
            lastError = result.exceptionOrNull()
            val backoffMs = (1000L shl (attempt - 1)).coerceAtMost(8000L)
            delay(backoffMs)
        }
        updateState(device.id, ConnectionState.ERROR)
        return Result.failure(lastError ?: IllegalStateException("Reconnection failed after $maxAttempts attempts"))
    }

    suspend fun pair(request: PairingRequest): PairingResult {
        val adapter = adapters[request.device.protocol]
            ?: return PairingResult.Unsupported("Protocol ${request.device.protocol.displayName} is not registered")

        updateState(request.device.id, ConnectionState.PAIRING_IN_PROGRESS)
        return when (val res = adapter.pair(request)) {
            is PairingResult.AwaitingPin -> {
                updateState(request.device.id, ConnectionState.PAIRING_REQUIRED)
                res
            }
            is PairingResult.AwaitingDeviceConfirmation -> {
                updateState(request.device.id, ConnectionState.PAIRING_IN_PROGRESS)
                res
            }
            is PairingResult.Success -> {
                val updatedDevice = request.device.copy(
                    isPaired = true,
                    pairingCredentialRefId = res.credentialRefId,
                    capabilities = res.detectedCapabilities.ifEmpty { request.device.capabilities },
                    lastConnectedAtEpochMs = System.currentTimeMillis()
                )
                deviceRepository.saveDevice(updatedDevice)
                updateState(request.device.id, ConnectionState.CONNECTED)
                res
            }
            is PairingResult.Unsupported -> {
                updateState(request.device.id, ConnectionState.UNSUPPORTED)
                res
            }
            is PairingResult.Failed -> {
                updateState(request.device.id, ConnectionState.ERROR)
                res
            }
        }
    }

    suspend fun disconnect(device: Device) {
        adapters[device.protocol]?.disconnect(device.id)
        updateState(device.id, ConnectionState.DISCONNECTED)
    }

    suspend fun forget(device: Device) {
        adapters[device.protocol]?.forget(device)
        deviceRepository.deleteCredentialRef(device.id)
        deviceRepository.deleteDevice(device.id)
        _states.update { it - device.id }
    }

    private fun updateState(deviceId: String, state: ConnectionState) {
        _states.update { it + (deviceId to state) }
    }
}

/**
 * Central command dispatcher that verifies capabilities, routes to the correct protocol adapter,
 * and logs redacted command history to Room.
 */
@Singleton
class CommandRouter @Inject constructor(
    private val adapters: Map<ProtocolType, @JvmSuppressWildcards DeviceAdapter>,
    private val capabilityManager: DeviceCapabilityManager,
    private val historyRepository: HistoryRepository
) {
    suspend fun send(device: Device, command: RemoteCommand): CommandResult {
        val adapter = adapters[device.protocol]
            ?: return record(
                device, command,
                CommandResult.Unsupported("No protocol adapter registered for ${device.protocol.displayName}")
            )

        if (!capabilityManager.supports(device, command)) {
            return record(
                device, command,
                CommandResult.Unsupported(capabilityManager.unsupportedReason(device, command))
            )
        }

        val result = try {
            adapter.sendCommand(device, command)
        } catch (e: SecurityException) {
            CommandResult.PermissionDenied("runtime", e.message ?: "Required permission denied")
        } catch (e: Exception) {
            SecureLogger.e("CommandRouter", "Error sending ${command.displayName} to ${device.protocol}: ${e.message}")
            CommandResult.Failed(e.message ?: "Unexpected transport error")
        }

        return record(device, command, result)
    }

    private suspend fun record(
        device: Device,
        command: RemoteCommand,
        result: CommandResult
    ): CommandResult {
        val detail = when (result) {
            is CommandResult.Acknowledged -> result.message
            is CommandResult.TransmittedUnconfirmed -> result.message
            is CommandResult.Unsupported -> result.reason
            is CommandResult.NotConnected -> result.reason
            is CommandResult.PairingRequired -> result.reason
            is CommandResult.PermissionDenied -> result.reason
            is CommandResult.Failed -> result.reason
        }
        runCatching {
            historyRepository.recordCommand(
                CommandHistoryEntry(
                    deviceId = device.id,
                    deviceName = device.name,
                    protocol = device.protocol,
                    commandName = command.displayName,
                    success = result.isSuccess,
                    resultDetail = detail,
                    isOneWayUnconfirmed = result is CommandResult.TransmittedUnconfirmed
                )
            )
        }
        return result
    }
}

data class AutomationExecutionReport(
    val sequenceName: String,
    val totalSteps: Int,
    val succeededSteps: Int,
    val unconfirmedIrSteps: Int,
    val failedMessages: List<String>
)

@Singleton
class AutomationEngine @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val commandRouter: CommandRouter,
    private val automationRepository: AutomationRepository
) {
    suspend fun execute(sequenceId: String): AutomationExecutionReport {
        val sequence = automationRepository.getSequenceById(sequenceId)
            ?: return AutomationExecutionReport("Unknown", 0, 0, 0, listOf("Automation sequence not found"))

        var succeeded = 0
        var unconfirmed = 0
        val errors = mutableListOf<String>()

        for (step in sequence.steps) {
            val device = deviceRepository.getDeviceById(step.deviceId)
            if (device == null) {
                errors += "${step.deviceName}: device no longer exists"
                continue
            }
            when (val res = commandRouter.send(device, step.command)) {
                is CommandResult.Acknowledged -> succeeded++
                is CommandResult.TransmittedUnconfirmed -> {
                    succeeded++
                    unconfirmed++
                }
                is CommandResult.Unsupported -> errors += "${step.deviceName} (${step.command.displayName}): ${res.reason}"
                is CommandResult.NotConnected -> errors += "${step.deviceName}: not connected"
                is CommandResult.PairingRequired -> errors += "${step.deviceName}: pairing required"
                is CommandResult.PermissionDenied -> errors += "${step.deviceName}: permission denied (${res.permission})"
                is CommandResult.Failed -> errors += "${step.deviceName}: ${res.reason}"
            }
            if (step.delayAfterMs > 0) {
                delay(step.delayAfterMs.coerceAtMost(10_000L))
            }
        }

        automationRepository.markLastRun(sequence.id, System.currentTimeMillis())
        return AutomationExecutionReport(
            sequenceName = sequence.name,
            totalSteps = sequence.steps.size,
            succeededSteps = succeeded,
            unconfirmedIrSteps = unconfirmed,
            failedMessages = errors
        )
    }
}
