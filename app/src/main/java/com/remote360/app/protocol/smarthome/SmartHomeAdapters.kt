package com.remote360.app.protocol.smarthome

import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.model.SmartHomeEntity
import com.remote360.app.domain.repository.DeviceRepository
import com.remote360.app.security.CredentialVault
import com.remote360.app.security.NetworkSafetyGuard
import com.remote360.app.security.SecureLogger
import com.remote360.app.security.TlsPinningManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLSocket

/**
 * Home Assistant REST adapter using Long-Lived Access Token stored encrypted in Android Keystore.
 * Strictly validates TLS certificates via system trust anchors.
 */
@Singleton
class HomeAssistantAdapter @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val credentialVault: CredentialVault
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.HOME_ASSISTANT
    override val displayName: String = "Home Assistant"

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val _entities = MutableStateFlow<List<SmartHomeEntity>>(emptyList())
    val entities: StateFlow<List<SmartHomeEntity>> = _entities.asStateFlow()

    private val client: OkHttpClient by lazy {
        val (factory, tm) = TlsPinningManager.createStrictSslContext()
        OkHttpClient.Builder()
            .sslSocketFactory(factory, tm)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val caps = setOf(
        DeviceCapability.SMART_HOME_TOGGLE,
        DeviceCapability.SMART_HOME_BRIGHTNESS,
        DeviceCapability.POWER_TOGGLE,
        DeviceCapability.TWO_WAY_STATE
    )

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> = caps

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.DISCONNECTED) }.asStateFlow()

    private fun setState(deviceId: String, state: ConnectionState) {
        stateFlows.getOrPut(deviceId) { MutableStateFlow(state) }.value = state
    }

    suspend fun fetchStates(baseUrl: String, token: String): Result<List<SmartHomeEntity>> = withContext(Dispatchers.IO) {
        val cleanUrl = normalizeUrl(baseUrl) ?: return@withContext Result.failure(IllegalArgumentException("Invalid Home Assistant URL"))
        val req = Request.Builder()
            .url("$cleanUrl/api/states")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Home Assistant returned HTTP ${resp.code}")
                val raw = resp.body?.string().orEmpty()
                val parsed = parseStatesJson(raw)
                _entities.value = parsed
                parsed
            }
        }
    }

    override suspend fun pair(request: PairingRequest): PairingResult = withContext(Dispatchers.IO) {
        val baseUrl = request.device.host ?: return@withContext PairingResult.Failed("Home Assistant URL is required.")
        val token = request.token?.trim()
            ?: return@withContext PairingResult.AwaitingPin("Enter your Home Assistant Long-Lived Access Token.")

        val cleanUrl = normalizeUrl(baseUrl)
            ?: return@withContext PairingResult.Failed("Invalid Home Assistant URL (must use https:// or local http://).")

        val req = Request.Builder()
            .url("$cleanUrl/api/")
            .header("Authorization", "Bearer $token")
            .get()
            .build()

        return@withContext try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext PairingResult.Failed("Home Assistant authentication failed (HTTP ${resp.code}).")
                }
                val refId = "ha_token_${request.device.id}"
                credentialVault.storeSecret(refId, token)
                deviceRepository.saveCredentialRef(refId, request.device.id, protocol.name, refId, null)
                setState(request.device.id, ConnectionState.CONNECTED)
                fetchStates(cleanUrl, token)
                PairingResult.Success(
                    credentialRefId = refId,
                    summary = "Verified Home Assistant API; access token encrypted in Keystore.",
                    detectedCapabilities = caps
                )
            }
        } catch (e: Exception) {
            SecureLogger.w("HomeAssistant", "Connection check failed: ${e.message}")
            PairingResult.Failed("Unable to reach Home Assistant: ${e.message}")
        }
    }

    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        val baseUrl = device.host ?: return@withContext Result.failure(IllegalArgumentException("Missing Home Assistant URL"))
        val token = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
            ?: return@withContext Result.failure(IllegalStateException("Home Assistant token missing"))
        val res = fetchStates(baseUrl, token)
        if (res.isSuccess) {
            setState(device.id, ConnectionState.CONNECTED)
            Result.success(Unit)
        } else {
            setState(device.id, ConnectionState.ERROR)
            Result.failure(res.exceptionOrNull() ?: IllegalStateException("Home Assistant fetch failed"))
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
        val baseUrl = device.host?.let { normalizeUrl(it) }
            ?: return@withContext CommandResult.Failed("Invalid Home Assistant URL.")
        val token = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
            ?: return@withContext CommandResult.PairingRequired("Add a Home Assistant Long-Lived Access Token.")

        val call = when (command) {
            is RemoteCommand.SmartServiceCall -> command
            RemoteCommand.PowerToggle -> return@withContext CommandResult.Unsupported("Select an entity service call for Home Assistant.")
            else -> return@withContext CommandResult.Unsupported("${command.displayName} is not applicable to Home Assistant.")
        }

        val bodyObj = runCatching {
            val existing = json.parseToJsonElement(call.payloadJson).jsonObject
            buildJsonObject {
                put("entity_id", call.entityId)
                existing.forEach { (k, v) -> put(k, v) }
            }
        }.getOrElse {
            buildJsonObject { put("entity_id", call.entityId) }
        }

        val req = Request.Builder()
            .url("$baseUrl/api/services/${call.domain}/${call.service}")
            .header("Authorization", "Bearer $token")
            .post(bodyObj.toString().toRequestBody(jsonMedia))
            .build()

        return@withContext try {
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    CommandResult.Acknowledged("Called ${call.domain}.${call.service} on ${call.entityId}")
                } else {
                    CommandResult.Failed("Home Assistant returned HTTP ${resp.code}")
                }
            }
        } catch (e: Exception) {
            CommandResult.Failed("Home Assistant error: ${e.message}")
        }
    }

    private fun parseStatesJson(raw: String): List<SmartHomeEntity> = runCatching {
        json.parseToJsonElement(raw).jsonArray.mapNotNull { elem ->
            val obj = elem.jsonObject
            val entityId = obj["entity_id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val domain = entityId.substringBefore(".")
            val attrs = (obj["attributes"] as? JsonObject)?.mapValues { (_, v) ->
                v.jsonPrimitive.content
            }.orEmpty()
            SmartHomeEntity(
                entityId = entityId,
                friendlyName = attrs["friendly_name"] ?: entityId,
                domain = domain,
                state = obj["state"]?.jsonPrimitive?.content ?: "unknown",
                attributes = attrs,
                sourceProtocol = ProtocolType.HOME_ASSISTANT
            )
        }
    }.getOrDefault(emptyList())

    companion object {
        fun normalizeUrl(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
            val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            if (uri.scheme == "http" && !NetworkSafetyGuard.isValidLocalHost(host)) {
                return null // Never send Bearer tokens over plaintext HTTP outside local LAN
            }
            return withScheme
        }
    }
}

/**
 * Real MQTT 3.1.1 client adapter using strict TLS (port 8883) by default.
 * Credentials are stored encrypted in Android Keystore and never logged.
 */
@Singleton
class MqttAdapter @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val credentialVault: CredentialVault
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.MQTT
    override val displayName: String = "MQTT"

    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val sockets = ConcurrentHashMap<String, Socket>()

    private val caps = setOf(DeviceCapability.SMART_HOME_MQTT_PUB, DeviceCapability.SMART_HOME_TOGGLE)

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> = caps

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.DISCONNECTED) }.asStateFlow()

    private fun setState(deviceId: String, state: ConnectionState) {
        stateFlows.getOrPut(deviceId) { MutableStateFlow(state) }.value = state
    }

    override suspend fun pair(request: PairingRequest): PairingResult = withContext(Dispatchers.IO) {
        val host = request.device.host?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@withContext PairingResult.Failed("MQTT broker hostname/IP is required.")
        val port = request.device.port?.takeIf { NetworkSafetyGuard.isValidPort(it) } ?: if (request.useTls) 8883 else 1883
        val creds = request.token?.trim() // optional "username:password"
        val (user, pass) = if (!creds.isNullOrEmpty() && creds.contains(':')) {
            creds.substringBefore(':') to creds.substringAfter(':')
        } else null to null

        return@withContext try {
            val socket = openMqttSocket(host, port, request.useTls, user, pass)
            val refId = "mqtt_cred_${request.device.id}"
            if (!creds.isNullOrEmpty()) {
                credentialVault.storeSecret(refId, creds)
            }
            deviceRepository.saveCredentialRef(refId, request.device.id, protocol.name, refId, null)
            sockets[request.device.id] = socket
            setState(request.device.id, ConnectionState.CONNECTED)
            PairingResult.Success(
                credentialRefId = refId,
                summary = "Connected to MQTT broker $host:$port (${if (request.useTls) "TLS" else "TCP"}).",
                detectedCapabilities = caps
            )
        } catch (e: Exception) {
            setState(request.device.id, ConnectionState.ERROR)
            PairingResult.Failed("MQTT connection failed: ${e.message}")
        }
    }

    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        val host = device.host?.trim()?.takeIf { it.isNotEmpty() }
            ?: return@withContext Result.failure(IllegalArgumentException("MQTT host required"))
        val port = device.port ?: 8883
        val useTls = port == 8883
        val creds = device.pairingCredentialRefId?.let { credentialVault.retrieveSecret(it) }
        val (user, pass) = if (!creds.isNullOrEmpty() && creds.contains(':')) {
            creds.substringBefore(':') to creds.substringAfter(':')
        } else null to null

        disconnect(device.id)
        return@withContext runCatching {
            val socket = openMqttSocket(host, port, useTls, user, pass)
            sockets[device.id] = socket
            setState(device.id, ConnectionState.CONNECTED)
        }.onFailure {
            setState(device.id, ConnectionState.ERROR)
        }
    }

    override suspend fun disconnect(deviceId: String) {
        sockets.remove(deviceId)?.let { sock ->
            runCatching {
                sock.getOutputStream().write(MqttPacketCodec.buildDisconnect())
                sock.getOutputStream().flush()
                sock.close()
            }
        }
        setState(deviceId, ConnectionState.DISCONNECTED)
    }

    override suspend fun forget(device: Device) {
        disconnect(device.id)
        device.pairingCredentialRefId?.let { credentialVault.deleteSecret(it) }
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        val socket = sockets[device.id]
            ?: return@withContext CommandResult.NotConnected("Connect to MQTT broker ${device.host} first.")
        val pub = command as? RemoteCommand.MqttPublish
            ?: return@withContext CommandResult.Unsupported("Use an MQTT Publish command for MQTT devices.")

        return@withContext try {
            val packet = MqttPacketCodec.buildPublish(pub.topic, pub.payload, pub.qos, pub.retained)
            synchronized(socket) {
                socket.getOutputStream().write(packet)
                socket.getOutputStream().flush()
            }
            CommandResult.Acknowledged("Published to MQTT topic '${pub.topic}'")
        } catch (e: Exception) {
            disconnect(device.id)
            CommandResult.Failed("MQTT publish failed: ${e.message}")
        }
    }

    private fun openMqttSocket(
        host: String,
        port: Int,
        useTls: Boolean,
        username: String?,
        password: String?
    ): Socket {
        val socket = if (useTls) {
            val (factory, _) = TlsPinningManager.createStrictSslContext()
            (factory.createSocket() as SSLSocket).apply {
                connect(InetSocketAddress(host, port), 5_000)
                startHandshake()
            }
        } else {
            if (!NetworkSafetyGuard.isValidLocalHost(host)) {
                error("Unencrypted MQTT is only allowed on local private networks. Enable TLS (port 8883).")
            }
            Socket().apply { connect(InetSocketAddress(host, port), 5_000) }
        }
        socket.soTimeout = 6_000
        val clientId = "remote360-${UUID.randomUUID().toString().take(8)}"
        socket.getOutputStream().write(MqttPacketCodec.buildConnect(clientId, username, password))
        socket.getOutputStream().flush()
        val returnCode = MqttPacketCodec.readConnAckReturnCode(socket.getInputStream())
            ?: run {
                socket.close()
                error("Invalid CONNACK response from MQTT broker")
            }
        if (returnCode != 0) {
            socket.close()
            error(MqttPacketCodec.connAckErrorMessage(returnCode))
        }
        return socket
    }
}

/**
 * Matter protocol integration bridge.
 * Honestly checks whether Google Play Services Home/Matter SDK is bundled/available.
 * Never simulates fake Matter commissioning or device control.
 */
@Singleton
class MatterAdapter @Inject constructor() : DeviceAdapter {
    override val protocol: ProtocolType = ProtocolType.MATTER
    override val displayName: String = "Matter"

    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()

    fun isMatterRuntimeAvailable(): Boolean = runCatching {
        Class.forName("com.google.android.gms.home.matter.Matter")
        true
    }.getOrDefault(false)

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> =
        if (isMatterRuntimeAvailable()) {
            setOf(DeviceCapability.SMART_HOME_TOGGLE, DeviceCapability.TWO_WAY_STATE)
        } else {
            emptySet()
        }

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.UNSUPPORTED) }.asStateFlow()

    override suspend fun pair(request: PairingRequest): PairingResult {
        return if (isMatterRuntimeAvailable()) {
            PairingResult.Unsupported(
                "Matter SDK detected, but platform commissioning Activity requires Google Play Services enrollment on a physical device."
            )
        } else {
            PairingResult.Unsupported(
                "Matter commissioning requires adding play-services-home / CHIP SDK and running on a device with Google Play Services. " +
                    "As a local alternative, bridge Matter devices through Home Assistant or MQTT."
            )
        }
    }

    override suspend fun connect(device: Device): Result<Unit> =
        Result.failure(UnsupportedOperationException("Matter direct control is not active in this build; use Home Assistant bridge or enroll CHIP SDK."))

    override suspend fun disconnect(deviceId: String) {}
    override suspend fun forget(device: Device) {}

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult =
        CommandResult.Unsupported(
            "Direct Matter cluster commands require an active CHIP/Matter fabric controller. Bridge via Home Assistant or MQTT for immediate local control."
        )
}
