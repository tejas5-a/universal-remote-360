package com.remote360.app.protocol.sony

import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteColor
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.security.CredentialVault
import com.remote360.app.security.NetworkSafetyGuard
import com.remote360.app.security.SecureLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sony Bravia Smart TV adapter.
 * Uses Sony REST JSON-RPC 2.0 (`/sony/system`, `/sony/audio`, `/sony/appControl`)
 * and SOAP IRCC-IP (`/sony/ircc`) authenticated with `X-Auth-PSK` stored in Android Keystore.
 */
@Singleton
class SonyBraviaAdapter @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val credentialVault: CredentialVault
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.SONY_BRAVIA
    override val displayName: String = "Sony Bravia"

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val xmlMediaType = "text/xml; charset=utf-8".toMediaType()
    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val capabilities = setOf(
        DeviceCapability.POWER_TOGGLE,
        DeviceCapability.POWER_ON_OFF_DISCRETE,
        DeviceCapability.DPAD_NAVIGATION,
        DeviceCapability.HOME,
        DeviceCapability.BACK,
        DeviceCapability.MENU,
        DeviceCapability.VOLUME_CONTROL,
        DeviceCapability.VOLUME_SET_EXACT,
        DeviceCapability.MUTE,
        DeviceCapability.CHANNEL_CONTROL,
        DeviceCapability.NUMBER_PAD,
        DeviceCapability.MEDIA_PLAYBACK,
        DeviceCapability.APP_LAUNCH,
        DeviceCapability.INPUT_SOURCE,
        DeviceCapability.COLOR_BUTTONS,
        DeviceCapability.TWO_WAY_STATE
    )

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> = capabilities

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.DISCONNECTED) }.asStateFlow()

    private fun setState(deviceId: String, state: ConnectionState) {
        stateFlows.getOrPut(deviceId) { MutableStateFlow(state) }.value = state
    }

    override suspend fun pair(request: PairingRequest): PairingResult = withContext(Dispatchers.IO) {
        val device = request.device
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext PairingResult.Failed("Valid local IP address is required.")
        val psk = request.preSharedKey?.trim()
        if (psk.isNullOrBlank()) {
            return@withContext PairingResult.AwaitingPin(
                "Enter the Pre-Shared Key (PSK) configured on your Sony Bravia TV (Settings > Network > IP Control > Authentication)."
            )
        }

        val scheme = if (request.allowLocalHttpFallback) "http" else "https"
        val port = device.port ?: if (scheme == "https") 443 else 80
        val baseUrl = "$scheme://$host:$port"

        val body = buildJsonObject {
            put("method", "getPowerStatus")
            put("id", 1)
            put("params", buildJsonArray {})
            put("version", "1.0")
        }.toString()

        val httpReq = Request.Builder()
            .url("$baseUrl/sony/system")
            .header("X-Auth-PSK", psk)
            .post(body.toRequestBody(jsonMediaType))
            .build()

        return@withContext try {
            client.newCall(httpReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext PairingResult.Failed(
                        "Sony Bravia returned HTTP ${resp.code}. Verify PSK and IP Control settings."
                    )
                }
                val respBody = resp.body?.string().orEmpty()
                if (respBody.contains("\"error\"")) {
                    return@withContext PairingResult.Failed("Sony Bravia rejected the PSK or command.")
                }
                val refId = "sony_psk_${device.id}"
                credentialVault.storeSecret(refId, psk)
                deviceRepository.saveCredentialRef(refId, device.id, protocol.name, refId, null)
                setState(device.id, ConnectionState.CONNECTED)
                PairingResult.Success(
                    credentialRefId = refId,
                    summary = "Sony Bravia PSK verified and encrypted in Keystore.",
                    detectedCapabilities = capabilities
                )
            }
        } catch (e: Exception) {
            SecureLogger.w("Sony", "PSK verification failed for $host: ${e.message}")
            PairingResult.Failed("Could not reach Sony Bravia at $baseUrl — ${e.message}")
        }
    }

    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext Result.failure(IllegalArgumentException("Valid local IP required"))
        val psk = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
            ?: return@withContext Result.failure(IllegalStateException("Pair this Sony Bravia TV with its PSK first."))

        val scheme = if (device.port == 443) "https" else "http"
        val port = device.port ?: 80
        val req = Request.Builder()
            .url("$scheme://$host:$port/sony/system")
            .header("X-Auth-PSK", psk)
            .post(buildJsonRpc("getPowerStatus", "1.0").toRequestBody(jsonMediaType))
            .build()

        return@withContext runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code} from Sony Bravia")
                setState(device.id, ConnectionState.CONNECTED)
            }
        }.onFailure {
            setState(device.id, ConnectionState.ERROR)
        }
    }

    override suspend fun disconnect(deviceId: String) {
        setState(deviceId, ConnectionState.DISCONNECTED)
    }

    override suspend fun forget(device: Device) {
        disconnect(device.id)
        device.pairingCredentialRefId?.let { credentialVault.deleteSecret(it) }
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext CommandResult.Failed("Device host missing or invalid.")
        val psk = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
            ?: return@withContext CommandResult.PairingRequired("Configure Sony Bravia Pre-Shared Key first.")

        val scheme = if (device.port == 443) "https" else "http"
        val port = device.port ?: 80
        val baseUrl = "$scheme://$host:$port"

        return@withContext when (command) {
            RemoteCommand.PowerOn -> sendJsonRpc(baseUrl, "/sony/system", psk, "setPowerStatus", "1.0", buildJsonObject { put("status", true) }, "Power On")
            RemoteCommand.PowerOff -> sendJsonRpc(baseUrl, "/sony/system", psk, "setPowerStatus", "1.0", buildJsonObject { put("status", false) }, "Power Off")
            is RemoteCommand.SetVolume -> sendJsonRpc(
                baseUrl, "/sony/audio", psk, "setAudioVolume", "1.0",
                buildJsonObject {
                    put("volume", command.level.coerceIn(0, 100).toString())
                    put("target", "speaker")
                },
                "Volume ${command.level}"
            )
            is RemoteCommand.LaunchApp -> sendJsonRpc(
                baseUrl, "/sony/appControl", psk, "setActiveApp", "1.0",
                buildJsonObject { put("uri", command.appId) },
                "Launch ${command.appLabel}"
            )
            else -> {
                val irccCode = mapToIrccCode(command)
                    ?: return@withContext CommandResult.Unsupported("${command.displayName} is not mapped for Sony Bravia.")
                sendIrcc(baseUrl, psk, irccCode, command.displayName)
            }
        }
    }

    private fun sendJsonRpc(
        baseUrl: String,
        path: String,
        psk: String,
        method: String,
        version: String,
        paramsObj: kotlinx.serialization.json.JsonObject,
        label: String
    ): CommandResult {
        val body = buildJsonRpc(method, version, paramsObj)
        val req = Request.Builder()
            .url("$baseUrl$path")
            .header("X-Auth-PSK", psk)
            .post(body.toRequestBody(jsonMediaType))
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    CommandResult.Acknowledged("Sony Bravia accepted $label")
                } else {
                    CommandResult.Failed("Sony Bravia returned HTTP ${resp.code} for $label")
                }
            }
        } catch (e: Exception) {
            CommandResult.Failed("Sony Bravia error: ${e.message}")
        }
    }

    private fun sendIrcc(baseUrl: String, psk: String, irccCode: String, label: String): CommandResult {
        val soap = buildIrccSoapEnvelope(irccCode)
        val req = Request.Builder()
            .url("$baseUrl/sony/ircc")
            .header("X-Auth-PSK", psk)
            .header("SOAPACTION", "\"urn:schemas-sony-com:service:IRCC:1#X_SendIRCC\"")
            .post(soap.toRequestBody(xmlMediaType))
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    CommandResult.Acknowledged("Sent IRCC $label to Sony Bravia")
                } else {
                    CommandResult.Failed("Sony IRCC HTTP ${resp.code} for $label")
                }
            }
        } catch (e: Exception) {
            CommandResult.Failed("Sony IRCC error: ${e.message}")
        }
    }

    companion object {
        fun buildJsonRpc(
            method: String,
            version: String = "1.0",
            params: kotlinx.serialization.json.JsonObject? = null
        ): String = buildJsonObject {
            put("method", method)
            put("id", 1)
            put("version", version)
            put(
                "params",
                buildJsonArray {
                    if (params != null) add(params)
                }
            )
        }.toString()

        fun buildIrccSoapEnvelope(irccCode: String): String = """
            <?xml version="1.0"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
                <s:Body>
                    <u:X_SendIRCC xmlns:u="urn:schemas-sony-com:service:IRCC:1">
                        <IRCCCode>$irccCode</IRCCCode>
                    </u:X_SendIRCC>
                </s:Body>
            </s:Envelope>
        """.trimIndent()

        fun mapToIrccCode(command: RemoteCommand): String? = when (command) {
            RemoteCommand.PowerToggle -> "AAAAAQAAAAEAAAAVAw=="
            RemoteCommand.DpadUp -> "AAAAAQAAAAEAAAB0Aw=="
            RemoteCommand.DpadDown -> "AAAAAQAAAAEAAAB1Aw=="
            RemoteCommand.DpadLeft -> "AAAAAQAAAAEAAAA0Aw=="
            RemoteCommand.DpadRight -> "AAAAAQAAAAEAAAAzAw=="
            RemoteCommand.DpadOk -> "AAAAAQAAAAEAAABlAw=="
            RemoteCommand.Home -> "AAAAAQAAAAEAAABgAw=="
            RemoteCommand.Back -> "AAAAAgAAAJcAAAAjAw=="
            RemoteCommand.Menu -> "AAAAAQAAAAEAAAAlAw=="
            RemoteCommand.Info -> "AAAAAQAAAAEAAAA6Aw=="
            RemoteCommand.Settings -> "AAAAAgAAAJcAAAA2Aw=="
            RemoteCommand.VolumeUp -> "AAAAAQAAAAEAAAASAw=="
            RemoteCommand.VolumeDown -> "AAAAAQAAAAEAAAATAw=="
            RemoteCommand.Mute -> "AAAAAQAAAAEAAAAUAw=="
            RemoteCommand.ChannelUp -> "AAAAAQAAAAEAAAAQAw=="
            RemoteCommand.ChannelDown -> "AAAAAQAAAAEAAAARAw=="
            RemoteCommand.Play -> "AAAAAgAAAJcAAAAaAw=="
            RemoteCommand.Pause -> "AAAAAgAAAJcAAAAZAw=="
            RemoteCommand.PlayPause -> "AAAAAgAAAJcAAAAaAw=="
            RemoteCommand.Stop -> "AAAAAgAAAJcAAAAYAw=="
            RemoteCommand.Rewind -> "AAAAAgAAAJcAAAAbAw=="
            RemoteCommand.FastForward -> "AAAAAgAAAJcAAAAcAw=="
            RemoteCommand.NextTrack -> "AAAAAgAAAJcAAAA9Aw=="
            RemoteCommand.PreviousTrack -> "AAAAAgAAAJcAAAA8Aw=="
            RemoteCommand.InputSource -> "AAAAAQAAAAEAAAAlAw=="
            is RemoteCommand.ColorKey -> when (command.color) {
                RemoteColor.RED -> "AAAAAgAAAJcAAAAlAw=="
                RemoteColor.GREEN -> "AAAAAgAAAJcAAAAmAw=="
                RemoteColor.YELLOW -> "AAAAAgAAAJcAAAAnAw=="
                RemoteColor.BLUE -> "AAAAAgAAAJcAAAAoAw=="
            }
            is RemoteCommand.Digit -> when (command.number) {
                1 -> "AAAAAQAAAAEAAAAAAw=="
                2 -> "AAAAAQAAAAEAAAABAw=="
                3 -> "AAAAAQAAAAEAAAACAw=="
                4 -> "AAAAAQAAAAEAAAADAw=="
                5 -> "AAAAAQAAAAEAAAAEAw=="
                6 -> "AAAAAQAAAAEAAAAFAw=="
                7 -> "AAAAAQAAAAEAAAAGAw=="
                8 -> "AAAAAQAAAAEAAAAHAw=="
                9 -> "AAAAAQAAAAEAAAAIAw=="
                0 -> "AAAAAQAAAAEAAAAJAw=="
                else -> null
            }
            else -> null
        }

        private val parserJson = Json { ignoreUnknownKeys = true }

        fun parsePowerStatus(rawJson: String): Boolean? = runCatching {
            val status = parserJson.parseToJsonElement(rawJson)
                .jsonObject["result"]?.jsonArray?.firstOrNull()?.jsonObject?.get("status")?.jsonPrimitive?.content
            when (status?.lowercase()) {
                "active" -> true
                "standby" -> false
                else -> null
            }
        }.getOrNull()

        fun parseVolumeLevel(rawJson: String): Int? = runCatching {
            val arr = parserJson.parseToJsonElement(rawJson)
                .jsonObject["result"]?.jsonArray?.firstOrNull()?.jsonArray ?: return null
            arr.firstOrNull {
                it.jsonObject["target"]?.jsonPrimitive?.content == "speaker"
            }?.jsonObject?.get("volume")?.jsonPrimitive?.int
        }.getOrNull()
    }
}
