package com.remote360.app.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AcMode(val label: String) {
    COOL("Cool"),
    HEAT("Heat"),
    DRY("Dry"),
    FAN("Fan"),
    AUTO("Auto")
}

@Serializable
enum class AcFanSpeed(val label: String) {
    AUTO("Auto"),
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    TURBO("Turbo")
}

@Serializable
data class AcState(
    val powerOn: Boolean = true,
    val temperatureC: Int = 24,
    val mode: AcMode = AcMode.COOL,
    val fanSpeed: AcFanSpeed = AcFanSpeed.AUTO,
    val swingVertical: Boolean = false,
    val swingHorizontal: Boolean = false
)

@Serializable
enum class IrEncodingProtocol(val label: String, val defaultFrequencyHz: Int) {
    NEC("NEC", 38000),
    SAMSUNG32("Samsung 32", 38000),
    SONY_SIRC_12("Sony SIRC 12-bit", 40000),
    SONY_SIRC_15("Sony SIRC 15-bit", 40000),
    SONY_SIRC_20("Sony SIRC 20-bit", 40000),
    RC5("Philips RC5", 36000),
    RC6("Philips RC6", 36000),
    KASEIKYO("Kaseikyo / Panasonic", 36700),
    RAW_TIMING("Raw Microsecond Pattern", 38000)
}

@Serializable
data class IrSignal(
    val keyCode: String,
    val label: String,
    val protocol: IrEncodingProtocol,
    val frequencyHz: Int = protocol.defaultFrequencyHz,
    val address: Long = 0L,
    val command: Long = 0L,
    val rawPatternUs: List<Int> = emptyList()
)

@Serializable
data class IrProfile(
    val id: String,
    val manufacturer: String,
    val modelSeries: String,
    val category: DeviceCategory,
    val protocol: IrEncodingProtocol,
    val frequencyHz: Int,
    val signals: List<IrSignal>,
    val notes: String = ""
)

@Serializable
data class IrHardwareStatus(
    val hasBuiltInBlaster: Boolean,
    val carrierFrequenciesHz: List<IntRangeDto> = emptyList(),
    val statusMessage: String
)

@Serializable
data class IntRangeDto(val minHz: Int, val maxHz: Int)

@Serializable
data class SmartHomeEntity(
    val entityId: String,
    val friendlyName: String,
    val domain: String,
    val state: String,
    val attributes: Map<String, String> = emptyMap(),
    val sourceProtocol: ProtocolType,
    val lastUpdatedEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class AutomationStep(
    val id: String,
    val deviceId: String,
    val deviceName: String,
    val command: RemoteCommand,
    val delayAfterMs: Long = 500L
)

@Serializable
data class AutomationSequence(
    val id: String,
    val name: String,
    val description: String = "",
    val steps: List<AutomationStep> = emptyList(),
    val isEnabled: Boolean = true,
    val lastRunAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class CommandHistoryEntry(
    val id: Long = 0,
    val deviceId: String,
    val deviceName: String,
    val protocol: ProtocolType,
    val commandName: String,
    val success: Boolean,
    val resultDetail: String,
    val isOneWayUnconfirmed: Boolean = false,
    val timestampEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class RemoteLayoutButton(
    val id: String,
    val label: String,
    val command: RemoteCommand,
    val row: Int,
    val column: Int,
    val span: Int = 1
)

@Serializable
data class RemoteLayout(
    val id: String,
    val deviceId: String,
    val name: String,
    val buttons: List<RemoteLayoutButton>,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Serializable
data class FavoriteItem(
    val id: String,
    val deviceId: String,
    val label: String,
    val command: RemoteCommand?,
    val sortOrder: Int = 0
)

@Serializable
enum class ThemeMode { DARK, LIGHT, SYSTEM }

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val hapticsEnabled: Boolean = true,
    val autoReconnect: Boolean = true,
    val requireTlsWhenSupported: Boolean = true,
    val allowLocalHttpFallback: Boolean = false,
    val irHubBaseUrl: String = "",
    val homeAssistantUrl: String = "",
    val mqttBrokerHost: String = "",
    val mqttBrokerPort: Int = 8883,
    val mqttUseTls: Boolean = true,
    val redactedDiagnosticsLogging: Boolean = true
)
