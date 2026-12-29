package app.cwp.localshare.feature.home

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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.FileTypeBadge
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.LocalShareLogo
import app.cwp.localshare.core.ui.components.StatusPill
import app.cwp.localshare.core.ui.components.TwoDeviceTransferIllustration
import app.cwp.localshare.core.ui.components.rememberHapticTrigger
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun HomeScreen(
    onNavigateSend: () -> Unit,
    onNavigateReceive: () -> Unit,
    onNavigateConnect: () -> Unit,
    onNavigateFiles: () -> Unit,
    onNavigateHistory: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateWebShare: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = rememberHapticTrigger(state.preferences.hapticFeedbackEnabled)
    val isTransferActive = state.activeSessions.any { it.status == TransferStatus.IN_PROGRESS }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LocalShareLogo(size = 44.dp)
                    Column {
                        Text("LocalShare", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "${state.preferences.deviceName} • by CWP",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { haptic(); viewModel.refreshStatus() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh status")
                    }
                    IconButton(onClick = { haptic(); onNavigateSettings() }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            }
        }

        // Connection Status + Animated Illustration
        item {
            val wifiConnected = state.diagnostics?.isWifiConnected == true
            val wifiLabel = when {
                state.diagnostics?.isLocalHotspotActive == true -> "Local Hotspot Active"
                wifiConnected -> state.diagnostics?.ssid ?: "Wi-Fi Connected"
                state.diagnostics?.isWifiEnabled == true -> "Wi-Fi Ready"
                else -> "Wi-Fi Off"
            }
            val ipText = state.diagnostics?.ipAddresses?.firstOrNull() ?: "No local IP"

            LiquidGlassCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = wifiLabel,
                        color = if (wifiConnected || state.diagnostics?.isLocalHotspotActive == true) {
                            LocalShareColors.SuccessGreen
                        } else LocalShareColors.WarningAmber,
                        icon = if (state.diagnostics?.isWifiEnabled == true) Icons.Rounded.Wifi else Icons.Rounded.WifiOff
                    )
                    StatusPill(
                        label = if (state.isReceiverActive) "Ready to Receive" else ipText,
                        color = if (state.isReceiverActive) LocalShareColors.CyanDeep else MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                TwoDeviceTransferIllustration(isActive = isTransferActive)
                Spacer(modifier = Modifier.height(12.dp))

                // Prominent Send & Receive Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { haptic(); onNavigateSend() },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalShareColors.ElectricBlue)
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("SEND", fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { haptic(); onNavigateReceive() },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalShareColors.Violet)
                    ) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("RECEIVE", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Quick Actions Grid
        item {
            Text("Quick Actions", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickActionTile(
                    icon = Icons.Rounded.QrCodeScanner,
                    label = "Connect",
                    accent = LocalShareColors.CyanDeep,
                    modifier = Modifier.weight(1f),
                    onClick = { haptic(); onNavigateConnect() }
                )
                QuickActionTile(
                    icon = Icons.Rounded.FolderOpen,
                    label = "Files",
                    accent = LocalShareColors.ElectricBlue,
                    modifier = Modifier.weight(1f),
                    onClick = { haptic(); onNavigateFiles() }
                )
                QuickActionTile(
                    icon = Icons.Rounded.History,
                    label = "History",
                    accent = LocalShareColors.Violet,
                    modifier = Modifier.weight(1f),
                    onClick = { haptic(); onNavigateHistory() }
                )
                QuickActionTile(
                    icon = Icons.Rounded.Language,
                    label = "Web Share",
                    accent = LocalShareColors.SuccessGreen,
                    modifier = Modifier.weight(1f),
                    onClick = { haptic(); onNavigateWebShare() }
                )
            }
        }

        // Nearby Devices Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Nearby Devices (${state.nearbyDevices.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { haptic(); viewModel.toggleDiscovery() }) {
                    Text(if (state.isDiscovering) "Stop Scan" else "Scan Nearby")
                }
            }
            if (state.nearbyDevices.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.Devices,
                    title = if (state.isDiscovering) "Scanning local Wi-Fi & Direct..." else "No nearby devices found yet",
                    subtitle = "Open LocalShare on another device on the same Wi-Fi, hotspot, or pair via QR.",
                    actionLabel = if (state.isDiscovering) "Open Devices & QR" else "Start Discovery",
                    onAction = {
                        if (state.isDiscovering) onNavigateConnect() else viewModel.toggleDiscovery()
                    }
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.nearbyDevices, key = { it.deviceId }) { dev ->
                        LiquidGlassCard(
                            modifier = Modifier.width(175.dp),
                            onClick = { haptic(); onNavigateConnect() }
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(LocalShareColors.ElectricBlue, LocalShareColors.Cyan)
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    dev.deviceName.take(1).uppercase(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(dev.deviceName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                dev.ipAddress ?: dev.connectionMethod.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Storage Card
        item {
            LiquidGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Device Storage", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${Formatters.formatBytes(state.storageInfo.availableBytes)} free of ${Formatters.formatBytes(state.storageInfo.totalBytes)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "Received: ${Formatters.formatBytes(state.storageInfo.receivedBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalShareColors.CyanDeep
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { state.storageInfo.usedFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    strokeCap = StrokeCap.Round
                )
            }
        }

        // Recent Transfers
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Recent Transfers", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onNavigateHistory) { Text("View All") }
            }
        }

        if (state.recentHistory.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.History,
                    title = "No transfers yet",
                    subtitle = "Your completed and recent local transfers will appear here."
                )
            }
        } else {
            items(state.recentHistory, key = { it.transferId }) { item ->
                LiquidGlassCard(onClick = onNavigateHistory) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FileTypeBadge(
                            fileName = item.folderRootName ?: "${item.fileCount} file(s)",
                            mimeType = "application/octet-stream"
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.folderRootName ?: "${item.fileCount} file(s) • ${item.peerDeviceName}",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.direction} • ${Formatters.formatBytes(item.totalBytes)} • ${Formatters.formatDateTime(item.createdAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        StatusPill(
                            label = item.status,
                            color = if (item.status == "COMPLETED") LocalShareColors.SuccessGreen else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    LiquidGlassCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent)
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}
