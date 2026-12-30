package com.remote360.app.protocol.lg

import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LG webOS SSAP (Second Screen Access Protocol) adapter.
 * Uses WSS port 3001 (with per-device TOFU SHA-256 certificate pinning) and stores
 * the returned `client-key` encrypted in Android Keystore.
 * Legacy WS port 3000 is used only if explicitly allowed for older webOS firmware.
 */
@Singleton
class LgWebOsAdapter @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val credentialVault: CredentialVault
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.LG_WEBOS
    override val displayName: String = "LG webOS"

    private val json = Json { ignoreUnknownKeys = true }
    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val sockets = ConcurrentHashMap<String, WebSocket>()
    private val seqId = AtomicInteger(1)

    private val capabilities = setOf(
        DeviceCapability.POWER_ON_OFF_DISCRETE,
        DeviceCapability.POWER_TOGGLE,
        DeviceCapability.VOLUME_CONTROL,
        DeviceCapability.VOLUME_SET_EXACT,
        DeviceCapability.MUTE,
        DeviceCapability.CHANNEL_CONTROL,
        DeviceCapability.MEDIA_PLAYBACK,
        DeviceCapability.APP_LAUNCH,
        DeviceCapability.TEXT_INPUT,
        DeviceCapability.INPUT_SOURCE,
        DeviceCapability.POINTER_CONTROL,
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
            ?: return@withContext PairingResult.Failed("Valid local IP address required for LG webOS pairing.")

        val useTls = request.useTls || !request.allowLocalHttpFallback
        val port = if (useTls) WSS_PORT else WS_LEGACY_PORT
        var capturedFp: String? = null
        val client = buildClient(expectedSha256 = null, allowCapture = useTls) { fp -> capturedFp = fp }
        val scheme = if (useTls) "wss" else "ws"
        val deferred = CompletableDeferred<PairingResult>()

        setState(device.id, ConnectionState.PAIRING_IN_PROGRESS)
        val ws = client.newWebSocket(
            Request.Builder().url("$scheme://$host:$port").build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(buildRegisterPayload(clientKey = request.token))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                    when (parsed["type"]?.jsonPrimitive?.content) {
                        "registered" -> {
                            val clientKey = parsed["payload"]?.jsonObject?.get("client-key")?.jsonPrimitive?.content
                            val refId = "lg_key_${device.id}"
                            if (!clientKey.isNullOrBlank()) {
                                credentialVault.storeSecret(refId, clientKey)
                            }
                            runBlocking {
                                deviceRepository.saveCredentialRef(refId, device.id, protocol.name, refId, capturedFp)
                            }
                            sockets[device.id] = webSocket
                            setState(device.id, ConnectionState.CONNECTED)
                            deferred.complete(
                                PairingResult.Success(
                                    credentialRefId = refId,
                                    summary = "LG webOS client-key encrypted and stored in Keystore.",
                                    detectedCapabilities = capabilities
                                )
                            )
                        }
                        "error" -> {
                            val msg = parsed["error"]?.jsonPrimitive?.content ?: "Pairing rejected"
                            setState(device.id, ConnectionState.ERROR)
                            deferred.complete(PairingResult.Failed("LG webOS pairing error: $msg"))
                        }
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    setState(device.id, ConnectionState.ERROR)
                    if (!deferred.isCompleted) {
                        deferred.complete(
                            PairingResult.Failed("Unable to reach LG webOS at $scheme://$host:$port — ${t.message}")
                        )
                    }
                }
            }
        )

        val res = withTimeoutOrNull(30_000L) { deferred.await() }
        if (res == null) {
            ws.cancel()
            setState(device.id, ConnectionState.PAIRING_REQUIRED)
            PairingResult.AwaitingDeviceConfirmation(
                "Accept the pairing prompt on your LG TV screen, then tap Pair again."
            )
        } else res
    }

    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext Result.failure(IllegalArgumentException("Valid local IP required"))
        val clientKey = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
            ?: return@withContext Result.failure(IllegalStateException("Pair this LG webOS TV first."))

        disconnect(device.id)
        val pinnedFp = deviceRepository.getCertFingerprint(device.id)
        val port = device.port?.takeIf { NetworkSafetyGuard.isValidPort(it) } ?: WSS_PORT
        val useTls = port == WSS_PORT
        val client = buildClient(expectedSha256 = pinnedFp, allowCapture = false, onCaptured = null)
        val scheme = if (useTls) "wss" else "ws"
        val deferred = CompletableDeferred<Result<Unit>>()
        setState(device.id, ConnectionState.CONNECTING)

        client.newWebSocket(
            Request.Builder().url("$scheme://$host:$port").build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(buildRegisterPayload(clientKey = clientKey))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val type = runCatching {
                        json.parseToJsonElement(text).jsonObject["type"]?.jsonPrimitive?.content
                    }.getOrNull()
                    if (type == "registered") {
                        sockets[device.id] = webSocket
                        setState(device.id, ConnectionState.CONNECTED)
                        if (!deferred.isCompleted) deferred.complete(Result.success(Unit))
                    } else if (type == "error") {
                        setState(device.id, ConnectionState.PAIRING_REQUIRED)
                        if (!deferred.isCompleted) {
                            deferred.complete(Result.failure(IllegalStateException("LG webOS rejected client key — re-pair required.")))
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
            ?: Result.failure(IllegalStateException("Timed out connecting to LG webOS at $scheme://$host:$port"))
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
        val ws = sockets[device.id]
            ?: return@withContext CommandResult.NotConnected("Not connected to ${device.name}.")

        val payload = buildCommandPayload(seqId.getAndIncrement().toString(), command)
            ?: return@withContext CommandResult.Unsupported(
                "${command.displayName} requires LG's dedicated pointer input socket or is unsupported on this webOS firmware."
            )

        return@withContext if (ws.send(payload)) {
            CommandResult.Acknowledged("Sent ${command.displayName} via LG SSAP")
        } else {
            CommandResult.Failed("Failed to send SSAP command")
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

    companion object {
        const val WSS_PORT = 3001
        const val WS_LEGACY_PORT = 3000

        fun buildRegisterPayload(clientKey: String? = null): String {
            return buildJsonObject {
                put("type", "register")
                put("id", "register_1")
                put(
                    "payload",
                    buildJsonObject {
                        put("forcePairing", false)
                        put("pairingType", "PROMPT")
                        if (!clientKey.isNullOrBlank()) {
                            put("client-key", clientKey)
                        }
                        put(
                            "manifest",
                            buildJsonObject {
                                put("manifestVersion", 1)
                                put("appVersion", "1.0.0")
                                put(
                                    "permissions",
                                    buildJsonArray {
                                        listOf(
                                            "LAUNCH",
                                            "CONTROL_AUDIO",
                                            "CONTROL_DISPLAY",
                                            "CONTROL_INPUT_MEDIA_PLAYBACK",
                                            "CONTROL_INPUT_TV",
                                            "CONTROL_INPUT_TEXT",
                                            "CONTROL_POWER",
                                            "CONTROL_MOUSE_AND_KEYBOARD",
                                            "READ_POWER_STATE",
                                            "READ_INSTALLED_APPS"
                                        ).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                                    }
                                )
                            }
                        )
                    }
                )
            }.toString()
        }

        fun buildCommandPayload(id: String, command: RemoteCommand): String? {
            val (uri, extraPayload) = when (command) {
                RemoteCommand.PowerOff, RemoteCommand.PowerToggle -> "ssap://system/turnOff" to null
                RemoteCommand.VolumeUp -> "ssap://audio/volumeUp" to null
                RemoteCommand.VolumeDown -> "ssap://audio/volumeDown" to null
                is RemoteCommand.SetVolume -> "ssap://audio/setVolume" to buildJsonObject { put("volume", command.level.coerceIn(0, 100)) }
                RemoteCommand.Mute -> "ssap://audio/setMute" to buildJsonObject { put("mute", true) }
                RemoteCommand.ChannelUp -> "ssap://tv/channelUp" to null
                RemoteCommand.ChannelDown -> "ssap://tv/channelDown" to null
                RemoteCommand.Play, RemoteCommand.PlayPause -> "ssap://media.controls/play" to null
                RemoteCommand.Pause -> "ssap://media.controls/pause" to null
                RemoteCommand.Stop -> "ssap://media.controls/stop" to null
                RemoteCommand.Rewind -> "ssap://media.controls/rewind" to null
                RemoteCommand.FastForward -> "ssap://media.controls/fastForward" to null
                is RemoteCommand.LaunchApp -> "ssap://system.launcher/launch" to buildJsonObject { put("id", command.appId) }
                is RemoteCommand.SendText -> "ssap://com.webos.service.ime/insertText" to buildJsonObject {
                    put("text", command.text)
                    put("replace", 0)
                }
                else -> return null
            }
            return buildJsonObject {
                put("type", "request")
                put("id", id)
                put("uri", uri)
                if (extraPayload != null) put("payload", extraPayload)
            }.toString()
        }
    }
}
