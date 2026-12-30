package com.remote360.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.PairingResult
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.ui.Remote360ViewModel
import com.remote360.app.ui.components.ConnectionBadge
import com.remote360.app.ui.components.TransportPill
import com.remote360.app.ui.theme.Remote360Colors

@Composable
fun PairingScreen(
    device: Device,
    viewModel: Remote360ViewModel,
    onBack: () -> Unit,
    onPairedOpenRemote: () -> Unit
) {
    val pairingResult by viewModel.pairingResult.collectAsState()
    var pinInput by remember { mutableStateOf("") }
    var pskInput by remember { mutableStateOf("") }
    var tokenInput by remember { mutableStateOf("") }
    var useTls by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") }
                Column {
                    Text("Pair ${device.name}", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${device.protocol.displayName} • ${device.host ?: device.macAddress ?: "Local"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Encrypted Keystore Pairing", style = MaterialTheme.typography.titleMedium)
                    }
                    when (device.protocol) {
                        ProtocolType.ANDROID_TV_V2 -> {
                            Text(
                                "Tap 'Request PIN' to trigger the 6-character hexadecimal pairing code on your TV screen via mutual TLS (port 6467). The TV certificate fingerprint will be pinned for future connections.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { viewModel.pairDevice(device, useTls = true) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("1. Request Pairing PIN on TV") }
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { pinInput = it.uppercase().take(6) },
                                label = { Text("6-char Hex PIN from TV") },
                                placeholder = { Text("A1B2C3") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                onClick = { viewModel.pairDevice(device, pinCode = pinInput, useTls = true) },
                                enabled = pinInput.length == 6,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("2. Verify PIN & Pin Certificate") }
                        }

                        ProtocolType.SAMSUNG_TIZEN -> {
                            Text(
                                "Tap Pair to open a WSS connection on port 8002. Press 'Allow' on your Samsung TV screen when prompted. The issued pairing token will be encrypted in Android Keystore.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                label = { Text("Existing Token (optional)") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                onClick = { viewModel.pairDevice(device, token = tokenInput.takeIf { it.isNotBlank() }, useTls = true) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Pair with Samsung TV") }
                        }

                        ProtocolType.LG_WEBOS -> {
                            Text(
                                "Accept the pairing prompt on your LG webOS TV. Your client-key will be stored encrypted in Android Keystore.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Use TLS (WSS port 3001)", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = useTls, onCheckedChange = { useTls = it })
                            }
                            Button(
                                onClick = { viewModel.pairDevice(device, useTls = useTls) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Send LG Pairing Request") }
                        }

                        ProtocolType.SONY_BRAVIA -> {
                            Text(
                                "On your Sony Bravia TV, open Settings → Network → Home Network → IP Control → Authentication, enable Pre-Shared Key, and enter the same PSK below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = pskInput,
                                onValueChange = { pskInput = it },
                                label = { Text("Pre-Shared Key (PSK)") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                onClick = { viewModel.pairDevice(device, preSharedKey = pskInput, useTls = useTls) },
                                enabled = pskInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Verify & Save PSK") }
                        }

                        ProtocolType.HOME_ASSISTANT -> {
                            Text(
                                "Paste a Home Assistant Long-Lived Access Token from your profile page. Tokens are encrypted with AES-256-GCM in Android Keystore.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                label = { Text("Long-Lived Access Token") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Button(
                                onClick = { viewModel.pairDevice(device, token = tokenInput, useTls = true) },
                                enabled = tokenInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Verify Home Assistant API") }
                        }

                        ProtocolType.MQTT -> {
                            Text(
                                "Optionally provide broker credentials as username:password. TLS (port 8883) uses strict system certificate validation.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = tokenInput,
                                onValueChange = { tokenInput = it },
                                label = { Text("username:password (optional)") },
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Require TLS (recommended)", style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = useTls, onCheckedChange = { useTls = it })
                            }
                            Button(
                                onClick = { viewModel.pairDevice(device, token = tokenInput.takeIf { it.isNotBlank() }, useTls = useTls) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Connect MQTT Broker") }
                        }

                        else -> {
                            Text(
                                "Tap below to check runtime compatibility and connect using ${device.protocol.displayName}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { viewModel.pairDevice(device) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Pair / Connect") }
                        }
                    }
                }
            }
        }

        pairingResult?.let { result ->
            item {
                val (msg, accent) = when (result) {
                    is PairingResult.Success -> result.summary to Remote360Colors.SuccessGreen
                    is PairingResult.AwaitingPin -> result.prompt to MaterialTheme.colorScheme.primary
                    is PairingResult.AwaitingDeviceConfirmation -> result.prompt to Remote360Colors.WarningAmber
                    is PairingResult.Unsupported -> result.reason to Remote360Colors.ErrorRed
                    is PairingResult.Failed -> result.reason to Remote360Colors.ErrorRed
                }
                Surface(
                    color = accent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        if (result is PairingResult.Success) {
                            Button(onClick = onPairedOpenRemote, modifier = Modifier.fillMaxWidth()) {
                                Text("Open Remote")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeviceDetailsScreen(
    device: Device,
    viewModel: Remote360ViewModel,
    onBack: () -> Unit,
    onOpenPair: () -> Unit,
    onOpenRemote: () -> Unit
) {
    val connStates by viewModel.connectionStates.collectAsState()
    val history by viewModel.history.collectAsState()
    val state = connStates[device.id] ?: if (device.protocol == ProtocolType.INFRARED) ConnectionState.ONE_WAY_READY else ConnectionState.DISCONNECTED
    val caps = viewModel.capabilitiesFor(device)
    val deviceHistory = history.filter { it.deviceId == device.id }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, contentDescription = "Back") }
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.headlineSmall)
                    Text("${device.manufacturer} • ${device.model}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ConnectionBadge(state)
                        TransportPill(device.protocol.transport)
                    }
                    InfoRow("Protocol", device.protocol.displayName)
                    InfoRow("Room", device.room)
                    device.host?.let { InfoRow("Host", it + (device.port?.let { p -> ":$p" } ?: "")) }
                    device.macAddress?.let { InfoRow("MAC", it) }
                    device.irProfileId?.let { InfoRow("IR Profile", it) }
                    InfoRow("Paired", if (device.isPaired) "Yes (Keystore Ref)" else "Not paired")
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onOpenRemote, modifier = Modifier.weight(1f)) { Text("Open Remote") }
                        if (device.protocol.requiresPairing) {
                            OutlinedButton(onClick = onOpenPair, modifier = Modifier.weight(1f)) { Text("Pair") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { if (state == ConnectionState.CONNECTED) viewModel.disconnectDevice(device) else viewModel.connectDevice(device) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (state == ConnectionState.CONNECTED) "Disconnect" else "Connect")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.forgetDevice(device)
                                onBack()
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Remote360Colors.ErrorRed),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                            Text("Forget")
                        }
                    }
                }
            }
        }
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Detected Capabilities (${caps.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    if (caps.isEmpty()) {
                        Text(
                            "No verified capabilities available for this device/protocol.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            caps.forEach { cap ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        cap.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (deviceHistory.isNotEmpty()) {
            item { Text("Command History", style = MaterialTheme.typography.titleMedium) }
            items(deviceHistory.take(15), key = { it.id }) { h ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(h.commandName, style = MaterialTheme.typography.bodyMedium)
                            Text(h.resultDetail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (!h.success) "Failed" else if (h.isOneWayUnconfirmed) "IR Sent" else "OK",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (!h.success) Remote360Colors.ErrorRed else if (h.isOneWayUnconfirmed) Remote360Colors.WarningAmber else Remote360Colors.SuccessGreen
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
