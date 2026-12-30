package com.remote360.app.protocol.androidtv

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLSocket

/**
 * Production-oriented Android TV Remote v2 adapter (Google TV, Android TV, OnePlus TV).
 * - Pairing port: 6467 (mutual TLS, Polo/v2 protobuf handshake with 6-hex-char PIN verification)
 * - Remote control port: 6466 (mutual TLS, protobuf key injection, app launch, IME text, keepalive)
 * - Pins the TV's SHA-256 certificate fingerprint in Room pairing_credentials table.
 * - Never fakes pairing or bypasses certificate verification on subsequent connections.
 */
@Singleton
class AndroidTvRemoteV2Adapter @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val credentialVault: CredentialVault
) : DeviceAdapter {

    override val protocol: ProtocolType = ProtocolType.ANDROID_TV_V2
    override val displayName: String = "Android TV Remote v2"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val activeSessions = ConcurrentHashMap<String, ActiveSession>()
    private val pendingPairing = ConcurrentHashMap<String, PendingPairingSession>()

    private data class ActiveSession(
        val socket: SSLSocket,
        val output: OutputStream,
        val readerJob: Job
    )

    private data class PendingPairingSession(
        val socket: SSLSocket,
        val input: InputStream,
        val output: OutputStream,
        val serverCert: X509Certificate,
        val serverFingerprint: String,
        val clientCert: X509Certificate
    )

    private val baseCapabilities = setOf(
        DeviceCapability.POWER_TOGGLE,
        DeviceCapability.DPAD_NAVIGATION,
        DeviceCapability.HOME,
        DeviceCapability.BACK,
        DeviceCapability.MENU,
        DeviceCapability.VOLUME_CONTROL,
        DeviceCapability.MUTE,
        DeviceCapability.CHANNEL_CONTROL,
        DeviceCapability.NUMBER_PAD,
        DeviceCapability.MEDIA_PLAYBACK,
        DeviceCapability.TEXT_INPUT,
        DeviceCapability.APP_LAUNCH,
        DeviceCapability.INPUT_SOURCE
    )

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> = baseCapabilities

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.DISCONNECTED) }.asStateFlow()

    private fun setState(deviceId: String, state: ConnectionState) {
        stateFlows.getOrPut(deviceId) { MutableStateFlow(state) }.value = state
    }

    override suspend fun pair(request: PairingRequest): PairingResult = withContext(Dispatchers.IO) {
        val device = request.device
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext PairingResult.Failed("Valid local network IP address is required for Android TV pairing.")

        // Step 2: user submitted 6-character hex PIN from TV screen
        if (!request.pinCode.isNullOrBlank()) {
            val pending = pendingPairing[device.id]
                ?: return@withContext PairingResult.Failed("No active pairing session. Tap 'Start Pairing' first.")
            return@withContext completePairingWithPin(device, pending, request.pinCode.trim())
        }

        // Step 1: open mutual TLS socket to port 6467 and trigger on-screen PIN
        val pinPort = PAIRING_PORT
        return@withContext try {
            val clientKs = loadOrCreateClientKeyStore()
                ?: return@withContext PairingResult.Failed(
                    "Client TLS identity could not be initialized on this Android Keystore provider."
                )

            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(clientKs, KEYSTORE_PASS)
            }
            var capturedFingerprint: String? = null
            val (factory, _) = TlsPinningManager.createPinnedSslSocketFactory(
                expectedSha256 = null,
                allowFirstUseCapture = true,
                keyManagers = kmf.keyManagers,
                onFingerprintCaptured = { fp -> capturedFingerprint = fp }
            )

            val socket = factory.createSocket() as SSLSocket
            socket.soTimeout = 15_000
            socket.connect(InetSocketAddress(host, pinPort), 6_000)
            socket.startHandshake()

            val serverCert = socket.session.peerCertificates.firstOrNull() as? X509Certificate
                ?: run {
                    socket.close()
                    return@withContext PairingResult.Failed("TV did not present a TLS certificate.")
                }
            val fingerprint = capturedFingerprint ?: TlsPinningManager.sha256Fingerprint(serverCert)
            val clientCert = clientKs.getCertificate(CLIENT_ALIAS) as? X509Certificate
                ?: run {
                    socket.close()
                    return@withContext PairingResult.Failed("Missing local client certificate.")
                }

            val input = socket.inputStream
            val output = socket.outputStream

            sendFramed(output, AndroidTvPairingMessages.pairingRequest())
            readFramed(input) // PairingRequestAck

            sendFramed(output, AndroidTvPairingMessages.pairingOption())
            readFramed(input) // PairingOptionAck

            sendFramed(output, AndroidTvPairingMessages.pairingConfiguration())
            val configAck = readFramed(input)
            if (configAck != null && AndroidTvPairingMessages.extractStatus(configAck) != AndroidTvPairingMessages.STATUS_OK) {
                socket.close()
                return@withContext PairingResult.Failed("TV rejected pairing configuration.")
            }

            pendingPairing[device.id] = PendingPairingSession(
                socket = socket,
                input = input,
                output = output,
                serverCert = serverCert,
                serverFingerprint = fingerprint,
                clientCert = clientCert
            )
            setState(device.id, ConnectionState.PAIRING_REQUIRED)
            PairingResult.AwaitingPin("Enter the 6-character code displayed on ${device.name}.")
        } catch (e: Exception) {
            SecureLogger.w("AndroidTV", "Pairing initiation failed for $host:$pinPort: ${e.message}")
            setState(device.id, ConnectionState.ERROR)
            PairingResult.Failed("Unable to reach Android TV pairing service at $host:$pinPort — ${e.message}")
        }
    }

    private fun completePairingWithPin(
        device: Device,
        pending: PendingPairingSession,
        pinCode: String
    ): PairingResult {
        if (!AndroidTvPairingSecret.isValidHexPin(pinCode)) {
            return PairingResult.Failed("PIN must be a 6-character hexadecimal code (0-9, A-F).")
        }
        return try {
            val clientPub = pending.clientCert.publicKey as? RSAPublicKey
                ?: return PairingResult.Failed("Unsupported client public key type.")
            val serverPub = pending.serverCert.publicKey as? RSAPublicKey
                ?: return PairingResult.Failed("Unsupported TV public key type.")

            val hash = AndroidTvPairingSecret.computeExpectedHash(clientPub, serverPub, pinCode)
            sendFramed(pending.output, AndroidTvPairingMessages.pairingSecret(hash))
            val ack = readFramed(pending.input)
            val status = ack?.let { AndroidTvPairingMessages.extractStatus(it) } ?: -1L
            runCatching { pending.socket.close() }
            pendingPairing.remove(device.id)

            if (status != AndroidTvPairingMessages.STATUS_OK) {
                return PairingResult.Failed("Incorrect PIN or TV rejected pairing (status=$status).")
            }

            val refId = "atv_cert_${device.id}"
            credentialVault.storeSecret(refId, "PINNED:${pending.serverFingerprint}")
            deviceRepository.saveCredentialRefBlocking(refId, device.id, protocol.name, CLIENT_ALIAS, pending.serverFingerprint)
            PairingResult.Success(
                credentialRefId = refId,
                summary = "Paired securely with certificate pin ${pending.serverFingerprint.take(17)}…",
                detectedCapabilities = baseCapabilities
            )
        } catch (e: Exception) {
            runCatching { pending.socket.close() }
            pendingPairing.remove(device.id)
            PairingResult.Failed("Pairing verification failed: ${e.message}")
        }
    }

    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        val host = device.host?.takeIf { NetworkSafetyGuard.isValidLocalHost(it) }
            ?: return@withContext Result.failure(IllegalArgumentException("Valid local IP required"))
        val pinnedFingerprint = deviceRepository.getCertFingerprint(device.id)
            ?: return@withContext Result.failure(IllegalStateException("Device must be paired first"))

        disconnect(device.id)
        setState(device.id, ConnectionState.CONNECTING)

        return@withContext runCatching {
            val clientKs = loadOrCreateClientKeyStore()
                ?: error("Android TV client certificate unavailable")
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(clientKs, KEYSTORE_PASS)
            }
            val (factory, _) = TlsPinningManager.createPinnedSslSocketFactory(
                expectedSha256 = pinnedFingerprint,
                allowFirstUseCapture = false,
                keyManagers = kmf.keyManagers
            )
            val port = device.port?.takeIf { NetworkSafetyGuard.isValidPort(it) } ?: REMOTE_PORT
            val socket = factory.createSocket() as SSLSocket
            socket.soTimeout = 30_000
            socket.connect(InetSocketAddress(host, port), 5_000)
            socket.startHandshake()

            val output = socket.outputStream
            val input = socket.inputStream
            sendFramed(output, AndroidTvRemoteMessages.configureMessage())

            val readerJob = scope.launch {
                try {
                    while (isActive && !socket.isClosed) {
                        val msg = readFramed(input) ?: break
                        val pingVal = AndroidTvRemoteMessages.extractPingVal(msg)
                        if (pingVal != null) {
                            sendFramed(output, AndroidTvRemoteMessages.pingResponse(pingVal))
                        }
                    }
                } catch (_: Exception) {
                    // Socket closed or timed out
                } finally {
                    setState(device.id, ConnectionState.DISCONNECTED)
                    activeSessions.remove(device.id)
                }
            }

            activeSessions[device.id] = ActiveSession(socket, output, readerJob)
            setState(device.id, ConnectionState.CONNECTED)
        }.onFailure { err ->
            SecureLogger.w("AndroidTV", "Connection error for ${device.name}: ${err.message}")
            setState(device.id, ConnectionState.ERROR)
        }
    }

    override suspend fun disconnect(deviceId: String) {
        activeSessions.remove(deviceId)?.let { session ->
            session.readerJob.cancel()
            runCatching { session.socket.close() }
        }
        pendingPairing.remove(deviceId)?.let { pending ->
            runCatching { pending.socket.close() }
        }
        setState(deviceId, ConnectionState.DISCONNECTED)
    }

    override suspend fun forget(device: Device) {
        disconnect(device.id)
        device.pairingCredentialRefId?.let { credentialVault.deleteSecret(it) }
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        if (!device.isPaired) {
            return@withContext CommandResult.PairingRequired("Pair ${device.name} with its 6-character TV PIN first.")
        }
        val session = activeSessions[device.id]
            ?: return@withContext CommandResult.NotConnected("Not connected to ${device.name}. Tap Connect to open the remote session.")

        val payload: ByteArray = when (command) {
            is RemoteCommand.SendText -> AndroidTvRemoteMessages.imeBatchEdit(command.text)
            is RemoteCommand.LaunchApp -> AndroidTvRemoteMessages.appLinkLaunch(command.appId)
            else -> {
                val keyCode = mapToKeyCode(command)
                    ?: return@withContext CommandResult.Unsupported("${command.displayName} is not mapped for Android TV Remote v2.")
                AndroidTvRemoteMessages.keyInject(keyCode)
            }
        }

        return@withContext try {
            synchronized(session.output) {
                sendFramed(session.output, payload)
            }
            CommandResult.Acknowledged("Sent ${command.displayName} over Android TV Remote v2")
        } catch (e: Exception) {
            disconnect(device.id)
            CommandResult.Failed("Failed to send ${command.displayName}: ${e.message}")
        }
    }

    private fun loadOrCreateClientKeyStore(): KeyStore? {
        return runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            if (ks.containsAlias(CLIENT_ALIAS)) return@runCatching ks

            val generator = java.security.KeyPairGenerator.getInstance("RSA", "AndroidKeyStore")
            val spec = android.security.keystore.KeyGenParameterSpec.Builder(
                CLIENT_ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_SIGN or android.security.keystore.KeyProperties.PURPOSE_VERIFY
            )
                .setKeySize(2048)
                .setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(android.security.keystore.KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(javax.security.auth.x500.X500Principal("CN=360-Universal-Remote"))
                .setCertificateSerialNumber(java.math.BigInteger.ONE)
                .setCertificateNotBefore(java.util.Date(System.currentTimeMillis() - 86_400_000L))
                .setCertificateNotAfter(java.util.Date(System.currentTimeMillis() + 365L * 10 * 86_400_000L))
                .build()
            generator.initialize(spec)
            generator.generateKeyPair()
            ks
        }.onFailure {
            SecureLogger.w("AndroidTV", "KeyStore client cert error: ${it.message}")
        }.getOrNull()
    }

    private fun DeviceRepository.saveCredentialRefBlocking(
        refId: String,
        deviceId: String,
        protocol: String,
        keyAlias: String,
        fingerprint: String
    ) {
        kotlinx.coroutines.runBlocking {
            saveCredentialRef(refId, deviceId, protocol, keyAlias, fingerprint)
        }
    }

    companion object {
        const val PAIRING_PORT = 6467
        const val REMOTE_PORT = 6466
        private const val CLIENT_ALIAS = "remote360_androidtv_client_cert"
        private val KEYSTORE_PASS: CharArray? = null

        fun sendFramed(output: OutputStream, payload: ByteArray) {
            output.write(ProtoWireCodec.frameMessage(payload))
            output.flush()
        }

        fun readFramed(input: InputStream): ByteArray? {
            val lenBytes = mutableListOf<Byte>()
            var length = 0
            var shift = 0
            while (shift < 32) {
                val b = input.read()
                if (b == -1) return null
                lenBytes += b.toByte()
                length = length or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            if (length <= 0 || length > 1_048_576) return null
            val buffer = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(buffer, read, length - read)
                if (n <= 0) return null
                read += n
            }
            return buffer
        }

        fun mapToKeyCode(command: RemoteCommand): Int? = when (command) {
            RemoteCommand.PowerToggle -> AndroidTvRemoteMessages.KEYCODE_POWER
            RemoteCommand.DpadUp -> AndroidTvRemoteMessages.KEYCODE_DPAD_UP
            RemoteCommand.DpadDown -> AndroidTvRemoteMessages.KEYCODE_DPAD_DOWN
            RemoteCommand.DpadLeft -> AndroidTvRemoteMessages.KEYCODE_DPAD_LEFT
            RemoteCommand.DpadRight -> AndroidTvRemoteMessages.KEYCODE_DPAD_RIGHT
            RemoteCommand.DpadOk -> AndroidTvRemoteMessages.KEYCODE_DPAD_CENTER
            RemoteCommand.Home -> AndroidTvRemoteMessages.KEYCODE_HOME
            RemoteCommand.Back -> AndroidTvRemoteMessages.KEYCODE_BACK
            RemoteCommand.Menu -> AndroidTvRemoteMessages.KEYCODE_MENU
            RemoteCommand.Info -> AndroidTvRemoteMessages.KEYCODE_INFO
            RemoteCommand.Settings -> AndroidTvRemoteMessages.KEYCODE_SETTINGS
            RemoteCommand.VolumeUp -> AndroidTvRemoteMessages.KEYCODE_VOLUME_UP
            RemoteCommand.VolumeDown -> AndroidTvRemoteMessages.KEYCODE_VOLUME_DOWN
            RemoteCommand.Mute -> AndroidTvRemoteMessages.KEYCODE_VOLUME_MUTE
            RemoteCommand.ChannelUp -> AndroidTvRemoteMessages.KEYCODE_CHANNEL_UP
            RemoteCommand.ChannelDown -> AndroidTvRemoteMessages.KEYCODE_CHANNEL_DOWN
            RemoteCommand.Play -> AndroidTvRemoteMessages.KEYCODE_MEDIA_PLAY
            RemoteCommand.Pause -> AndroidTvRemoteMessages.KEYCODE_MEDIA_PAUSE
            RemoteCommand.PlayPause -> AndroidTvRemoteMessages.KEYCODE_MEDIA_PLAY_PAUSE
            RemoteCommand.Stop -> AndroidTvRemoteMessages.KEYCODE_MEDIA_STOP
            RemoteCommand.Rewind -> AndroidTvRemoteMessages.KEYCODE_MEDIA_REWIND
            RemoteCommand.FastForward -> AndroidTvRemoteMessages.KEYCODE_MEDIA_FAST_FORWARD
            RemoteCommand.PreviousTrack -> AndroidTvRemoteMessages.KEYCODE_MEDIA_PREVIOUS
            RemoteCommand.NextTrack -> AndroidTvRemoteMessages.KEYCODE_MEDIA_NEXT
            RemoteCommand.InputSource -> AndroidTvRemoteMessages.KEYCODE_TV_INPUT
            is RemoteCommand.Digit -> if (command.number in 0..9) 7 + command.number else null
            else -> null
        }
    }
}
