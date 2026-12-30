package com.remote360.app.protocol.btclassic

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.remote360.app.domain.adapter.DeviceAdapter
import com.remote360.app.domain.adapter.DiscoveryProvider
import com.remote360.app.domain.manager.PermissionHelper
import com.remote360.app.domain.model.CommandResult
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.DiscoveredDevice
import com.remote360.app.domain.model.PairingRequest
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bluetooth Classic adapter.
 * - Lists paired/bonded Classic devices via Android BluetoothAdapter.
 * - Supports RFCOMM Serial Port Profile (SPP) connections where advertised by the target device.
 * - Reports HID Device profile availability honestly (requires Android 9 / API 28+ and OS support).
 * - Never fabricates unsupported Bluetooth TV control.
 */
@Singleton
class BluetoothClassicAdapter @Inject constructor(
    private val context: Context
) : DeviceAdapter, DiscoveryProvider {

    override val protocol: ProtocolType = ProtocolType.BLUETOOTH_CLASSIC
    override val displayName: String = "Bluetooth Classic"
    override val name: String = "Bluetooth Bonded Devices"

    private val btAdapter: BluetoothAdapter?
        get() = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val sppSockets = ConcurrentHashMap<String, BluetoothSocket>()

    val isHidDeviceProfileSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> = buildSet {
        add(DeviceCapability.CLASSIC_SPP)
        if (isHidDeviceProfileSupported) add(DeviceCapability.CLASSIC_HID)
    }

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.DISCONNECTED) }.asStateFlow()

    private fun setState(deviceId: String, state: ConnectionState) {
        stateFlows.getOrPut(deviceId) { MutableStateFlow(state) }.value = state
    }

    @SuppressLint("MissingPermission")
    override fun discover(): Flow<DiscoveredDevice> = flow {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) return@flow
        val bonded = btAdapter?.bondedDevices ?: return@flow
        bonded.forEach { bt ->
            emit(
                DiscoveredDevice(
                    discoveryId = "btc_${bt.address}",
                    name = bt.name ?: "Bluetooth Device (${bt.address})",
                    manufacturer = "Bluetooth Classic",
                    model = "Bonded Device",
                    macAddress = bt.address,
                    protocol = ProtocolType.BLUETOOTH_CLASSIC,
                    category = DeviceCategory.BLUETOOTH_PERIPHERAL,
                    serviceType = "bt_classic_bonded",
                    notes = if (isHidDeviceProfileSupported) {
                        "Supports SPP check and Android HID Device API check."
                    } else {
                        "HID Device profile requires Android 9.0 (API 28) or newer."
                    }
                )
            )
        }
    }

    override suspend fun pair(request: PairingRequest): PairingResult {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            return PairingResult.Failed("BLUETOOTH_CONNECT permission is required.")
        }
        val res = connect(request.device)
        return if (res.isSuccess) {
            PairingResult.Success(
                credentialRefId = "btc_${request.device.macAddress ?: request.device.id}",
                summary = "Connected to Bluetooth Classic device via RFCOMM SPP.",
                detectedCapabilities = getSupportedCapabilities(request.device)
            )
        } else {
            PairingResult.Failed(res.exceptionOrNull()?.message ?: "Bluetooth Classic connection failed.")
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            return@withContext Result.failure(SecurityException("BLUETOOTH_CONNECT permission required"))
        }
        val mac = device.macAddress
            ?: return@withContext Result.failure(IllegalArgumentException("MAC address required"))
        val adapter = btAdapter
            ?: return@withContext Result.failure(IllegalStateException("Bluetooth adapter unavailable"))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Bluetooth is turned off"))
        }

        disconnect(device.id)
        setState(device.id, ConnectionState.CONNECTING)
        return@withContext runCatching {
            val remote = adapter.getRemoteDevice(mac)
            val socket = remote.createRfcommSocketToServiceRecord(SPP_UUID)
            runCatching { adapter.cancelDiscovery() }
            socket.connect()
            sppSockets[device.id] = socket
            setState(device.id, ConnectionState.CONNECTED)
        }.onFailure {
            setState(device.id, ConnectionState.ERROR)
        }
    }

    override suspend fun disconnect(deviceId: String) {
        sppSockets.remove(deviceId)?.let { sock ->
            runCatching { sock.close() }
        }
        setState(deviceId, ConnectionState.DISCONNECTED)
    }

    override suspend fun forget(device: Device) {
        disconnect(device.id)
        // Note: Android does not expose a public API to unbond Classic devices from 3rd-party apps;
        // users manage OS-level bonds in System Settings > Bluetooth.
    }

    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult = withContext(Dispatchers.IO) {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            return@withContext CommandResult.PermissionDenied("BLUETOOTH_CONNECT", "Bluetooth permission is required.")
        }
        val socket = sppSockets[device.id]
            ?: return@withContext CommandResult.NotConnected(
                "Not connected over SPP. If this is a TV or speaker, pair over Wi-Fi or OS Bluetooth HID settings."
            )
        return@withContext when (command) {
            is RemoteCommand.SendText -> runCatching {
                socket.outputStream.write((command.text + "\n").toByteArray(Charsets.UTF_8))
                socket.outputStream.flush()
                CommandResult.Acknowledged("Sent text over Bluetooth SPP")
            }.getOrElse {
                CommandResult.Failed("SPP write failed: ${it.message}")
            }
            else -> CommandResult.Unsupported(
                "${command.displayName} is not supported over raw Bluetooth Classic SPP without a vendor profile or HID registration."
            )
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
