package com.remote360.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Input
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.remote360.app.domain.model.AcFanSpeed
import com.remote360.app.domain.model.AcMode
import com.remote360.app.domain.model.AcState
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCapability
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteColor
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.model.TransportType
import com.remote360.app.ui.Remote360ViewModel
import com.remote360.app.ui.components.ConnectionBadge
import com.remote360.app.ui.components.DPadControl
import com.remote360.app.ui.components.EmptyStateCard
import com.remote360.app.ui.components.OneWayIrNoticeBanner
import com.remote360.app.ui.components.RockerPill
import com.remote360.app.ui.components.TactileRemoteButton
import com.remote360.app.ui.theme.Remote360Colors

@Composable
fun RemoteScreen(
    viewModel: Remote360ViewModel,
    onOpenDiscovery: () -> Unit,
    onOpenPair: (Device) -> Unit,
    onOpenSmartHome: () -> Unit
) {
    val devices by viewModel.devices.collectAsState()
    val selectedId by viewModel.selectedDeviceId.collectAsState()
    val connStates by viewModel.connectionStates.collectAsState()
    val settings by viewModel.settings.collectAsState()

    val activeDevice = devices.firstOrNull { it.id == selectedId } ?: devices.firstOrNull()

    if (activeDevice == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.Center
        ) {
            EmptyStateCard(
                icon = Icons.Rounded.SettingsRemote,
                title = "No active remote selected",
                subtitle = "Discover a Wi-Fi TV, connect a Bluetooth device, or pick a built-in IR appliance profile to start controlling.",
                action = { Button(onClick = onOpenDiscovery) { Text("Add a Device") } }
            )
        }
        return
    }

    val state = connStates[activeDevice.id] ?: if (activeDevice.protocol == ProtocolType.INFRARED) {
        ConnectionState.ONE_WAY_READY
    } else {
        ConnectionState.DISCONNECTED
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Device switcher
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(devices, key = { it.id }) { dev ->
                    FilterChip(
                        selected = dev.id == activeDevice.id,
                        onClick = { viewModel.selectDevice(dev.id) },
                        label = { Text(dev.name) }
                    )
                }
            }
        }

        // Header card with status & quick connect/pair
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(activeDevice.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            activeDevice.protocol.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        ConnectionBadge(state)
                    }
                    if (activeDevice.protocol.requiresPairing && !activeDevice.isPaired) {
                        Button(onClick = { onOpenPair(activeDevice) }) { Text("Pair") }
                    } else if (activeDevice.protocol != ProtocolType.INFRARED && state != ConnectionState.CONNECTED) {
                        OutlinedButton(onClick = { viewModel.connectDevice(activeDevice) }) { Text("Connect") }
                    }
                }
            }
        }

        // Always show explicit one-way banner for IR
        if (activeDevice.protocol == ProtocolType.INFRARED) {
            item { OneWayIrNoticeBanner() }
        }

        // Route to specialized remote UI
        when {
            activeDevice.category == DeviceCategory.AC -> {
                item { AcRemotePanel(activeDevice, viewModel, settings.hapticsEnabled) }
            }
            activeDevice.protocol.transport == TransportType.BLUETOOTH -> {
                item { BluetoothRemotePanel(activeDevice, viewModel, state) }
            }
            activeDevice.protocol.transport == TransportType.SMART_HOME -> {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Home,
                        title = "${activeDevice.protocol.displayName} Control",
                        subtitle = "Manage entities, Home Assistant service calls, MQTT topics, and Matter status from the Smart Home dashboard.",
                        action = { Button(onClick = onOpenSmartHome) { Text("Open Smart Home Dashboard") } }
                    )
                }
            }
            else -> {
                item { TvAndIrRemotePanel(activeDevice, viewModel, settings.hapticsEnabled) }
            }
        }
    }
}

@Composable
private fun TvAndIrRemotePanel(
    device: Device,
    viewModel: Remote360ViewModel,
    haptics: Boolean
) {
    val caps = remember(device) { viewModel.capabilitiesFor(device) }
    var showTextDialog by remember { mutableStateOf(false) }
    var textToSend by remember { mutableStateOf("") }
    var showAppsDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top utility row: Power, Input, Mute, Keyboard
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TactileRemoteButton(
                onClick = { viewModel.sendCommand(device, RemoteCommand.PowerToggle) },
                enabled = DeviceCapability.POWER_TOGGLE in caps,
                hapticsEnabled = haptics,
                shape = CircleShape,
                containerColor = Remote360Colors.ErrorRed.copy(alpha = 0.2f),
                contentColor = Remote360Colors.ErrorRed,
                modifier = Modifier.size(58.dp)
            ) {
                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Power")
            }
            TactileRemoteButton(
                onClick = { viewModel.sendCommand(device, RemoteCommand.InputSource) },
                enabled = DeviceCapability.INPUT_SOURCE in caps,
                hapticsEnabled = haptics,
                shape = CircleShape,
                modifier = Modifier.size(58.dp)
            ) {
                Icon(Icons.Rounded.Input, contentDescription = "Input")
            }
            TactileRemoteButton(
                onClick = { viewModel.sendCommand(device, RemoteCommand.Mute) },
                enabled = DeviceCapability.MUTE in caps,
                hapticsEnabled = haptics,
                shape = CircleShape,
                modifier = Modifier.size(58.dp)
            ) {
                Icon(Icons.Rounded.VolumeOff, contentDescription = "Mute")
            }
            TactileRemoteButton(
                onClick = { showTextDialog = true },
                enabled = DeviceCapability.TEXT_INPUT in caps,
                hapticsEnabled = haptics,
                shape = CircleShape,
                modifier = Modifier.size(58.dp)
            ) {
                Icon(Icons.Rounded.Keyboard, contentDescription = "Keyboard")
            }
        }

        // D-Pad + Vol/Ch Rockers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RockerPill(
                label = "VOL",
                onPlus = { viewModel.sendCommand(device, RemoteCommand.VolumeUp) },
                onMinus = { viewModel.sendCommand(device, RemoteCommand.VolumeDown) },
                enabled = DeviceCapability.VOLUME_CONTROL in caps,
                hapticsEnabled = haptics
            )
            DPadControl(
                onUp = { viewModel.sendCommand(device, RemoteCommand.DpadUp) },
                onDown = { viewModel.sendCommand(device, RemoteCommand.DpadDown) },
                onLeft = { viewModel.sendCommand(device, RemoteCommand.DpadLeft) },
                onRight = { viewModel.sendCommand(device, RemoteCommand.DpadRight) },
                onOk = { viewModel.sendCommand(device, RemoteCommand.DpadOk) },
                enabled = DeviceCapability.DPAD_NAVIGATION in caps,
                hapticsEnabled = haptics
            )
            RockerPill(
                label = "CH",
                onPlus = { viewModel.sendCommand(device, RemoteCommand.ChannelUp) },
                onMinus = { viewModel.sendCommand(device, RemoteCommand.ChannelDown) },
                enabled = DeviceCapability.CHANNEL_CONTROL in caps,
                hapticsEnabled = haptics
            )
        }

        // Nav row: Back, Home, Menu, Apps
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NavPill(Modifier.weight(1f), "Back", Icons.Rounded.ArrowBack, DeviceCapability.BACK in caps, haptics) {
                viewModel.sendCommand(device, RemoteCommand.Back)
            }
            NavPill(Modifier.weight(1f), "Home", Icons.Rounded.Home, DeviceCapability.HOME in caps, haptics) {
                viewModel.sendCommand(device, RemoteCommand.Home)
            }
            NavPill(Modifier.weight(1f), "Menu", Icons.Rounded.Menu, DeviceCapability.MENU in caps, haptics) {
                viewModel.sendCommand(device, RemoteCommand.Menu)
            }
            NavPill(Modifier.weight(1f), "Apps", Icons.Rounded.Apps, DeviceCapability.APP_LAUNCH in caps, haptics) {
                showAppsDialog = true
            }
        }

        // Media transport controls
        if (DeviceCapability.MEDIA_PLAYBACK in caps) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.PreviousTrack) }) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
                    }
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.Rewind) }) {
                        Icon(Icons.Rounded.FastRewind, contentDescription = "Rewind")
                    }
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.PlayPause) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.Pause) }) {
                        Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                    }
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.Stop) }) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop")
                    }
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.FastForward) }) {
                        Icon(Icons.Rounded.FastForward, contentDescription = "Fast Forward")
                    }
                    IconButton(onClick = { viewModel.sendCommand(device, RemoteCommand.NextTrack) }) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
                    }
                }
            }
        }

        // Color keys when supported
        if (DeviceCapability.COLOR_BUTTONS in caps) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    RemoteColor.RED to Color(0xFFE53935),
                    RemoteColor.GREEN to Color(0xFF43A047),
                    RemoteColor.YELLOW to Color(0xFFFDD835),
                    RemoteColor.BLUE to Color(0xFF1E88E5)
                ).forEach { (rc, clr) ->
                    TactileRemoteButton(
                        onClick = { viewModel.sendCommand(device, RemoteCommand.ColorKey(rc)) },
                        hapticsEnabled = haptics,
                        containerColor = clr.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(clr, CircleShape)
                        )
                    }
                }
            }
        }
    }

    if (showTextDialog) {
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("Send Keyboard Input") },
            text = {
                OutlinedTextField(
                    value = textToSend,
                    onValueChange = { textToSend = it },
                    label = { Text("Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (textToSend.isNotEmpty()) {
                        viewModel.sendCommand(device, RemoteCommand.SendText(textToSend))
                        textToSend = ""
                    }
                    showTextDialog = false
                }) { Text("Send") }
            },
            dismissButton = { TextButton(onClick = { showTextDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAppsDialog) {
        val apps = when (device.protocol) {
            ProtocolType.ANDROID_TV_V2 -> listOf(
                "YouTube" to "https://www.youtube.com",
                "Netflix" to "https://www.netflix.com",
                "Prime Video" to "https://app.primevideo.com",
                "Spotify" to "spotify:"
            )
            ProtocolType.SAMSUNG_TIZEN -> listOf(
                "YouTube" to "111299001912",
                "Netflix" to "3201907018807",
                "Prime Video" to "3201910019365",
                "Spotify" to "3201606009684"
            )
            ProtocolType.LG_WEBOS -> listOf(
                "YouTube" to "youtube.leanback.v4",
                "Netflix" to "netflix",
                "Prime Video" to "amazon",
                "Spotify" to "spotify-beehive"
            )
            else -> listOf("YouTube" to "com.google.android.youtube.tv")
        }
        AlertDialog(
            onDismissRequest = { showAppsDialog = false },
            title = { Text("Launch Supported App") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    apps.forEach { (label, id) ->
                        OutlinedButton(
                            onClick = {
                                viewModel.sendCommand(device, RemoteCommand.LaunchApp(id, label))
                                showAppsDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAppsDialog = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun NavPill(
    modifier: Modifier,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    haptics: Boolean,
    onClick: () -> Unit
) {
    TactileRemoteButton(
        onClick = onClick,
        enabled = enabled,
        hapticsEnabled = haptics,
        modifier = modifier.height(54.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun AcRemotePanel(
    device: Device,
    viewModel: Remote360ViewModel,
    haptics: Boolean
) {
    val allAcStates by viewModel.acStates.collectAsState()
    val state = allAcStates[device.id] ?: AcState()

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(Icons.Rounded.AcUnit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                Text(
                    "${state.temperatureC}°C",
                    fontSize = 54.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "${state.mode.label} • Fan: ${state.fanSpeed.label}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    TactileRemoteButton(
                        onClick = { viewModel.updateAcState(device) { it.copy(temperatureC = (it.temperatureC - 1).coerceAtLeast(16)) } },
                        hapticsEnabled = haptics,
                        shape = CircleShape,
                        modifier = Modifier.size(62.dp)
                    ) { Text("−", fontSize = 28.sp) }
                    TactileRemoteButton(
                        onClick = { viewModel.sendCommand(device, RemoteCommand.AcPowerToggle) },
                        hapticsEnabled = haptics,
                        shape = CircleShape,
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White,
                        modifier = Modifier.size(62.dp)
                    ) { Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "AC Power") }
                    TactileRemoteButton(
                        onClick = { viewModel.updateAcState(device) { it.copy(temperatureC = (it.temperatureC + 1).coerceAtMost(30)) } },
                        hapticsEnabled = haptics,
                        shape = CircleShape,
                        modifier = Modifier.size(62.dp)
                    ) { Text("+", fontSize = 28.sp) }
                }
            }
        }

        Text("Mode", style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.Start))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            items(AcMode.entries) { mode ->
                FilterChip(
                    selected = state.mode == mode,
                    onClick = { viewModel.updateAcState(device) { it.copy(mode = mode) } },
                    label = { Text(mode.label) }
                )
            }
        }

        Text("Fan Speed", style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.Start))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            items(AcFanSpeed.entries) { fan ->
                FilterChip(
                    selected = state.fanSpeed == fan,
                    onClick = { viewModel.updateAcState(device) { it.copy(fanSpeed = fan) } },
                    label = { Text(fan.label) }
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { viewModel.updateAcState(device) { it.copy(swingVertical = !it.swingVertical) } },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.swingVertical) "Swing On" else "Swing")
            }
            OutlinedButton(
                onClick = { viewModel.sendCommand(device, RemoteCommand.RawIrKey("SWING", "Horizontal Swing")) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Air, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Airflow")
            }
        }
    }
}

@Composable
private fun BluetoothRemotePanel(
    device: Device,
    viewModel: Remote360ViewModel,
    state: ConnectionState
) {
    val services = viewModel.getBleServices(device.id)
    val battery = viewModel.getBleBattery(device.id)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("${device.protocol.displayName} Inspector", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "MAC: ${device.macAddress ?: "Unavailable"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (battery != null) {
                Text("Reported Battery: $battery%", style = MaterialTheme.typography.bodyMedium, color = Remote360Colors.SuccessGreen)
            }
            if (device.protocol == ProtocolType.BLUETOOTH_CLASSIC) {
                Text(
                    if (viewModel.isBtHidSupported) {
                        "BluetoothHidDevice API is supported on this Android version. OS-level HID pairing or SPP profile is required for remote commands."
                    } else {
                        "BluetoothHidDevice requires Android 9.0 (API 28)+. Only SPP is available on Android 8.0."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (services.isNotEmpty()) {
                Text("Discovered GATT Services (${services.size})", style = MaterialTheme.typography.labelLarge)
                services.forEach { svc ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(svc.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${svc.serviceUuid} • ${svc.characteristicUuids.size} char(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        if (state == ConnectionState.CONNECTED) viewModel.disconnectDevice(device)
                        else viewModel.connectDevice(device)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state == ConnectionState.CONNECTED) "Disconnect" else "Connect GATT/SPP")
                }
                OutlinedButton(
                    onClick = { viewModel.forgetDevice(device) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Remote360Colors.ErrorRed),
                    modifier = Modifier.weight(1f)
                ) { Text("Forget") }
            }
        }
    }
}
