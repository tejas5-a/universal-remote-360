package com.remote360.app.protocol.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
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
import com.remote360.app.security.SecureLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class BleServiceSummary(
    val serviceUuid: String,
    val label: String,
    val characteristicUuids: List<String>
)

/**
 * Real Android Bluetooth Low Energy (BLE) adapter.
 * Manages BluetoothLeScanner discovery, BluetoothGatt connections, GATT service capability
 * detection, characteristic writes, disconnect, and forget.
 */
@Singleton
class BluetoothBleAdapter @Inject constructor(
    private val context: Context
) : DeviceAdapter, DiscoveryProvider {

    override val protocol: ProtocolType = ProtocolType.BLUETOOTH_BLE
    override val displayName: String = "Bluetooth LE"
    override val name: String = "BLE Scanner"

    private val bluetoothManager: BluetoothManager?
        get() = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val stateFlows = ConcurrentHashMap<String, MutableStateFlow<ConnectionState>>()
    private val gattConnections = ConcurrentHashMap<String, BluetoothGatt>()
    private val discoveredServices = ConcurrentHashMap<String, List<BleServiceSummary>>()
    private val batteryLevels = ConcurrentHashMap<String, Int>()

    fun getDiscoveredServices(deviceId: String): List<BleServiceSummary> =
        discoveredServices[deviceId].orEmpty()

    fun getBatteryLevel(deviceId: String): Int? = batteryLevels[deviceId]

    fun isBluetoothAvailable(): Boolean = btAdapter != null && btAdapter?.isEnabled == true

    override fun getSupportedCapabilities(device: Device): Set<DeviceCapability> {
        val services = discoveredServices[device.id].orEmpty().map { it.serviceUuid.lowercase() }
        val caps = mutableSetOf(DeviceCapability.BLE_GATT_READ, DeviceCapability.BLE_GATT_WRITE)
        if (services.any { it.startsWith("0000180f") }) caps += DeviceCapability.BLE_BATTERY
        if (services.any { it.startsWith("00001812") }) {
            caps += setOf(DeviceCapability.BLE_HID_CONTROL, DeviceCapability.DPAD_NAVIGATION, DeviceCapability.MEDIA_PLAYBACK)
        }
        if (services.any { it.startsWith("00001844") }) caps += DeviceCapability.VOLUME_CONTROL
        if (services.any { it.startsWith("00001848") }) caps += DeviceCapability.MEDIA_PLAYBACK
        return caps
    }

    override fun observeConnectionState(deviceId: String): StateFlow<ConnectionState> =
        stateFlows.getOrPut(deviceId) { MutableStateFlow(ConnectionState.DISCONNECTED) }.asStateFlow()

    private fun setState(deviceId: String, state: ConnectionState) {
        stateFlows.getOrPut(deviceId) { MutableStateFlow(state) }.value = state
    }

    @SuppressLint("MissingPermission")
    override fun discover(): Flow<DiscoveredDevice> = callbackFlow {
        if (!PermissionHelper.hasBluetoothPermissions(context)) {
            SecureLogger.w("BLE", "Bluetooth permissions not granted; skipping scan")
            close()
            return@callbackFlow
        }
        val scanner = btAdapter?.bluetoothLeScanner
        if (scanner == null || btAdapter?.isEnabled != true) {
            SecureLogger.w("BLE", "Bluetooth LE scanner unavailable or Bluetooth disabled")
            close()
            return@callbackFlow
        }

        val seen = ConcurrentHashMap.newKeySet<String>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val addr = result.device?.address ?: return
                if (!seen.add(addr)) return
                val devName = runCatching { result.device.name }.getOrNull()
                    ?: result.scanRecord?.deviceName
                    ?: "BLE Device ($addr)"
                val serviceUuids = result.scanRecord?.serviceUuids?.map { it.uuid.toString() }.orEmpty()
                trySend(
                    DiscoveredDevice(
                        discoveryId = "ble_$addr",
                        name = devName,
                        manufacturer = "Bluetooth LE",
                        model = if (serviceUuids.any { it.lowercase().startsWith("00001812") }) "HID Peripheral" else "GATT Device",
                        macAddress = addr,
                        protocol = ProtocolType.BLUETOOTH_BLE,
                        category = DeviceCategory.BLUETOOTH_PERIPHERAL,
                        serviceType = "ble_adv",
                        rssi = result.rssi,
                        txtRecords = if (serviceUuids.isNotEmpty()) mapOf("services" to serviceUuids.joinToString(",")) else emptyMap()
                    )
                )
            }

            override fun onScanFailed(errorCode: Int) {
                SecureLogger.w("BLE", "BLE scan failed with code=$errorCode")
            }
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        runCatching { scanner.startScan(null, settings, callback) }
            .onFailure { SecureLogger.w("BLE", "Failed to start BLE scan: ${it.message}") }

        awaitClose {
            runCatching { scanner.stopScan(callback) }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun pair(request: PairingRequest): PairingResult {
        val device = request.device
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            return PairingResult.Failed("BLUETOOTH_CONNECT permission is required to pair BLE devices.")
        }
        val res = connect(device)
        return if (res.isSuccess) {
            PairingResult.Success(
                credentialRefId = "ble_bond_${device.macAddress ?: device.id}",
                summary = "BLE GATT connected. Discovered ${discoveredServices[device.id]?.size ?: 0} service(s).",
                detectedCapabilities = getSupportedCapabilities(device)
            )
        } else {
            PairingResult.Failed(res.exceptionOrNull()?.message ?: "BLE connection failed.")
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: Device): Result<Unit> = withContext(Dispatchers.IO) {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            return@withContext Result.failure(SecurityException("BLUETOOTH_CONNECT permission denied"))
        }
        val mac = device.macAddress
            ?: return@withContext Result.failure(IllegalArgumentException("Bluetooth MAC address required"))
        val adapter = btAdapter
            ?: return@withContext Result.failure(IllegalStateException("Bluetooth adapter unavailable"))
        if (!adapter.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Bluetooth is turned off"))
        }

        disconnect(device.id)
        setState(device.id, ConnectionState.CONNECTING)
        val deferred = CompletableDeferred<Result<Unit>>()

        val btDevice: BluetoothDevice = runCatching { adapter.getRemoteDevice(mac) }
            .getOrElse { return@withContext Result.failure(it) }

        val gattCallback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_DISCONNECTED) {
                    setState(device.id, ConnectionState.ERROR)
                    gattConnections.remove(device.id)
                    runCatching { gatt.close() }
                    if (!deferred.isCompleted) {
                        deferred.complete(Result.failure(IllegalStateException("BLE disconnected (GATT status=$status)")))
                    }
                    return
                }
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gattConnections[device.id] = gatt
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    gattConnections.remove(device.id)
                    setState(device.id, ConnectionState.DISCONNECTED)
                    runCatching { gatt.close() }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    val summaries = gatt.services.map { svc ->
                        BleServiceSummary(
                            serviceUuid = svc.uuid.toString(),
                            label = labelForService(svc.uuid),
                            characteristicUuids = svc.characteristics.map { it.uuid.toString() }
                        )
                    }
                    discoveredServices[device.id] = summaries
                    // Read battery characteristic if present
                    gatt.getService(BATTERY_SERVICE_UUID)?.getCharacteristic(BATTERY_LEVEL_UUID)?.let { char ->
                        runCatching { gatt.readCharacteristic(char) }
                    }
                    setState(device.id, ConnectionState.CONNECTED)
                    if (!deferred.isCompleted) deferred.complete(Result.success(Unit))
                } else {
                    setState(device.id, ConnectionState.ERROR)
                    if (!deferred.isCompleted) {
                        deferred.complete(Result.failure(IllegalStateException("GATT service discovery failed ($status)")))
                    }
                }
            }

            @Deprecated("Deprecated in API 33")
            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_LEVEL_UUID) {
                    val level = characteristic.value?.firstOrNull()?.toInt()?.and(0xFF)
                    if (level != null) batteryLevels[device.id] = level
                }
            }

            override fun onCharacteristicRead(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                value: ByteArray,
                status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == BATTERY_LEVEL_UUID) {
                    value.firstOrNull()?.toInt()?.and(0xFF)?.let { batteryLevels[device.id] = it }
                }
            }
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                btDevice.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } else {
                btDevice.connectGatt(context, false, gattCallback)
            }
        }.onFailure {
            setState(device.id, ConnectionState.ERROR)
            return@withContext Result.failure(it)
        }

        withTimeoutOrNull(12_000L) { deferred.await() }
            ?: run {
                disconnect(device.id)
                Result.failure(IllegalStateException("BLE GATT connection timed out"))
            }
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect(deviceId: String) {
        gattConnections.remove(deviceId)?.let { gatt ->
            runCatching {
                gatt.disconnect()
                gatt.close()
            }
        }
        setState(deviceId, ConnectionState.DISCONNECTED)
    }

    override suspend fun forget(device: Device) {
        disconnect(device.id)
        discoveredServices.remove(device.id)
        batteryLevels.remove(device.id)
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
        if (!PermissionHelper.hasBluetoothConnectPermission(context)) {
            return CommandResult.PermissionDenied("BLUETOOTH_CONNECT", "Bluetooth permission is required.")
        }
        val gatt = gattConnections[device.id]
            ?: return CommandResult.NotConnected("Connect to ${device.name} over BLE first.")

        return when (command) {
            is RemoteCommand.BleWriteCharacteristic -> {
                val svcUuid = runCatching { UUID.fromString(command.serviceUuid) }.getOrNull()
                    ?: return CommandResult.Failed("Invalid service UUID.")
                val charUuid = runCatching { UUID.fromString(command.characteristicUuid) }.getOrNull()
                    ?: return CommandResult.Failed("Invalid characteristic UUID.")
                val bytes = parseHex(command.valueHex)
                    ?: return CommandResult.Failed("Invalid hexadecimal payload.")
                val char = gatt.getService(svcUuid)?.getCharacteristic(charUuid)
                    ?: return CommandResult.Unsupported("GATT characteristic not found on this device.")

                val initiated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(char, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    char.value = bytes
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(char)
                }
                if (initiated) {
                    CommandResult.Acknowledged("GATT write queued for ${charUuid.toString().take(8)}…")
                } else {
                    CommandResult.Failed("GATT write rejected by stack.")
                }
            }
            else -> CommandResult.Unsupported(
                "${command.displayName} requires a device-specific BLE GATT profile or HID pairing. Inspect GATT services to verify support."
            )
        }
    }

    companion object {
        val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        val BATTERY_LEVEL_UUID: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

        fun labelForService(uuid: UUID): String {
            val short = uuid.toString().lowercase().substring(4, 8)
            return when (short) {
                "1800" -> "Generic Access"
                "1801" -> "Generic Attribute"
                "180a" -> "Device Information"
                "180f" -> "Battery Service"
                "1812" -> "Human Interface Device (HID)"
                "1844" -> "Volume Control Service"
                "1848" -> "Media Control Service"
                "1849" -> "Generic Media Control"
                else -> "Custom Service (0x$short)"
            }
        }

        fun parseHex(hex: String): ByteArray? {
            val cleaned = hex.replace(" ", "").replace(":", "").trim()
            if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
            if (!cleaned.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
            return ByteArray(cleaned.length / 2) { i ->
                cleaned.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }
    }
}
