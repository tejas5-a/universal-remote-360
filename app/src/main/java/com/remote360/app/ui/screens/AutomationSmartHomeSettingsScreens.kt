package com.remote360.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.HomeMax
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.remote360.app.domain.model.AutomationStep
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.model.ThemeMode
import com.remote360.app.ui.Remote360ViewModel
import com.remote360.app.ui.components.EmptyStateCard
import com.remote360.app.ui.theme.Remote360Colors
import java.util.UUID

@Composable
fun AutomationScreen(viewModel: Remote360ViewModel) {
    val automations by viewModel.automations.collectAsState()
    val devices by viewModel.devices.collectAsState()
    var showBuilder by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Automation", style = MaterialTheme.typography.headlineMedium)
                    Text("Multi-step local routines", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(onClick = { showBuilder = true }) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        if (automations.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Bolt,
                    title = "No automation sequences yet",
                    subtitle = "Create a routine like 'Movie Night' or 'All Off' that dispatches real commands sequentially across your paired devices.",
                    action = { Button(onClick = { showBuilder = true }) { Text("Create Sequence") } }
                )
            }
        } else {
            items(automations, key = { it.id }) { seq ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(seq.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    seq.description.ifBlank { "${seq.steps.size} step(s)" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.runAutomation(seq) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Run", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { viewModel.deleteAutomation(seq.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = Remote360Colors.ErrorRed)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBuilder) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBuilder = false },
            title = { Text("New Automation Sequence") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, placeholder = { Text("Movie Night") })
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                    Text(
                        if (devices.isEmpty()) "Tip: Add devices first so power/mute steps can be attached."
                        else "Will attach Power Toggle steps for up to 3 saved devices (${devices.take(3).joinToString { it.name }}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val steps = devices.take(3).map { d ->
                        AutomationStep(
                            id = UUID.randomUUID().toString(),
                            deviceId = d.id,
                            deviceName = d.name,
                            command = RemoteCommand.PowerToggle,
                            delayAfterMs = 500L
                        )
                    }
                    viewModel.saveAutomation(name, desc, steps)
                    showBuilder = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showBuilder = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun SmartHomeScreen(
    viewModel: Remote360ViewModel,
    onOpenPair: (com.remote360.app.domain.model.Device) -> Unit
) {
    val entities by viewModel.smartHomeEntities.collectAsState()
    val devices by viewModel.devices.collectAsState()
    val haDevices = devices.filter { it.protocol == ProtocolType.HOME_ASSISTANT }
    val mqttDevices = devices.filter { it.protocol == ProtocolType.MQTT }

    var haUrl by remember { mutableStateOf("") }
    var mqttHost by remember { mutableStateOf("") }
    var mqttTopic by remember { mutableStateOf("home/livingroom/tv/power") }
    var mqttPayload by remember { mutableStateOf("TOGGLE") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Smart Home", style = MaterialTheme.typography.headlineMedium)
                Text("Local-first Home Assistant, MQTT & Matter", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Matter honest status card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.HomeMax, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Matter Status", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        if (viewModel.isMatterSdkAvailable) {
                            "Google Play Services Matter SDK detected on device."
                        } else {
                            "Matter direct commissioning SDK is not bundled in this build. Bridge Matter devices via Home Assistant or MQTT for immediate local control."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Home Assistant card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Home Assistant (Local REST)", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = haUrl,
                        onValueChange = { haUrl = it },
                        label = { Text("Instance URL") },
                        placeholder = { Text("http://192.168.1.50:8123") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            viewModel.addManualDevice(
                                name = "Home Assistant",
                                hostOrUrl = haUrl,
                                port = null,
                                protocol = ProtocolType.HOME_ASSISTANT,
                                category = DeviceCategory.SMART_SWITCH
                            ) { saved -> onOpenPair(saved) }
                        },
                        enabled = haUrl.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add & Authenticate Home Assistant") }
                    if (haDevices.isNotEmpty()) {
                        haDevices.forEach { d ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(d.host ?: d.name, style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { viewModel.connectDevice(d) }) { Text("Refresh Entities") }
                            }
                        }
                    }
                }
            }
        }

        if (entities.isNotEmpty()) {
            item { Text("Home Assistant Entities (${entities.size})", style = MaterialTheme.typography.titleMedium) }
            items(entities.take(20), key = { it.entityId }) { entity ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entity.friendlyName, style = MaterialTheme.typography.bodyMedium)
                            Text("${entity.entityId} • ${entity.state}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        haDevices.firstOrNull()?.let { haDev ->
                            OutlinedButton(onClick = {
                                viewModel.sendCommand(
                                    haDev,
                                    RemoteCommand.SmartServiceCall(
                                        domain = entity.domain,
                                        service = "toggle",
                                        entityId = entity.entityId
                                    )
                                )
                            }) { Text("Toggle") }
                        }
                    }
                }
            }
        }

        // MQTT card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("MQTT 3.1.1 Broker", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = mqttHost,
                        onValueChange = { mqttHost = it },
                        label = { Text("Broker Host") },
                        placeholder = { Text("192.168.1.55") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = {
                            viewModel.addManualDevice(
                                name = "MQTT Broker",
                                hostOrUrl = mqttHost,
                                port = 8883,
                                protocol = ProtocolType.MQTT,
                                category = DeviceCategory.SMART_SWITCH
                            ) { saved -> onOpenPair(saved) }
                        },
                        enabled = mqttHost.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add & Connect MQTT Broker") }

                    mqttDevices.firstOrNull()?.let { broker ->
                        Spacer(Modifier.height(4.dp))
                        OutlinedTextField(value = mqttTopic, onValueChange = { mqttTopic = it }, label = { Text("Topic") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = mqttPayload, onValueChange = { mqttPayload = it }, label = { Text("Payload") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedButton(
                            onClick = { viewModel.sendCommand(broker, RemoteCommand.MqttPublish(mqttTopic, mqttPayload)) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Publish to ${broker.host}") }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(viewModel: Remote360ViewModel) {
    val settings by viewModel.settings.collectAsState()
    val irStatus by viewModel.irHardwareStatus.collectAsState()
    var irHubText by remember(settings.irHubBaseUrl) { mutableStateOf(settings.irHubBaseUrl) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
                Text("360 — Universal Remote Control v1.0.0", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.updateTheme(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Remote & Connectivity", style = MaterialTheme.typography.titleMedium)
                    SettingToggle("Haptic button feedback", settings.hapticsEnabled) { v ->
                        viewModel.updateSettings { it.copy(hapticsEnabled = v) }
                    }
                    SettingToggle("Auto-reconnect Wi-Fi devices", settings.autoReconnect) { v ->
                        viewModel.updateSettings { it.copy(autoReconnect = v) }
                    }
                }
            }
        }

        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Security & Privacy", style = MaterialTheme.typography.titleMedium)
                    }
                    SettingToggle("Require TLS when supported", settings.requireTlsWhenSupported) { v ->
                        viewModel.updateSettings { it.copy(requireTlsWhenSupported = v) }
                    }
                    SettingToggle("Allow local LAN HTTP/WS fallback", settings.allowLocalHttpFallback) { v ->
                        viewModel.updateSettings { it.copy(allowLocalHttpFallback = v) }
                    }
                    SettingToggle("Redact credentials in logs", settings.redactedDiagnosticsLogging) { v ->
                        viewModel.updateSettings { it.copy(redactedDiagnosticsLogging = v) }
                    }
                    Text(
                        "Pairing credentials are encrypted with Android Keystore (AES-256-GCM). Certificate validation is never disabled globally. Cloud backups are excluded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Infrared Hardware & Hub", style = MaterialTheme.typography.titleMedium)
                    Text(irStatus.statusMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = irHubText,
                        onValueChange = { irHubText = it },
                        label = { Text("Default Wi-Fi IR Hub URL") },
                        placeholder = { Text("http://192.168.1.90") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.updateSettings { it.copy(irHubBaseUrl = irHubText.trim()) } },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save IR Hub URL") }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = { viewModel.clearHistory() },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Clear Command History") }
        }
    }
}

@Composable
private fun SettingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
