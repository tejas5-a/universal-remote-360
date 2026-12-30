package com.remote360.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.HomeMax
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.remote360.app.domain.model.ConnectionState
import com.remote360.app.domain.model.DeviceCategory
import com.remote360.app.domain.model.TransportType
import com.remote360.app.ui.theme.Remote360Colors

fun iconForCategory(category: DeviceCategory): ImageVector = when (category) {
    DeviceCategory.TV, DeviceCategory.ANDROID_TV, DeviceCategory.ONEPLUS_TV -> Icons.Rounded.Tv
    DeviceCategory.AC -> Icons.Rounded.AcUnit
    DeviceCategory.PROJECTOR -> Icons.Rounded.Videocam
    DeviceCategory.SOUNDBAR, DeviceCategory.MEDIA_DEVICE -> Icons.Rounded.Speaker
    DeviceCategory.BLUETOOTH_PERIPHERAL -> Icons.Rounded.Bluetooth
    DeviceCategory.SMART_LIGHT, DeviceCategory.SMART_SWITCH, DeviceCategory.SMART_SENSOR -> Icons.Rounded.HomeMax
    DeviceCategory.SET_TOP_BOX -> Icons.Rounded.CastConnected
    DeviceCategory.IR_HUB -> Icons.Rounded.Wifi
    DeviceCategory.GENERIC_APPLIANCE -> Icons.Rounded.SettingsRemote
}

fun iconForTransport(transport: TransportType): ImageVector = when (transport) {
    TransportType.WIFI -> Icons.Rounded.Wifi
    TransportType.BLUETOOTH -> Icons.Rounded.Bluetooth
    TransportType.INFRARED -> Icons.Rounded.SettingsRemote
    TransportType.SMART_HOME -> Icons.Rounded.HomeMax
}

@Composable
fun ConnectionBadge(state: ConnectionState, modifier: Modifier = Modifier) {
    val (label, color) = when (state) {
        ConnectionState.CONNECTED -> "Connected" to Remote360Colors.SuccessGreen
        ConnectionState.ONE_WAY_READY -> "IR Ready" to Remote360Colors.WarningAmber
        ConnectionState.CONNECTING, ConnectionState.RECONNECTING -> "Connecting…" to MaterialTheme.colorScheme.primary
        ConnectionState.PAIRING_IN_PROGRESS -> "Pairing…" to MaterialTheme.colorScheme.primary
        ConnectionState.PAIRING_REQUIRED -> "Pair Required" to Remote360Colors.WarningAmber
        ConnectionState.UNSUPPORTED -> "Unsupported" to Remote360Colors.ErrorRed
        ConnectionState.ERROR -> "Error" to Remote360Colors.ErrorRed
        ConnectionState.DISCONNECTED -> "Offline" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun TransportPill(transport: TransportType) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = iconForTransport(transport),
                contentDescription = transport.displayName,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = transport.displayName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun OneWayIrNoticeBanner(
    modifier: Modifier = Modifier,
    text: String = "Infrared is one-way. Sending a signal does not confirm the appliance received it or changed state."
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Remote360Colors.WarningAmber.copy(alpha = 0.12f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, Remote360Colors.WarningAmber.copy(alpha = 0.32f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Info,
                contentDescription = null,
                tint = Remote360Colors.WarningAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun TactileRemoteButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(20.dp),
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "btnScale"
    )
    val haptics = LocalHapticFeedback.current

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled
            ) {
                if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = 0.4f),
        shape = shape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
fun DPadControl(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(224.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.size(210.dp)
        ) {
            TactileRemoteButton(
                onClick = onUp,
                enabled = enabled,
                hapticsEnabled = hapticsEnabled,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(58.dp)
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Up", modifier = Modifier.size(30.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TactileRemoteButton(
                    onClick = onLeft,
                    enabled = enabled,
                    hapticsEnabled = hapticsEnabled,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(58.dp)
                ) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Left", modifier = Modifier.size(30.dp))
                }
                TactileRemoteButton(
                    onClick = onOk,
                    enabled = enabled,
                    hapticsEnabled = hapticsEnabled,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    modifier = Modifier.size(76.dp)
                ) {
                    Text("OK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                TactileRemoteButton(
                    onClick = onRight,
                    enabled = enabled,
                    hapticsEnabled = hapticsEnabled,
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(58.dp)
                ) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Right", modifier = Modifier.size(30.dp))
                }
            }
            TactileRemoteButton(
                onClick = onDown,
                enabled = enabled,
                hapticsEnabled = hapticsEnabled,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(58.dp)
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Down", modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
fun RockerPill(
    label: String,
    onPlus: () -> Unit,
    onMinus: () -> Unit,
    enabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.width(74.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(36.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TactileRemoteButton(
                onClick = onPlus,
                enabled = enabled,
                hapticsEnabled = hapticsEnabled,
                shape = CircleShape,
                modifier = Modifier.size(50.dp)
            ) {
                Text("+", style = MaterialTheme.typography.headlineSmall)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            TactileRemoteButton(
                onClick = onMinus,
                enabled = enabled,
                hapticsEnabled = hapticsEnabled,
                shape = CircleShape,
                modifier = Modifier.size(50.dp)
            ) {
                Text("−", style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null) {
                Spacer(Modifier.height(16.dp))
                action()
            }
        }
    }
}
