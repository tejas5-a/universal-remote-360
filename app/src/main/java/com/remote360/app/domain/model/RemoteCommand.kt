package com.remote360.app.domain.model

import kotlinx.serialization.Serializable

/**
 * Explicit capability flags reported per device/protocol.
 * Never assume all manufacturers support the same commands.
 */
@Serializable
enum class DeviceCapability(val label: String) {
    POWER_TOGGLE("Power Toggle"),
    POWER_ON_OFF_DISCRETE("Discrete Power On/Off"),
    WAKE_ON_LAN("Wake-on-LAN"),
    DPAD_NAVIGATION("D-Pad Navigation"),
    HOME("Home"),
    BACK("Back"),
    MENU("Menu"),
    VOLUME_CONTROL("Volume Control"),
    VOLUME_SET_EXACT("Set Exact Volume"),
    MUTE("Mute"),
    CHANNEL_CONTROL("Channel Control"),
    NUMBER_PAD("Number Pad"),
    MEDIA_PLAYBACK("Media Controls"),
    TEXT_INPUT("Keyboard Input"),
    APP_LAUNCH("App Launching"),
    INPUT_SOURCE("Input Source"),
    COLOR_BUTTONS("Color Buttons"),
    POINTER_CONTROL("Touchpad / Pointer"),
    AC_TEMPERATURE("AC Temperature"),
    AC_MODE("AC Mode"),
    AC_FAN_SPEED("AC Fan Speed"),
    AC_SWING("AC Swing"),
    BLE_GATT_READ("BLE GATT Read"),
    BLE_GATT_WRITE("BLE GATT Write"),
    BLE_BATTERY("Battery Level"),
    BLE_HID_CONTROL("BLE HID Control"),
    CLASSIC_HID("Bluetooth Classic HID"),
    CLASSIC_SPP("Bluetooth Classic SPP"),
    IR_TRANSMIT("IR Transmit"),
    SMART_HOME_TOGGLE("On/Off Toggle"),
    SMART_HOME_BRIGHTNESS("Brightness"),
    SMART_HOME_MQTT_PUB("MQTT Publish"),
    TWO_WAY_STATE("Two-Way State Feedback")
}

@Serializable
sealed class RemoteCommand {
    abstract val capabilityRequired: DeviceCapability
    abstract val displayName: String

    @Serializable data object PowerToggle : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.POWER_TOGGLE
        override val displayName = "Power"
    }
    @Serializable data object PowerOn : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.POWER_ON_OFF_DISCRETE
        override val displayName = "Power On"
    }
    @Serializable data object PowerOff : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.POWER_ON_OFF_DISCRETE
        override val displayName = "Power Off"
    }
    @Serializable data object WakeOnLan : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.WAKE_ON_LAN
        override val displayName = "Wake on LAN"
    }

    @Serializable data object DpadUp : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.DPAD_NAVIGATION
        override val displayName = "Up"
    }
    @Serializable data object DpadDown : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.DPAD_NAVIGATION
        override val displayName = "Down"
    }
    @Serializable data object DpadLeft : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.DPAD_NAVIGATION
        override val displayName = "Left"
    }
    @Serializable data object DpadRight : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.DPAD_NAVIGATION
        override val displayName = "Right"
    }
    @Serializable data object DpadOk : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.DPAD_NAVIGATION
        override val displayName = "OK"
    }

    @Serializable data object Home : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.HOME
        override val displayName = "Home"
    }
    @Serializable data object Back : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.BACK
        override val displayName = "Back"
    }
    @Serializable data object Menu : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MENU
        override val displayName = "Menu"
    }
    @Serializable data object Info : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MENU
        override val displayName = "Info"
    }
    @Serializable data object Settings : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MENU
        override val displayName = "Settings"
    }

    @Serializable data object VolumeUp : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.VOLUME_CONTROL
        override val displayName = "Volume Up"
    }
    @Serializable data object VolumeDown : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.VOLUME_CONTROL
        override val displayName = "Volume Down"
    }
    @Serializable data class SetVolume(val level: Int) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.VOLUME_SET_EXACT
        override val displayName = "Volume $level"
    }
    @Serializable data object Mute : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MUTE
        override val displayName = "Mute"
    }

    @Serializable data object ChannelUp : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.CHANNEL_CONTROL
        override val displayName = "Channel Up"
    }
    @Serializable data object ChannelDown : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.CHANNEL_CONTROL
        override val displayName = "Channel Down"
    }
    @Serializable data class Digit(val number: Int) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.NUMBER_PAD
        override val displayName = "Digit $number"
    }

    @Serializable data object Play : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Play"
    }
    @Serializable data object Pause : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Pause"
    }
    @Serializable data object PlayPause : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Play/Pause"
    }
    @Serializable data object Stop : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Stop"
    }
    @Serializable data object Rewind : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Rewind"
    }
    @Serializable data object FastForward : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Fast Forward"
    }
    @Serializable data object PreviousTrack : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Previous"
    }
    @Serializable data object NextTrack : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.MEDIA_PLAYBACK
        override val displayName = "Next"
    }

    @Serializable data class SendText(val text: String) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.TEXT_INPUT
        override val displayName = "Send Text"
    }
    @Serializable data object InputSource : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.INPUT_SOURCE
        override val displayName = "Input"
    }
    @Serializable data class LaunchApp(val appId: String, val appLabel: String = appId) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.APP_LAUNCH
        override val displayName = "Launch $appLabel"
    }
    @Serializable data class ColorKey(val color: RemoteColor) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.COLOR_BUTTONS
        override val displayName = color.name
    }

    @Serializable data class AcSetState(val state: AcState) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.AC_TEMPERATURE
        override val displayName = "AC ${state.mode.label} ${state.temperatureC}°C"
    }
    @Serializable data object AcPowerToggle : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.POWER_TOGGLE
        override val displayName = "AC Power"
    }

    @Serializable data class RawIrKey(val keyCode: String, val label: String = keyCode) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.IR_TRANSMIT
        override val displayName = label
    }

    @Serializable data class SmartServiceCall(
        val domain: String,
        val service: String,
        val entityId: String,
        val payloadJson: String = "{}"
    ) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.SMART_HOME_TOGGLE
        override val displayName = "$domain.$service"
    }

    @Serializable data class MqttPublish(
        val topic: String,
        val payload: String,
        val qos: Int = 0,
        val retained: Boolean = false
    ) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.SMART_HOME_MQTT_PUB
        override val displayName = "MQTT $topic"
    }

    @Serializable data class BleWriteCharacteristic(
        val serviceUuid: String,
        val characteristicUuid: String,
        val valueHex: String
    ) : RemoteCommand() {
        override val capabilityRequired = DeviceCapability.BLE_GATT_WRITE
        override val displayName = "BLE Write"
    }
}

@Serializable
enum class RemoteColor { RED, GREEN, YELLOW, BLUE }

/**
 * Result of executing a command against a real protocol adapter.
 * Distinguishes confirmed two-way delivery from one-way IR blasts.
 */
@Serializable
sealed class CommandResult {
    @Serializable
    data class Acknowledged(val message: String = "Command acknowledged by device") : CommandResult()

    /**
     * Used strictly for Infrared and broadcast protocols where no confirmation exists.
     */
    @Serializable
    data class TransmittedUnconfirmed(
        val message: String = "Signal transmitted. One-way protocol cannot confirm appliance state."
    ) : CommandResult()

    @Serializable
    data class Unsupported(val reason: String) : CommandResult()

    @Serializable
    data class NotConnected(val reason: String = "Device is not connected") : CommandResult()

    @Serializable
    data class PairingRequired(val reason: String = "Pair this device before sending commands") : CommandResult()

    @Serializable
    data class PermissionDenied(val permission: String, val reason: String) : CommandResult()

    @Serializable
    data class Failed(val reason: String, val code: String? = null) : CommandResult()

    val isSuccess: Boolean
        get() = this is Acknowledged || this is TransmittedUnconfirmed
}

@Serializable
sealed class PairingResult {
    @Serializable
    data class AwaitingPin(val prompt: String) : PairingResult()

    @Serializable
    data class AwaitingDeviceConfirmation(val prompt: String) : PairingResult()

    @Serializable
    data class Success(
        val credentialRefId: String,
        val summary: String,
        val detectedCapabilities: Set<DeviceCapability> = emptySet()
    ) : PairingResult()

    @Serializable
    data class Unsupported(val reason: String) : PairingResult()

    @Serializable
    data class Failed(val reason: String) : PairingResult()
}

@Serializable
data class PairingRequest(
    val device: Device,
    val pinCode: String? = null,
    val preSharedKey: String? = null,
    val token: String? = null,
    val useTls: Boolean = true,
    val allowLocalHttpFallback: Boolean = false
)
