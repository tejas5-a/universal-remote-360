package com.remote360.app.protocol.samsung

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
import com.remote360.app.security.TlsPinningManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Samsung Tizen Smart TV adapter (2016+ K/M/N/Q/R/T/A/B/C/D series).
 * Uses WSS on port 8002 with per-device TOFU SHA-256 certificate pinning and
 * Keystore-encrypted pairing token. Handles firmware differences cleanly.
 */
@Singleton
class SamsungTizenAdapter @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val credentialVault: CredentialVault
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.SAMSUNG_TIZEN
    override val displayName: String = "Samsung Tizen"

    private val json = Json { ignoreUnknownKeys = true }
    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val sockets = ConcurrentHashMap<String, WebSocket>()

    private val capabilities = setOf(
        DeviceCapability.POWER_TOGGLE,
        DeviceCapability.WAKE_ON_LAN,
        DeviceCapability.DPAD_NAVIGATION,
        DeviceCapability.HOME,
        DeviceCapability.BACK,
        DeviceCapability.MENU,
        DeviceCapability.VOLUME_CONTROL,
        DeviceCapability.MUTE,
        DeviceCapability.CHANNEL_CONTROL,
        DeviceCapability.NUMBER_PAD,
        DeviceCapability.MEDIA_PLAYBACK,
        DeviceCapability.APP_LAUNCH,
        DeviceCapability.INPUT_SOURCE,
        DeviceCapability.COLOR_BUTTONS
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
            ?: return@withContext PairingResult.Failed("Valid local IP address required for Samsung TV pairing.")

        // Optional manual token entry
        if (!request.token.isNullOrBlank()) {
            val refId = "samsung_token_${device.id}"
            credentialVault.storeSecret(refId, request.token.trim())
            deviceRepository.saveCredentialRef(refId, device.id, protocol.name, refId, null)
            return@withContext PairingResult.Success(
                credentialRefId = refId,
                summary = "Samsung pairing token saved securely in Keystore.",
                detectedCapabilities = capabilities
            )
        }

        val port = device.port?.takeIf { NetworkSafetyGuard.isValidPort(it) } ?: WSS_PORT
        var capturedFp: String? = null
        val client = buildClient(expectedSha256 = null, allowCapture = true) { fp -> capturedFp = fp }
        val wsUrl = buildRemoteControlUrl(host, port, token = null, useTls = request.useTls || port == WSS_PORT)
        val deferred = CompletableDeferred<PairingResult>()

        setState(device.id, ConnectionState.PAIRING_IN_PROGRESS)
        val ws = client.newWebSocket(
            Request.Builder().url(wsUrl).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val event = parseEventName(text)
                    when (event) {
                        "ms.channel.connect" -> {
                            val token = extractToken(text)
                            val refId = "samsung_token_${device.id}"
                            if (!token.isNullOrBlank()) {
                                credentialVault.storeSecret(refId, token)
                            }
                            runBlocking {
                                deviceRepository.saveCredentialRef(refId, device.id, protocol.name, refId, capturedFp)
                            }
                            sockets[device.id] = webSocket
                            setState(device.id, ConnectionState.CONNECTED)
                            deferred.complete(
                                PairingResult.Success(
                                    credentialRefId = refId,
                                    summary = if (token != null) {
                                        "Paired with Samsung TV; token encrypted in Keystore."
                                    } else {
                                        "Connected to Samsung TV (this firmware did not return a reusable token)."
                                    },
                                    detectedCapabilities = capabilities
                                )
                            )
                        }
                        "ms.channel.unauthorized" -> {
                            setState(device.id, ConnectionState.PAIRING_REQUIRED)
                            deferred.complete(
                                PairingResult.Failed(
                                    "Samsung TV denied access. Accept the on-screen permission prompt or re-enable External Device Manager."
                                )
                            )
                            webSocket.close(1000, "unauthorized")
                        }
                        "ms.channel.timeOut" -> {
                            deferred.complete(PairingResult.Failed("Samsung TV pairing prompt timed out."))
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    setState(device.id, ConnectionState.ERROR)
                    if (!deferred.isCompleted) {
                        deferred.complete(
                            PairingResult.Failed(
                                "Could not connect to Samsung TV at $host:$port (${t.message}). Older H/J-series TVs use legacy port 55000 and may be unsupported."
                            )
                        )
                    }
                }
            }
        )

        val result = withTimeoutOrNull(30_000L) { deferred.await() }
        if (result == null) {
            ws.cancel()
            setState(device.id, ConnectionState.PAIRING_REQUIRED)
            PairingResult.AwaitingDeviceConfirmation(
                "Check your Samsung TV screen and press 'Allow' to finish pairing, then retry."
            )
        } else {
            result
        }
    }

    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext Result.failure(IllegalArgumentException("Valid local IP required"))

        disconnect(device.id)
        val token = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
        val pinnedFp = deviceRepository.getCertFingerprint(device.id)
        val port = device.port?.takeIf { NetworkSafetyGuard.isValidPort(it) } ?: WSS_PORT

        if (port == WSS_PORT && pinnedFp == null) {
            return@withContext Result.failure(IllegalStateException("Pair this Samsung TV first to pin its certificate."))
        }

        val client = buildClient(expectedSha256 = pinnedFp, allowCapture = false, onCaptured = null)
        val deferred = CompletableDeferred<Result<Unit>>()
        setState(device.id, ConnectionState.CONNECTING)

        val wsUrl = buildRemoteControlUrl(host, port, token, useTls = port == WSS_PORT)
        client.newWebSocket(
            Request.Builder().url(wsUrl).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val event = parseEventName(text)
                    if (event == "ms.channel.connect") {
                        sockets[device.id] = webSocket
                        setState(device.id, ConnectionState.CONNECTED)
                        if (!deferred.isCompleted) deferred.complete(Result.success(Unit))
                    } else if (event == "ms.channel.unauthorized") {
                        setState(device.id, ConnectionState.PAIRING_REQUIRED)
                        if (!deferred.isCompleted) {
                            deferred.complete(Result.failure(IllegalStateException("Pairing required — TV rejected token.")))
                        }
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    sockets.remove(device.id)
                    setState(device.id, ConnectionState.DISCONNECTED)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    sockets.remove(device.id)
                    setState(device.id, ConnectionState.ERROR)
                    if (!deferred.isCompleted) deferred.complete(Result.failure(t))
                }
            }
        )

        withTimeoutOrNull(10_000L) { deferred.await() }
            ?: Result.failure(IllegalStateException("Timed out connecting to Samsung TV at $host:$port"))
    }

    override suspend fun disconnect(deviceId: String) {
        sockets.remove(deviceId)?.close(1000, "disconnect")
        setState(deviceId, ConnectionState.DISCONNECTED)
    }

    override suspend fun forget(device: Device) {
        disconnect(device.id)
        device.pairingCredentialRefId?.let { credentialVault.deleteSecret(it) }
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        if (command is RemoteCommand.WakeOnLan) {
            val mac = device.macAddress
                ?: return@withContext CommandResult.Failed("MAC address is required for Wake-on-LAN.")
            return@withContext if (sendWakeOnLanPacket(mac)) {
                CommandResult.TransmittedUnconfirmed("Wake-on-LAN magic packet broadcast to $mac.")
            } else {
                CommandResult.Failed("Invalid MAC address or network error sending Wake-on-LAN.")
            }
        }

        val ws = sockets[device.id]
            ?: return@withContext CommandResult.NotConnected("Not connected to ${device.name}.")

        val payload = when (command) {
            is RemoteCommand.LaunchApp -> buildAppLaunchPayload(command.appId)
            else -> {
                val key = mapKey(command)
                    ?: return@withContext CommandResult.Unsupported("${command.displayName} is not supported on Samsung Tizen.")
                buildKeyCommandPayload(key)
            }
        }

        return@withContext if (ws.send(payload)) {
            CommandResult.Acknowledged("Sent ${command.displayName} to Samsung TV")
        } else {
            CommandResult.Failed("WebSocket send failed for ${command.displayName}")
        }
    }

    private fun buildClient(
        expectedSha256: String?,
        allowCapture: Boolean,
        onCaptured: ((String) -> Unit)?
    ): OkHttpClient {
        val (factory, tm) = TlsPinningManager.createPinnedSslSocketFactory(
            expectedSha256 = expectedSha256,
            allowFirstUseCapture = allowCapture,
            onFingerprintCaptured = onCaptured
        )
        return OkHttpClient.Builder()
            .sslSocketFactory(factory, tm)
            .hostnameVerifier { hostname, _ -> NetworkSafetyGuard.isValidLocalHost(hostname) }
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    private fun parseEventName(rawJson: String): String? = runCatching {
        json.parseToJsonElement(rawJson).jsonObject["event"]?.jsonPrimitive?.content
    }.getOrNull()

    private fun extractToken(rawJson: String): String? = runCatching {
        json.parseToJsonElement(rawJson).jsonObject["data"]?.jsonObject?.get("token")?.jsonPrimitive?.content
    }.getOrNull()

    companion object {
        const val WSS_PORT = 8002
        const val WS_LEGACY_PORT = 8001

        fun buildRemoteControlUrl(
            host: String,
            port: Int = WSS_PORT,
            token: String? = null,
            appName: String = "360 Remote",
            useTls: Boolean = true
        ): String {
            val scheme = if (useTls) "wss" else "ws"
            val encodedName = Base64.getEncoder().encodeToString(appName.toByteArray(Charsets.UTF_8))
            val tokenParam = if (!token.isNullOrBlank()) "&token=$token" else ""
            return "$scheme://$host:$port/api/v2/channels/samsung.remote.control?name=$encodedName$tokenParam"
        }

        fun buildKeyCommandPayload(keyCode: String): String {
            return buildJsonObject {
                put("method", "ms.remote.control")
                put(
                    "params",
                    buildJsonObject {
                        put("Cmd", "Click")
                        put("DataOfCmd", keyCode)
                        put("Option", "false")
                        put("TypeOfRemote", "SendRemoteKey")
                    }
                )
            }.toString()
        }

        fun buildAppLaunchPayload(appId: String): String {
            return buildJsonObject {
                put("method", "ms.channel.emit")
                put(
                    "params",
                    buildJsonObject {
                        put("event", "ed.apps.launch")
                        put("to", "host")
                        put(
                            "data",
                            buildJsonObject {
                                put("appId", appId)
                                put("action_type", "DEEP_LINK")
                            }
                        )
                    }
                )
            }.toString()
        }

        fun mapKey(command: RemoteCommand): String? = when (command) {
            RemoteCommand.PowerToggle -> "KEY_POWER"
            RemoteCommand.PowerOff -> "KEY_POWEROFF"
            RemoteCommand.DpadUp -> "KEY_UP"
            RemoteCommand.DpadDown -> "KEY_DOWN"
            RemoteCommand.DpadLeft -> "KEY_LEFT"
            RemoteCommand.DpadRight -> "KEY_RIGHT"
            RemoteCommand.DpadOk -> "KEY_ENTER"
            RemoteCommand.Home -> "KEY_HOME"
            RemoteCommand.Back -> "KEY_RETURN"
            RemoteCommand.Menu -> "KEY_MENU"
            RemoteCommand.Info -> "KEY_INFO"
            RemoteCommand.Settings -> "KEY_MENU"
            RemoteCommand.VolumeUp -> "KEY_VOLUP"
            RemoteCommand.VolumeDown -> "KEY_VOLDOWN"
            RemoteCommand.Mute -> "KEY_MUTE"
            RemoteCommand.ChannelUp -> "KEY_CHUP"
            RemoteCommand.ChannelDown -> "KEY_CHDOWN"
            RemoteCommand.Play -> "KEY_PLAY"
            RemoteCommand.Pause -> "KEY_PAUSE"
            RemoteCommand.PlayPause -> "KEY_PLAY"
            RemoteCommand.Stop -> "KEY_STOP"
            RemoteCommand.Rewind -> "KEY_REWIND"
            RemoteCommand.FastForward -> "KEY_FF"
            RemoteCommand.InputSource -> "KEY_SOURCE"
            is RemoteCommand.Digit -> if (command.number in 0..9) "KEY_${command.number}" else null
            is RemoteCommand.ColorKey -> when (command.color) {
                RemoteColor.RED -> "KEY_RED"
                RemoteColor.GREEN -> "KEY_GREEN"
                RemoteColor.YELLOW -> "KEY_YELLOW"
                RemoteColor.BLUE -> "KEY_BLUE"
            }
            else -> null
        }

        fun buildMagicPacket(macAddress: String): ByteArray? {
            val cleaned = macAddress.replace(":", "").replace("-", "").trim()
            if (cleaned.length != 12 || !cleaned.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
            val macBytes = ByteArray(6) { i -> cleaned.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            val packet = ByteArray(102)
            for (i in 0 until 6) packet[i] = 0xFF.toByte()
            for (i in 1..16) System.arraycopy(macBytes, 0, packet, i * 6, 6)
            return packet
        }

        private fun sendWakeOnLanPacket(macAddress: String): Boolean {
            val bytes = buildMagicPacket(macAddress) ?: return false
            return runCatching {
                DatagramSocket().use { socket ->
                    socket.broadcast = true
                    socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName("255.255.255.255"), 9))
                }
                true
            }.onFailure {
                SecureLogger.w("Samsung", "WoL send failed: ${it.message}")
            }.getOrDefault(false)
        }
    }
}
