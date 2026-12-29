package app.cwp.localshare.feature.devices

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.database.entity.TrustedDeviceEntity
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.PulsingRadarView
import app.cwp.localshare.core.ui.components.StatusPill
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun DevicesScreen(
    viewModel: DevicesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var renameTarget by remember { mutableStateOf<TrustedDeviceEntity?>(null) }
    var nicknameInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Connect & Devices", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Nearby discovery & cryptographic trusted devices",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = viewModel::toggleDiscovery) {
                    Text(if (state.isDiscovering) "Stop" else "Scan")
                }
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            item {
                LiquidGlassCard(accentBorder = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.statusMessage!!, modifier = Modifier.weight(1f))
                        IconButton(onClick = viewModel::clearMessage) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }
        }

        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PulsingRadarView(isActive = state.isDiscovering, size = 96.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (state.isDiscovering) "Scanning Local Network..." else "Discovery Idle",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "NSD mDNS, UDP LAN beacon, Wi-Fi Direct, and local hotspot fallback.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            Text("Nearby Devices (${state.nearbyDevices.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (state.nearbyDevices.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Devices,
                    title = "No nearby devices detected",
                    subtitle = "Tap Scan while both devices are on the same Wi-Fi, hotspot, or within Wi-Fi Direct range.",
                    actionLabel = if (state.isDiscovering) null else "Start Scan",
                    onAction = if (state.isDiscovering) null else viewModel::toggleDiscovery
                )
            }
        } else {
            items(state.nearbyDevices, key = { it.deviceId }) { dev ->
                LiquidGlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.deviceName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${dev.deviceModel} • ${dev.ipAddress ?: dev.connectionMethod.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (dev.publicKeyFingerprint.isNotBlank()) {
                                Text(
                                    "Key FP: ${dev.publicKeyFingerprint.take(16)}...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LocalShareColors.CyanDeep
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { viewModel.connectDevice(dev) }) { Text("Connect") }
                            TextButton(onClick = { viewModel.trustDiscoveredDevice(dev) }) { Text("Trust") }
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text("Trusted Devices (${state.trustedDevices.size})", style = MaterialTheme.typography.titleMedium)
        }

        if (state.trustedDevices.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.VerifiedUser,
                    title = "No trusted devices saved",
                    subtitle = "Trust a device after verifying its cryptographic key fingerprint to optionally enable auto-accept."
                )
            }
        } else {
            items(state.trustedDevices, key = { it.deviceId }) { trusted ->
                LiquidGlassCard(accentBorder = trusted.autoAccept) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(trusted.nickname, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StatusPill(label = "Verified", color = LocalShareColors.SuccessGreen)
                            }
                            Text(
                                "${trusted.deviceModel} • Last seen ${Formatters.formatDateTime(trusted.lastConnectedAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "FP: ${trusted.publicKeyFingerprint.take(20)}...",
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalShareColors.CyanDeep
                            )
                        }
                        IconButton(onClick = {
                            renameTarget = trusted
                            nicknameInput = trusted.nickname
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Rename device")
                        }
                        IconButton(onClick = { viewModel.forgetTrustedDevice(trusted.deviceId) }) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Forget device", tint = LocalShareColors.ErrorRed)
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-accept transfers from this device", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = trusted.autoAccept,
                            onCheckedChange = { viewModel.setAutoAccept(trusted.deviceId, it) }
                        )
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Device Nickname") },
            text = {
                OutlinedTextField(value = nicknameInput, onValueChange = { nicknameInput = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameTrustedDevice(target.deviceId, nicknameInput)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }
}
