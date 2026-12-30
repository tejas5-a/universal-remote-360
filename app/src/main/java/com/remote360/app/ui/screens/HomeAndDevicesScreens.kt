package com.remote360.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HomeMax
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.remote360.app.domain.manager.PermissionHelper
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.Device
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.DiscoveredDevice
import com.remote360.app.domain.model.ProtocolType
import com.remote360.app.domain.model.RemoteCommand
import com.remote360.app.domain.model.TransportType
import com.remote360.app.ui.Remote360ViewModel
import com.remote360.app.ui.components.ConnectionBadge
import com.remote360.app.ui.components.EmptyStateCard
import com.remote360.app.ui.components.OneWayIrNoticeBanner
import com.remote360.app.ui.components.TransportPill
import com.remote360.app.ui.components.iconForCategory
import com.remote360.app.ui.theme.Remote360Colors

@Composable
fun HomeScreen(
    viewModel: Remote360ViewModel,
    onOpenDiscovery: () -> Unit,
    onOpenRemote: (Device) -> Unit,
    onOpenDetails: (Device) -> Unit,
    onOpenSmartHome: () -> Unit,
    onOpenDevices: () -> Unit
) {
    val devices by viewModel.devices.collectAsState()
    val connStates by viewModel.connectionStates.collectAsState()
    val irStatus by viewModel.irHardwareStatus.collectAsState()
    val history by viewModel.history.collectAsState()
    val favorites = devices.filter { it.isFavorite }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "360 REMOTE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Universal Control",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable { onOpenDiscovery() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add Device", tint = Color.White)
                    }
                }
            }
        }

        // Hero status card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Remote360Colors.OrangeAccent.copy(alpha = 0.22f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "${devices.size} Saved Device${if (devices.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val connectedCount = connStates.values.count { it == ConnectionState.CONNECTED }
                                Text(
                                    "$connectedCount connected live • IR blaster ${if (irStatus.hasBuiltInBlaster) "ready" else "absent"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                Icons.Rounded.SettingsRemote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onOpenDiscovery,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Discover")
                            }
                            OutlinedButton(
                                onClick = onOpenSmartHome,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.HomeMax, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Smart Home")
                            }
                        }
                    }
                }
            }
        }

        // Quick transport tiles
        item {
            Text(
                "Transports & Hubs",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TransportQuickTile(
                    icon = Icons.Rounded.Wifi,
                    label = "Wi-Fi TVs",
                    subtitle = "${devices.count { it.protocol.transport == TransportType.WIFI }} saved",
                    modifier = Modifier.weight(1f),
                    onClick = onOpenDiscovery
                )
                TransportQuickTile(
                    icon = Icons.Rounded.Bluetooth,
                    label = "Bluetooth",
                    subtitle = if (viewModel.isBluetoothAvailable) "Ready" else "Off/N/A",
                    modifier = Modifier.weight(1f),
                    onClick = onOpenDiscovery
                )
                TransportQuickTile(
                    icon = Icons.Rounded.AcUnit,
                    label = "Infrared",
                    subtitle = if (irStatus.hasBuiltInBlaster) "Blaster" else "Wi-Fi Hub",
                    modifier = Modifier.weight(1f),
                    onClick = onOpenDiscovery
                )
            }
        }

        if (favorites.isNotEmpty()) {
            item {
                Text(
                    "Favorites",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(favorites, key = { it.id }) { dev ->
                        FavoriteDeviceChip(
                            device = dev,
                            state = connStates[dev.id] ?: ConnectionState.DISCONNECTED,
                            onClick = { onOpenRemote(dev) },
                            onPower = { viewModel.sendCommand(dev, RemoteCommand.PowerToggle) }
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Your Devices",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (devices.isNotEmpty()) {
                    TextButton(onClick = onOpenDevices) { Text("View all") }
                }
            }
        }

        if (devices.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Tv,
                    title = "No devices paired yet",
                    subtitle = "Scan your local Wi-Fi network for Android TV, Google TV, OnePlus TV, Samsung, LG, Sony Bravia, add a Bluetooth device, or pick an IR profile.",
                    action = {
                        Button(onClick = onOpenDiscovery) {
                            Text("Start Device Discovery")
                        }
                    }
                )
            }
        } else {
            items(devices.take(5), key = { it.id }) { dev ->
                DeviceListCard(
                    device = dev,
                    state = connStates[dev.id] ?: if (dev.protocol == ProtocolType.INFRARED) ConnectionState.ONE_WAY_READY else ConnectionState.DISCONNECTED,
                    onClick = { onOpenRemote(dev) },
                    onDetailsClick = { onOpenDetails(dev) },
                    onFavoriteToggle = { viewModel.toggleFavorite(dev) }
                )
            }
        }

        if (history.isNotEmpty()) {
            item {
                Text(
                    "Recent Activity",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(history.take(5), key = { it.id }) { entry ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${entry.deviceName} • ${entry.commandName}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                entry.resultDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = when {
                                !entry.success -> Remote360Colors.ErrorRed
                                entry.isOneWayUnconfirmed -> Remote360Colors.WarningAmber
                                else -> Remote360Colors.SuccessGreen
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TransportQuickTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(10.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun FavoriteDeviceChip(
    device: Device,
    state: ConnectionState,
    onClick: () -> Unit,
    onPower: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(iconForCategory(device.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                IconButton(onClick = onPower, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Power", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(device.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            ConnectionBadge(state = state)
        }
    }
}

@Composable
fun DeviceListCard(
    device: Device,
    state: ConnectionState,
    onClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onFavoriteToggle: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(iconForCategory(device.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${device.protocol.displayName} • ${device.room}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ConnectionBadge(state)
                    TransportPill(device.protocol.transport)
                }
            }
            IconButton(onClick = onFavoriteToggle) {
                Icon(
                    if (device.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorite",
                    tint = if (device.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDetailsClick) {
                Icon(Icons.Rounded.ChevronRight, contentDescription = "Details", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun DevicesScreen(
    viewModel: Remote360ViewModel,
    onOpenDiscovery: () -> Unit,
    onOpenRemote: (Device) -> Unit,
    onOpenDetails: (Device) -> Unit
) {
    val devices by viewModel.devices.collectAsState()
    val connStates by viewModel.connectionStates.collectAsState()
    var filter by remember { mutableStateOf<TransportType?>(null) }
    val filtered = if (filter == null) devices else devices.filter { it.protocol.transport == filter }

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
                Text("Devices", style = MaterialTheme.typography.headlineMedium)
                Button(onClick = onOpenDiscovery) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add")
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filter == null,
                        onClick = { filter = null },
                        label = { Text("All (${devices.size})") }
                    )
                }
                items(TransportType.entries) { transport ->
                    FilterChip(
                        selected = filter == transport,
                        onClick = { filter = if (filter == transport) null else transport },
                        label = { Text(transport.displayName) }
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Search,
                    title = "No matching devices",
                    subtitle = "Tap Add to scan your Wi-Fi network, search Bluetooth devices, or configure an IR appliance profile.",
                    action = { Button(onClick = onOpenDiscovery) { Text("Discover Devices") } }
                )
            }
        } else {
            items(filtered, key = { it.id }) { dev ->
                DeviceListCard(
                    device = dev,
                    state = connStates[dev.id] ?: if (dev.protocol == ProtocolType.INFRARED) ConnectionState.ONE_WAY_READY else ConnectionState.DISCONNECTED,
                    onClick = { onOpenRemote(dev) },
                    onDetailsClick = { onOpenDetails(dev) },
                    onFavoriteToggle = { viewModel.toggleFavorite(dev) }
                )
            }
        }
    }
}

@Composable
fun DiscoveryScreen(
    viewModel: Remote360ViewModel,
    onBack: () -> Unit,
    onPairDevice: (Device) -> Unit
) {
    val context = LocalContext.current
    val discovered by viewModel.discoveredDevices.collectAsState()
    val isScanning by viewModel.isScanning.collectAsState()
    val irProfiles by viewModel.irProfiles.collectAsState()
    val irStatus by viewModel.irHardwareStatus.collectAsState()
    val settings by viewModel.settings.collectAsState()

    var mode by remember { mutableStateOf("SCAN") } // SCAN, MANUAL, IR
    var manualName by remember { mutableStateOf("") }
    var manualHost by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("") }
    var manualProtocol by remember { mutableStateOf(ProtocolType.ANDROID_TV_V2) }
    var manualCategory by remember { mutableStateOf(DeviceCategory.ANDROID_TV) }
    var irHubUrl by remember { mutableStateOf(settings.irHubBaseUrl) }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        viewModel.startDiscovery(includeWifi = true, includeBluetooth = PermissionHelper.hasBluetoothPermissions(context))
    }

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
                    Text("Add Device", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Local network only • No fake devices",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onBack) { Text("Done") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == "SCAN", onClick = { mode = "SCAN" }, label = { Text("Auto Scan") })
                FilterChip(selected = mode == "MANUAL", onClick = { mode = "MANUAL" }, label = { Text("Manual IP") })
                FilterChip(selected = mode == "IR", onClick = { mode = "IR" }, label = { Text("IR Profile") })
            }
        }

        when (mode) {
            "SCAN" -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (PermissionHelper.hasBluetoothPermissions(context)) {
                                    viewModel.startDiscovery(includeWifi = true, includeBluetooth = true)
                                } else {
                                    btPermissionLauncher.launch(PermissionHelper.bluetoothPermissions().toTypedArray())
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isScanning) "Scanning…" else "Scan Wi-Fi + BT")
                        }
                        if (isScanning) {
                            OutlinedButton(onClick = { viewModel.stopDiscovery() }) { Text("Stop") }
                        }
                    }
                }
                if (isScanning) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Searching mDNS, SSDP, BLE, and bonded Bluetooth devices…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (discovered.isEmpty() && !isScanning) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Wifi,
                            title = "Ready to discover real devices",
                            subtitle = "Ensure your phone and smart TV are on the same local Wi-Fi network. If discovery is blocked by router isolation, use Manual IP entry."
                        )
                    }
                }
                items(discovered, key = { it.discoveryId }) { found ->
                    DiscoveredDeviceCard(
                        item = found,
                        onAdd = {
                            viewModel.addDiscoveredDevice(found) { saved ->
                                if (saved.protocol.requiresPairing) onPairDevice(saved)
                            }
                        }
                    )
                }
            }

            "MANUAL" -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Manual Device Entry", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = manualName,
                                onValueChange = { manualName = it },
                                label = { Text("Device Name") },
                                placeholder = { Text("Living Room TV") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = manualHost,
                                onValueChange = { manualHost = it },
                                label = { Text("Local IP / URL") },
                                placeholder = { Text("192.168.1.45") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = manualPort,
                                onValueChange = { manualPort = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Port (optional)") },
                                placeholder = { Text("6466 / 8002 / 3001 / 80") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            Text("Protocol", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(ProtocolType.entries.filter { it != ProtocolType.INFRARED }) { proto ->
                                    FilterChip(
                                        selected = manualProtocol == proto,
                                        onClick = {
                                            manualProtocol = proto
                                            manualCategory = when (proto) {
                                                ProtocolType.ANDROID_TV_V2 -> DeviceCategory.ANDROID_TV
                                                ProtocolType.SAMSUNG_TIZEN, ProtocolType.LG_WEBOS, ProtocolType.SONY_BRAVIA -> DeviceCategory.TV
                                                ProtocolType.BLUETOOTH_BLE, ProtocolType.BLUETOOTH_CLASSIC -> DeviceCategory.BLUETOOTH_PERIPHERAL
                                                else -> DeviceCategory.SMART_SWITCH
                                            }
                                        },
                                        label = { Text(proto.displayName) }
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    viewModel.addManualDevice(
                                        name = manualName,
                                        hostOrUrl = manualHost,
                                        port = manualPort.toIntOrNull(),
                                        protocol = manualProtocol,
                                        category = manualCategory
                                    ) { saved ->
                                        onPairDevice(saved)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add & Continue to Pairing")
                            }
                        }
                    }
                }
            }

            "IR" -> {
                item {
                    OneWayIrNoticeBanner(
                        text = irStatus.statusMessage + " IR is strictly one-way and never confirms appliance state."
                    )
                }
                item {
                    OutlinedTextField(
                        value = irHubUrl,
                        onValueChange = { irHubUrl = it },
                        label = { Text("Optional Local Wi-Fi IR Hub URL") },
                        placeholder = { Text("http://192.168.1.90") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                items(irProfiles, key = { it.id }) { profile ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                viewModel.addIrDevice(
                                    name = "${profile.manufacturer} ${profile.category.displayName}",
                                    profile = profile,
                                    room = "Living Room",
                                    hubHost = irHubUrl.takeIf { it.isNotBlank() }
                                ) { onBack() }
                            },
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(iconForCategory(profile.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${profile.manufacturer} — ${profile.modelSeries}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${profile.category.displayName} • ${profile.protocol.label} (${profile.frequencyHz / 1000} kHz) • ${profile.signals.size} keys",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Rounded.Add, contentDescription = "Add IR Profile", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveredDeviceCard(item: DiscoveredDevice, onAdd: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(iconForCategory(item.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${item.protocol.displayName} • ${item.host ?: item.macAddress ?: "Local"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = onAdd) { Text("Add") }
            }
            if (!item.notes.isNullOrBlank()) {
                Text(item.notes, style = MaterialTheme.typography.bodySmall, color = Remote360Colors.WarningAmber)
            }
        }
    }
}
