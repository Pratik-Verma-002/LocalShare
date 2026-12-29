package app.cwp.localshare.feature.send

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.model.FileCategory
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.files.FileIntents
import app.cwp.localshare.core.pairing.QrPairingManager
import app.cwp.localshare.core.permissions.PermissionGroup
import app.cwp.localshare.core.permissions.PermissionManager
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.FileTypeBadge
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.ShimmerSkeletonCard
import app.cwp.localshare.core.ui.components.StatusPill
import app.cwp.localshare.core.ui.components.TransferSessionCard
import app.cwp.localshare.core.ui.components.rememberHapticTrigger
import app.cwp.localshare.core.ui.theme.LocalShareColors
import coil.compose.AsyncImage

@Composable
fun SendScreen(
    permissionManager: PermissionManager,
    qrPairingManager: QrPairingManager,
    viewModel: SendViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = rememberHapticTrigger(state.hapticEnabled)

    var showTargetSheet by remember { mutableStateOf(false) }
    var showQrScanner by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<FileItem?>(null) }
    var showTextUrlDialog by remember { mutableStateOf(false) }
    var textTitle by remember { mutableStateOf("") }
    var textBody by remember { mutableStateOf("") }

    val safFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.addSafFiles(uris)
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addSafFolder(uri)
        }
    }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.refreshPermissions() }

    val discoveryPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
        viewModel.startOrRestartDiscovery()
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.refreshPermissions() }

    val categories = listOf(
        FileCategory.PHOTOS to "Photos",
        FileCategory.VIDEOS to "Videos",
        FileCategory.MUSIC to "Music",
        FileCategory.APPS to "Apps",
        FileCategory.DOCUMENTS to "Documents",
        FileCategory.DOWNLOADS to "Downloads",
        FileCategory.ARCHIVES to "Archives",
        FileCategory.ALL_FILES to "All Files",
        FileCategory.FOLDERS to "Folders"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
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
                        Text("Send Files", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "Select files, folders, apps, or clipboard notes",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row {
                        IconButton(onClick = { showQrScanner = true }) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan QR")
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Rounded.Sort, contentDescription = "Sort files")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                DropdownMenuItem(text = { Text("Newest first") }, onClick = {
                                    viewModel.setSortOrder(FileSortOrder.DATE_DESC); showSortMenu = false
                                })
                                DropdownMenuItem(text = { Text("Name (A–Z)") }, onClick = {
                                    viewModel.setSortOrder(FileSortOrder.NAME_ASC); showSortMenu = false
                                })
                                DropdownMenuItem(text = { Text("Largest first") }, onClick = {
                                    viewModel.setSortOrder(FileSortOrder.SIZE_DESC); showSortMenu = false
                                })
                            }
                        }
                    }
                }
            }

            if (!state.statusBanner.isNullOrBlank()) {
                item {
                    LiquidGlassCard(accentBorder = true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(state.statusBanner!!, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { viewModel.clearBanner() }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                            }
                        }
                    }
                }
            }

            // SAF & Quick Share Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        AssistChip(
                            onClick = { safFilesLauncher.launch(arrayOf("*/*")) },
                            label = { Text("Browse SAF Files") },
                            leadingIcon = { Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { safFolderLauncher.launch(null) },
                            label = { Text("Pick Folder") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                    }
                    item {
                        AssistChip(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                textTitle = "clipboard_${System.currentTimeMillis() % 10000}"
                                textBody = clip
                                showTextUrlDialog = true
                            },
                            label = { Text("Clipboard / URL") },
                            leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        )
                    }
                }
            }

            // Search & Select All / Deselect
            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Search files or package names...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Category Filter Chips
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { (cat, title) ->
                        FilterChip(
                            selected = state.selectedCategory == cat,
                            onClick = {
                                haptic()
                                if (cat == FileCategory.FOLDERS) {
                                    safFolderLauncher.launch(null)
                                } else {
                                    viewModel.loadCategory(cat)
                                }
                            },
                            label = { Text(title) }
                        )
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
                        "${state.filteredItems.size} item(s)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { haptic(); viewModel.selectAllVisible() }) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Select All")
                        }
                        if (state.selectedIds.isNotEmpty()) {
                            TextButton(onClick = { haptic(); viewModel.deselectAll() }) {
                                Icon(Icons.Rounded.Deselect, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            // Active Outgoing Transfers
            if (state.outgoingSessions.isNotEmpty()) {
                item {
                    Text("Active & Recent Outgoing Transfers", style = MaterialTheme.typography.titleMedium)
                }
                items(state.outgoingSessions, key = { it.transferId }) { session ->
                    TransferSessionCard(
                        session = session,
                        onPause = { viewModel.pauseTransfer(session.transferId) },
                        onResume = { viewModel.resumeTransfer(session.transferId) },
                        onCancel = { viewModel.cancelTransfer(session.transferId) },
                        onRetry = { viewModel.retryTransfer(session.transferId) }
                    )
                }
            }

            // Permission rationale banner for MediaStore categories
            if (!state.hasMediaPermission && state.selectedCategory in setOf(
                    FileCategory.PHOTOS, FileCategory.VIDEOS, FileCategory.MUSIC
                )
            ) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.FileOpen,
                        title = "Media permission optional",
                        subtitle = "Grant media access to browse Photos, Videos, and Music directly—or use 'Browse SAF Files' with zero storage permissions.",
                        actionLabel = "Grant Media Access",
                        onAction = {
                            val perms = permissionManager.requiredPermissions(PermissionGroup.MEDIA_READ)
                            if (perms.isNotEmpty()) mediaPermLauncher.launch(perms.toTypedArray())
                        }
                    )
                }
            }

            if (state.isLoading) {
                items(4) { ShimmerSkeletonCard() }
            } else if (state.filteredItems.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.FileOpen,
                        title = "No files in this view",
                        subtitle = "Pick files or folders using Storage Access Framework, or switch category.",
                        actionLabel = "Browse SAF Files",
                        onAction = { safFilesLauncher.launch(arrayOf("*/*")) }
                    )
                }
            } else {
                items(state.filteredItems, key = { it.id }) { item ->
                    val selected = item.id in state.selectedIds
                    LiquidGlassCard(
                        accentBorder = selected,
                        onClick = { haptic(); viewModel.toggleFileSelection(item) }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FileTypeBadge(fileName = item.name, mimeType = item.mimeType, isDirectory = item.isDirectory)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = buildString {
                                    append(Formatters.formatBytes(item.sizeBytes))
                                    if (item.packageName != null) {
                                        append(" • v${item.versionName ?: "1.0"}")
                                        if (item.isSplitApk) append(" • Split Bundle (.apks)")
                                    } else if (item.relativePath != item.name) {
                                        append(" • ${item.relativePath}")
                                    }
                                }
                                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = { previewItem = item }) { Text("Preview") }
                            Icon(
                                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = if (selected) "Selected" else "Select",
                                tint = if (selected) LocalShareColors.ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Bottom Selection Bar
        if (state.selectedIds.isNotEmpty()) {
            Surface(
                tonalElevation = 8.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "${state.selectedItems.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            Formatters.formatBytes(state.totalSelectedBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalShareColors.CyanDeep
                        )
                    }
                    Button(
                        onClick = {
                            haptic()
                            if (!state.hasDiscoveryPermission) {
                                val perms = permissionManager.requiredPermissions(PermissionGroup.DISCOVERY)
                                if (perms.isNotEmpty()) discoveryPermLauncher.launch(perms.toTypedArray())
                            }
                            viewModel.startOrRestartDiscovery()
                            showTargetSheet = true
                        },
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Choose Receiver")
                    }
                }
            }
        }
    }

    // Target Device Picker Dialog (Multi-Device Group Sending)
    if (showTargetSheet) {
        AlertDialog(
            onDismissRequest = { showTargetSheet = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Select Receivers")
                    Row {
                        IconButton(onClick = { showQrScanner = true }) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan QR")
                        }
                        IconButton(onClick = { viewModel.startOrRestartDiscovery() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
                        }
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (state.isDiscovering) "Scanning local Wi-Fi, NSD & Wi-Fi Direct..." else "Tap one or more nearby devices for group sending.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.nearbyDevices.isEmpty()) {
                        Text("No devices found yet. Scan receiver's QR code or enter IP.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        state.nearbyDevices.forEach { dev ->
                            val checked = dev.deviceId in state.selectedDeviceIds
                            LiquidGlassCard(
                                accentBorder = checked,
                                onClick = { viewModel.toggleDeviceSelection(dev.deviceId) }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = checked, onCheckedChange = { viewModel.toggleDeviceSelection(dev.deviceId) })
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(dev.deviceName, style = MaterialTheme.typography.titleMedium)
                                        Text("${dev.deviceModel} • ${dev.ipAddress ?: dev.connectionMethod.name}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    StatusPill(label = dev.connectionMethod.name, color = LocalShareColors.CyanDeep)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = state.selectedDeviceIds.isNotEmpty(),
                    onClick = {
                        viewModel.sendNow()
                        showTargetSheet = false
                    }
                ) {
                    Text("Send (${state.selectedDeviceIds.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTargetSheet = false }) { Text("Cancel") }
            }
        )
    }

    if (showQrScanner) {
        QrScannerDialog(
            qrPairingManager = qrPairingManager,
            hasCameraPermission = state.hasCameraPermission,
            onRequestCameraPermission = {
                cameraPermLauncher.launch(permissionManager.requiredPermissions(PermissionGroup.CAMERA).toTypedArray())
            },
            onQrDecoded = { raw ->
                viewModel.handleQrScanned(raw)
                showQrScanner = false
                showTargetSheet = true
            },
            onManualIpConnect = { ip, port ->
                viewModel.connectManualIp(ip, port)
                showTargetSheet = true
            },
            onDismiss = { showQrScanner = false }
        )
    }

    if (showTextUrlDialog) {
        AlertDialog(
            onDismissRequest = { showTextUrlDialog = false },
            title = { Text("Share Clipboard, Text, or URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = textTitle,
                        onValueChange = { textTitle = it },
                        label = { Text("Filename") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = textBody,
                        onValueChange = { textBody = it },
                        label = { Text("Text, URL, or vCard content") },
                        minLines = 3,
                        maxLines = 6
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addTextOrUrlShare(textTitle.ifBlank { "note" }, textBody)
                    showTextUrlDialog = false
                }) { Text("Add to Send Queue") }
            },
            dismissButton = {
                TextButton(onClick = { showTextUrlDialog = false }) { Text("Cancel") }
            }
        )
    }

    previewItem?.let { item ->
        AlertDialog(
            onDismissRequest = { previewItem = null },
            title = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (item.mimeType.startsWith("image/")) {
                        AsyncImage(
                            model = item.uriString,
                            contentDescription = item.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                        )
                    }
                    Text("Size: ${Formatters.formatBytes(item.sizeBytes)}")
                    Text("Type: ${item.mimeType}")
                    Text("Modified: ${Formatters.formatDateTime(item.lastModified)}")
                    if (item.packageName != null) {
                        Text("Package: ${item.packageName}")
                        Text("Version: ${item.versionName} (${item.versionCode})")
                        if (item.isSplitApk) {
                            Text(
                                "Note: This app uses Split APKs and will be packaged as a multi-APK .apks archive.",
                                color = LocalShareColors.WarningAmber,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = {
                    FileIntents.openFile(context, item.uriString, item.mimeType)
                    previewItem = null
                }) { Text("Open") }
            },
            dismissButton = {
                TextButton(onClick = { previewItem = null }) { Text("Close") }
            }
        )
    }
}
