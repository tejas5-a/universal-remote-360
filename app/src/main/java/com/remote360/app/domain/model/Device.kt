package com.remote360.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProtocolType(val displayName: String, val transport: TransportType) {
    ANDROID_TV_V2("Android TV v2", TransportType.WIFI),
    SAMSUNG_TIZEN("Samsung Tizen", TransportType.WIFI),
    LG_WEBOS("LG webOS", TransportType.WIFI),
    SONY_BRAVIA("Sony Bravia", TransportType.WIFI),
    BLUETOOTH_BLE("Bluetooth LE", TransportType.BLUETOOTH),
    BLUETOOTH_CLASSIC("Bluetooth Classic", TransportType.BLUETOOTH),
    INFRARED("Infrared (IR)", TransportType.INFRARED),
    HOME_ASSISTANT("Home Assistant", TransportType.SMART_HOME),
    MQTT("MQTT", TransportType.SMART_HOME),
    MATTER("Matter", TransportType.SMART_HOME);

    val requiresPairing: Boolean
        get() = when (this) {
            ANDROID_TV_V2, SAMSUNG_TIZEN, LG_WEBOS, SONY_BRAVIA,
            BLUETOOTH_BLE, BLUETOOTH_CLASSIC, HOME_ASSISTANT, MQTT, MATTER -> true
            INFRARED -> false
        }
}

@Serializable
enum class TransportType(val displayName: String) {
    WIFI("Wi-Fi"),
    BLUETOOTH("Bluetooth"),
    INFRARED("IR"),
    SMART_HOME("Smart Home")
}

@Serializable
enum class DeviceCategory(val displayName: String) {
    TV("Smart TV"),
    ANDROID_TV("Android / Google TV"),
    ONEPLUS_TV("OnePlus TV"),
    AC("Air Conditioner"),
    PROJECTOR("Projector"),
    SET_TOP_BOX("Set-Top Box"),
    SOUNDBAR("Soundbar"),
    MEDIA_DEVICE("Media Device"),
    BLUETOOTH_PERIPHERAL("Bluetooth Device"),
    SMART_LIGHT("Smart Light"),
    SMART_SWITCH("Smart Switch"),
    SMART_SENSOR("Smart Sensor"),
    IR_HUB("Wi-Fi IR Hub"),
    GENERIC_APPLIANCE("Appliance")
}

@Serializable
enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    PAIRING_REQUIRED,
    PAIRING_IN_PROGRESS,
    CONNECTED,
    RECONNECTING,
    ONE_WAY_READY,
    UNSUPPORTED,
    ERROR
}

@Serializable
enum class PairingStatus {
    NOT_PAIRED,
    PENDING_PIN,
    PENDING_ON_DEVICE_CONFIRMATION,
    PAIRED,
    FAILED,
    NOT_REQUIRED
}

@Serializable
data class Device(
    val id: String,
    val name: String,
    val manufacturer: String = "Unknown",
    val model: String = "Unknown",
    val category: DeviceCategory,
    val protocol: ProtocolType,
    val host: String? = null,
    val port: Int? = null,
    val macAddress: String? = null,
    val room: String = "Living Room",
    val isPaired: Boolean = false,
    val pairingCredentialRefId: String? = null,
    val irProfileId: String? = null,
    val irHubHost: String? = null,
    val firmwareVersion: String? = null,
    val capabilities: Set<DeviceCapability> = emptySet(),
    val isFavorite: Boolean = false,
    val lastConnectedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class DiscoveredDevice(
    val discoveryId: String,
    val name: String,
    val manufacturer: String,
    val model: String,
    val host: String? = null,
    val port: Int? = null,
    val macAddress: String? = null,
    val protocol: ProtocolType,
    val category: DeviceCategory,
    val serviceType: String,
    val rssi: Int? = null,
    val txtRecords: Map<String, String> = emptyMap(),
    val requiresManualSetup: Boolean = false,
    val notes: String? = null
)

@Serializable
data class DeviceRuntimeState(
    val deviceId: String,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val pairingStatus: PairingStatus = PairingStatus.NOT_PAIRED,
    val lastError: String? = null,
    val lastUpdatedEpochMs: Long = System.currentTimeMillis(),
    val activeCapabilities: Set<DeviceCapability> = emptySet(),
    val reportedPowerState: Boolean? = null,
    val reportedVolume: Int? = null,
    val reportedMuted: Boolean? = null,
    val batteryPercent: Int? = null
)
