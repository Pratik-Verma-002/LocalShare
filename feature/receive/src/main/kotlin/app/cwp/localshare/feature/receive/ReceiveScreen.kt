package app.cwp.localshare.feature.receive

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.files.FileIntents
import app.cwp.localshare.core.permissions.PermissionGroup
import app.cwp.localshare.core.permissions.PermissionManager
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.FileTypeBadge
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.PulsingRadarView
import app.cwp.localshare.core.ui.components.StatusPill
import app.cwp.localshare.core.ui.components.TransferSessionCard
import app.cwp.localshare.core.ui.components.rememberHapticTrigger
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun ReceiveScreen(
    permissionManager: PermissionManager,
    viewModel: ReceiveViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = rememberHapticTrigger(state.preferences.hapticFeedbackEnabled)
    var selectedConflictPolicy by remember { mutableStateOf(ConflictPolicy.RENAME) }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.setDestinationFolderUri(uri.toString())
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LaunchedEffect(Unit) {
        if (!permissionManager.isGranted(PermissionGroup.NOTIFICATIONS)) {
            val perms = permissionManager.requiredPermissions(PermissionGroup.NOTIFICATIONS)
            if (perms.isNotEmpty()) notifPermLauncher.launch(perms.toTypedArray())
        }
        viewModel.startReceiving()
    }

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
                Column {
                    Text("Receive Files", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Visible as ${state.preferences.deviceName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        haptic()
                        if (state.isReceiving) viewModel.stopReceiving() else viewModel.startReceiving()
                    }
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (state.isReceiving) "Stop" else "Start")
                }
            }
        }

        // QR Code & Discovery Beacon Card
        item {
            LiquidGlassCard(accentBorder = state.isReceiving) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = if (state.isReceiving) "TLS Receiver Ready" else "Paused",
                        color = if (state.isReceiving) LocalShareColors.SuccessGreen else LocalShareColors.WarningAmber
                    )
                    Text(
                        "${state.localIp ?: "No Wi-Fi IP"}:${state.port}",
                        style = MaterialTheme.typography.labelLarge,
                        color = LocalShareColors.CyanDeep
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (state.qrBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(172.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(10.dp)
                        ) {
                            Image(
                                bitmap = state.qrBitmap!!.asImageBitmap(),
                                contentDescription = "Connection QR Code",
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    } else {
                        PulsingRadarView(isActive = state.isReceiving, size = 140.dp)
                    }
                    Column(
                        modifier = Modifier.padding(start = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Pair via QR", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Expires in ${state.preferences.sessionExpirationMinutes} min.\nTLS encrypted.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { haptic(); viewModel.regenerateQr() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh QR")
                            }
                            IconButton(
                                enabled = state.pairingUri.isNotBlank(),
                                onClick = {
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, state.pairingUri)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share Pairing Info"))
                                }
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share QR link")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.WifiTethering, contentDescription = null, tint = LocalShareColors.CyanDeep)
                        Column {
                            Text("Local-Only Hotspot", style = MaterialTheme.typography.titleMedium)
                            val sub = when {
                                state.hotspotInfo.isActive -> "SSID: ${state.hotspotInfo.ssid} • Key: ${state.hotspotInfo.passphrase}"
                                state.hotspotInfo.error != null -> state.hotspotInfo.error!!
                                else -> "Share without a Wi-Fi router"
                            }
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = state.hotspotInfo.isActive, onCheckedChange = { viewModel.toggleHotspot() })
                }
            }
        }

        // Destination & Auto-Organize Controls
        item {
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Receiving Folder", style = MaterialTheme.typography.titleMedium)
                        Text(
                            state.preferences.defaultReceiveFolderUri ?: "Default: LocalShare/Received",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(onClick = { folderLauncher.launch(null) }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Change")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-organize into Photos/Videos/Docs", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.preferences.autoOrganizeReceived,
                        onCheckedChange = viewModel::toggleAutoOrganize
                    )
                }
            }
        }

        // Incoming Transfer Approval Requests (Explicit User Consent)
        if (state.incomingRequests.isNotEmpty()) {
            item {
                Text("Incoming Requests (${state.incomingRequests.size})", style = MaterialTheme.typography.titleLarge)
            }
            items(state.incomingRequests, key = { it.transferId }) { req ->
                LiquidGlassCard(accentBorder = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(req.sender.deviceName, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${req.sender.deviceModel} • ${req.files.size} file(s) • ${Formatters.formatBytes(req.totalBytes)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (req.isTrustedDevice) {
                            StatusPill(label = "Trusted", color = LocalShareColors.SuccessGreen)
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    req.files.take(5).forEach { file ->
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FileTypeBadge(fileName = file.name, mimeType = file.mimeType, size = 32.dp)
                            Text(file.relativePath, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Formatters.formatBytes(file.sizeBytes), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (req.files.size > 5) {
                        Text("+${req.files.size - 5} more files", style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { haptic(); viewModel.declineRequest(req.transferId) },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalShareColors.ErrorRed)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Decline")
                        }
                        Button(
                            onClick = { haptic(); viewModel.acceptRequest(req.transferId, selectedConflictPolicy) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Accept")
                        }
                    }
                }
            }
        }

        // Incoming Transfer Sessions
        item {
            Text("Incoming Transfers", style = MaterialTheme.typography.titleMedium)
        }
        if (state.receiveSessions.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.WifiTethering,
                    title = "Waiting for incoming files",
                    subtitle = "Ask the sender to select '${state.preferences.deviceName}' or scan the QR code above."
                )
            }
        } else {
            items(state.receiveSessions, key = { it.transferId }) { session ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferSessionCard(
                        session = session,
                        onPause = {},
                        onResume = {},
                        onCancel = { viewModel.cancelTransfer(session.transferId) },
                        onRetry = {}
                    )
                    if (session.status == TransferStatus.COMPLETED) {
                        val firstDone = session.files.firstOrNull { !it.destinationUri.isNullOrBlank() }
                        if (firstDone != null) {
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = {
                                    FileIntents.openFile(context, firstDone.destinationUri!!, firstDone.mimeType)
                                }) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Open ${firstDone.fileName}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
