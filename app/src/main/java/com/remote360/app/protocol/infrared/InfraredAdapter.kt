package com.remote360.app.protocol.infrared

import android.content.Context
import android.hardware.ConsumerIrManager
import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.IntRangeDto
import com.remote360.app.domain.model.IrHardwareStatus
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.repository.ProfileRepository
import com.remote360.app.security.NetworkSafetyGuard
import com.remote360.app.security.SecureLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Infrared adapter supporting:
 * 1. Built-in Android ConsumerIrManager emitter (checked at runtime).
 * 2. External local Wi-Fi IR hub REST bridge (documented JSON POST `/api/ir/transmit`).
 *
 * CRITICAL: Infrared is strictly one-way. This adapter ALWAYS returns
 * [CommandResult.TransmittedUnconfirmed] and never claims the appliance confirmed or changed state.
 */
@Singleton
class InfraredAdapter @Inject constructor(
    private val context: Context,
    private val profileRepository: ProfileRepository
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.INFRARED
    override val displayName: String = "Infrared (IR)"

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()

    private val irManager: ConsumerIrManager?
        get() = context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    fun checkHardware(): IrHardwareStatus {
        val mgr = irManager
        if (mgr == null || !mgr.hasIrEmitter()) {
            return IrHardwareStatus(
                hasBuiltInBlaster = false,
                statusMessage = "No built-in IR blaster detected on this phone. Configure an external Wi-Fi IR hub on your local network to send IR signals."
            )
        }
        val ranges = runCatching {
            mgr.carrierFrequencies?.map { IntRangeDto(it.minFrequency, it.maxFrequency) }.orEmpty()
        }.getOrDefault(emptyList())
        return IrHardwareStatus(
            hasBuiltInBlaster = true,
            carrierFrequenciesHz = ranges,
            statusMessage = "Built-in IR emitter ready (${ranges.joinToString { "${it.minHz / 1000}-${it.maxHz / 1000} kHz" }})."
        )
    }

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> = buildSet {
        add(DeviceCapability.IR_TRANSMIT)
        add(DeviceCapability.POWER_TOGGLE)
        when (device.category) {
            DeviceCategory.AC -> {
                add(DeviceCapability.AC_TEMPERATURE)
                add(DeviceCapability.AC_MODE)
                add(DeviceCapability.AC_FAN_SPEED)
                add(DeviceCapability.AC_SWING)
            }
            DeviceCategory.SOUNDBAR -> {
                add(DeviceCapability.VOLUME_CONTROL)
                add(DeviceCapability.MUTE)
                add(DeviceCapability.INPUT_SOURCE)
                add(DeviceCapability.MEDIA_PLAYBACK)
            }
            else -> {
                add(DeviceCapability.DPAD_NAVIGATION)
                add(DeviceCapability.HOME)
                add(DeviceCapability.BACK)
                add(DeviceCapability.MENU)
                add(DeviceCapability.VOLUME_CONTROL)
                add(DeviceCapability.MUTE)
                add(DeviceCapability.CHANNEL_CONTROL)
                add(DeviceCapability.MEDIA_PLAYBACK)
                add(DeviceCapability.INPUT_SOURCE)
            }
        }
    }

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> {
        val hw = checkHardware()
        val initial = if (hw.hasBuiltInBlaster) ConnectionState.ONE_WAY_READY else ConnectionState.DISCONNECTED
        return stateFlows.getOrPut(deviceId) { MutableStateFlow(initial) }.asStateFlow()
    }

    override suspend fun pair(request: PairingRequest): PairingResult {
        val hw = checkHardware()
        val hasHub = !request.device.irHubHost.isNullOrBlank()
        return if (hw.hasBuiltInBlaster || hasHub) {
            PairingResult.Success(
                credentialRefId = "ir_profile_${request.device.irProfileId ?: "custom"}",
                summary = if (hw.hasBuiltInBlaster) {
                    "IR profile linked to built-in emitter (one-way, no feedback)."
                } else {
                    "IR profile linked to Wi-Fi IR hub ${request.device.irHubHost}."
                },
                detectedCapabilities = getSupportedCapabilities(request.device)
            )
        } else {
            PairingResult.Unsupported(
                "No built-in IR blaster and no external Wi-Fi IR hub configured for this device."
            )
        }
    }

    override suspend fun connect(device: Device): Result<Unit> {
        val hw = checkHardware()
        return if (hw.hasBuiltInBlaster || !device.irHubHost.isNullOrBlank()) {
            stateFlows.getOrPut(device.id) { MutableStateFlow(ConnectionState.ONE_WAY_READY) }.value =
                ConnectionState.ONE_WAY_READY
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException("No built-in IR blaster or Wi-Fi IR hub configured."))
        }
    }

    override suspend fun disconnect(deviceId: String) {
        // One-way protocol has no persistent session
    }

    override suspend fun forget(device: Device) {
        stateFlows.remove(device.id)
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        val keyCode = mapCommandToSignalKey(command)
            ?: return@withContext CommandResult.Unsupported("${command.displayName} has no IR key mapping.")

        val profileId = device.irProfileId
            ?: return@withContext CommandResult.Failed("No IR profile assigned to ${device.name}.")
        val profile = profileRepository.getIrProfileById(profileId)
            ?: return@withContext CommandResult.Failed("Assigned IR profile '$profileId' was not found in database.")
        val signal = profile.signals.firstOrNull { it.keyCode.equals(keyCode, ignoreCase = true) }
            ?: return@withContext CommandResult.Unsupported("Key '$keyCode' is not present in profile ${profile.manufacturer} ${profile.modelSeries}.")

        val pattern = IrSignalEncoder.encode(signal)
        if (pattern.isEmpty()) {
            return@withContext CommandResult.Failed("Failed to encode IR signal for $keyCode.")
        }

        // Route via external local Wi-Fi IR hub if configured
        val hubUrl = device.irHubHost?.takeIf { it.isNotBlank() }
        if (hubUrl != null) {
            return@withContext transmitViaWifiHub(hubUrl, signal.frequencyHz, pattern, signal.label)
        }

        // Otherwise use built-in ConsumerIrManager
        val mgr = irManager
        if (mgr == null || !mgr.hasIrEmitter()) {
            return@withContext CommandResult.Unsupported(
                "No built-in IR hardware detected. Configure a local Wi-Fi IR hub URL in device or app settings."
            )
        }

        return@withContext try {
            mgr.transmit(signal.frequencyHz, pattern)
            CommandResult.TransmittedUnconfirmed(
                "Transmitted '${signal.label}' (${signal.frequencyHz / 1000} kHz ${signal.protocol.label}). IR is one-way and cannot confirm appliance state."
            )
        } catch (e: Exception) {
            SecureLogger.w("IR", "IR transmit failed: ${e.message}")
            CommandResult.Failed("IR transmit failed: ${e.message}")
        }
    }

    private fun transmitViaWifiHub(
        hubBaseUrl: String,
        frequencyHz: Int,
        pattern: IntArray,
        label: String
    ): CommandResult {
        val normalized = if (hubBaseUrl.startsWith("http://") || hubBaseUrl.startsWith("https://")) {
            hubBaseUrl.trimEnd('/')
        } else {
            "http://${hubBaseUrl.trimEnd('/')}"
        }
        val uri = runCatching { URI(normalized) }.getOrNull()
            ?: return CommandResult.Failed("Invalid Wi-Fi IR hub URL.")
        val host = uri.host ?: return CommandResult.Failed("Missing host in Wi-Fi IR hub URL.")
        if (!NetworkSafetyGuard.isValidLocalHost(host)) {
            return CommandResult.Failed("Wi-Fi IR hub must be on your local private network.")
        }

        val payload = buildJsonObject {
            put("frequency_hz", frequencyHz)
            put(
                "pattern_us",
                buildJsonArray {
                    pattern.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                }
            )
            put("label", label)
        }.toString()

        val req = Request.Builder()
            .url("$normalized/api/ir/transmit")
            .post(payload.toRequestBody(jsonMedia))
            .build()

        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    CommandResult.TransmittedUnconfirmed(
                        "Forwarded IR '$label' to Wi-Fi IR hub ($host). Hub cannot confirm appliance state."
                    )
                } else {
                    CommandResult.Failed("Wi-Fi IR hub returned HTTP ${resp.code}.")
                }
            }
        } catch (e: Exception) {
            CommandResult.Failed("Could not reach Wi-Fi IR hub at $host: ${e.message}")
        }
    }

    companion object {
        fun mapCommandToSignalKey(command: RemoteCommand): String? = when (command) {
            RemoteCommand.PowerToggle, RemoteCommand.AcPowerToggle -> "POWER"
            RemoteCommand.VolumeUp -> "VOL_UP"
            RemoteCommand.VolumeDown -> "VOL_DOWN"
            RemoteCommand.Mute -> "MUTE"
            RemoteCommand.ChannelUp -> "CH_UP"
            RemoteCommand.ChannelDown -> "CH_DOWN"
            RemoteCommand.DpadUp -> "UP"
            RemoteCommand.DpadDown -> "DOWN"
            RemoteCommand.DpadLeft -> "LEFT"
            RemoteCommand.DpadRight -> "RIGHT"
            RemoteCommand.DpadOk -> "OK"
            RemoteCommand.Home -> "HOME"
            RemoteCommand.Back -> "BACK"
            RemoteCommand.Menu, RemoteCommand.Settings -> "MENU"
            RemoteCommand.InputSource -> "SOURCE"
            RemoteCommand.Play, RemoteCommand.PlayPause -> "PLAY"
            RemoteCommand.Pause -> "PAUSE"
            RemoteCommand.Stop -> "STOP"
            is RemoteCommand.AcSetState -> "MODE"
            is RemoteCommand.RawIrKey -> command.keyCode
            else -> null
        }
    }
}
