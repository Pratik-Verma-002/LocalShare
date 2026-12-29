package app.cwp.localshare.feature.files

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.model.FileCategory
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.files.FileIntents
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.FileTypeBadge
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.ShimmerSkeletonCard
import app.cwp.localshare.core.ui.theme.LocalShareColors
import java.io.File

@Composable
fun FilesScreen(
    viewModel: FilesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showSortMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var renameText by remember { mutableStateOf("") }
    var infoTarget by remember { mutableStateOf<FileItem?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val safTreeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.openSafFolder(uri)
        }
    }

    val sections = listOf(
        FileCategory.RECEIVED to "Received",
        FileCategory.SENT to "Sent",
        FileCategory.DOWNLOADS to "Downloads",
        FileCategory.PHOTOS to "Pictures",
        FileCategory.VIDEOS to "Movies",
        FileCategory.MUSIC to "Music",
        FileCategory.DOCUMENTS to "Documents",
        FileCategory.APPS to "APK Files",
        FileCategory.ARCHIVES to "Archives",
        FileCategory.RECENT to "Recent"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("File Manager", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "${Formatters.formatBytes(state.storageInfo.availableBytes)} free",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Create folder")
                    }
                    IconButton(onClick = { viewModel.toggleGridView() }) {
                        Icon(
                            if (state.isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                            contentDescription = "Toggle Grid/List"
                        )
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Rounded.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            DropdownMenuItem(text = { Text("Date") }, onClick = { viewModel.setSortMode(FilesSortMode.DATE); showSortMenu = false })
                            DropdownMenuItem(text = { Text("Name") }, onClick = { viewModel.setSortMode(FilesSortMode.NAME); showSortMenu = false })
                            DropdownMenuItem(text = { Text("Size") }, onClick = { viewModel.setSortMode(FilesSortMode.SIZE); showSortMenu = false })
                        }
                    }
                }
            }

            if (!state.message.isNullOrBlank()) {
                LiquidGlassCard(accentBorder = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(state.message!!, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        IconButton(onClick = viewModel::clearMessage) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                        }
                    }
                }
            }

            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::setSearchQuery,
                placeholder = { Text("Search in ${state.activeCategory.name.lowercase()}...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sections) { (cat, label) ->
                    FilterChip(
                        selected = state.activeCategory == cat && state.customSafTreeUri == null,
                        onClick = { viewModel.loadSection(cat) },
                        label = { Text(label) }
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = { safTreeLauncher.launch(null) },
                        label = { Text("Open SAF Folder") },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { viewModel.selectAll() },
                        label = { Text("Select All") },
                        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { viewModel.scanDuplicates() },
                        label = { Text("Find Duplicates") },
                        leadingIcon = { Icon(Icons.Rounded.FileCopy, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    )
                }
            }
        }

        // Content List / Grid
        Box(modifier = Modifier.weight(1f)) {
            when {
                state.isLoading -> {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(5) { ShimmerSkeletonCard() }
                    }
                }
                state.filteredItems.isEmpty() -> {
                    Box(modifier = Modifier.padding(16.dp)) {
                        EmptyStateCard(
                            icon = Icons.Rounded.FolderOpen,
                            title = "Folder is empty",
                            subtitle = "Files you receive or browse via SAF will appear here.",
                            actionLabel = "Open Custom Folder",
                            onAction = { safTreeLauncher.launch(null) }
                        )
                    }
                }
                state.isGridView -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(155.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.filteredItems, key = { it.id }) { item ->
                            val selected = item.id in state.selectedIds
                            LiquidGlassCard(
                                accentBorder = selected,
                                onClick = {
                                    if (item.isDirectory && item.path != null) viewModel.openDirectory(File(item.path!!))
                                    else FileIntents.openFile(context, item.uriString, item.mimeType)
                                }
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    FileTypeBadge(fileName = item.name, mimeType = item.mimeType, isDirectory = item.isDirectory)
                                    Checkbox(checked = selected, onCheckedChange = { viewModel.toggleSelect(item.id) })
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (item.isDirectory) "${item.childCount} items" else Formatters.formatBytes(item.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(state.filteredItems, key = { it.id }) { item ->
                            val selected = item.id in state.selectedIds
                            LiquidGlassCard(
                                accentBorder = selected,
                                onClick = {
                                    if (item.isDirectory && item.path != null) viewModel.openDirectory(File(item.path!!))
                                    else FileIntents.openFile(context, item.uriString, item.mimeType)
                                }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = selected, onCheckedChange = { viewModel.toggleSelect(item.id) })
                                    FileTypeBadge(fileName = item.name, mimeType = item.mimeType, isDirectory = item.isDirectory)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${if (item.isDirectory) "${item.childCount} items" else Formatters.formatBytes(item.sizeBytes)} • ${Formatters.formatDateTime(item.lastModified)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(onClick = {
                                        infoTarget = item
                                        viewModel.computeItemSha256(item)
                                    }) {
                                        Icon(Icons.Rounded.Info, contentDescription = "File info")
                                    }
                                    IconButton(onClick = {
                                        FileIntents.shareFile(context, item.uriString, item.mimeType, item.name)
                                    }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Multi-Select Action Bar
        if (state.selectedIds.isNotEmpty()) {
            Surface(tonalElevation = 8.dp, shadowElevation = 8.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val single = state.items.firstOrNull { it.id in state.selectedIds }
                    if (state.selectedIds.size == 1 && single?.path != null) {
                        IconButton(onClick = {
                            renameTarget = single
                            renameText = single.name
                        }) { Icon(Icons.Rounded.Edit, contentDescription = "Rename") }
                    }
                    IconButton(onClick = { viewModel.copySelectedToReceived() }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy")
                    }
                    IconButton(onClick = { viewModel.moveSelectedToSent() }) {
                        Icon(Icons.Rounded.DriveFileMove, contentDescription = "Move")
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = LocalShareColors.ErrorRed)
                    }
                    TextButton(onClick = viewModel::clearSelection) { Text("Done (${state.selectedIds.size})") }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newFolderName.isNotBlank()) viewModel.createFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename File") },
            text = {
                OutlinedTextField(value = renameText, onValueChange = { renameText = it }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameItem(target, renameText)
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete Selected Files?") },
            text = { Text("This permanently deletes ${state.selectedIds.size} selected item(s) from storage.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LocalShareColors.ErrorRed),
                    onClick = {
                        viewModel.deleteSelected()
                        confirmDelete = false
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }

    infoTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { infoTarget = null },
            title = { Text("File Information") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${item.name}")
                    Text("Size: ${Formatters.formatBytes(item.sizeBytes)} (${item.sizeBytes} bytes)")
                    Text("MIME: ${item.mimeType}")
                    Text("Modified: ${Formatters.formatDateTime(item.lastModified)}")
                    Text("SHA-256: ${state.computedSha256 ?: "..."}")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    FileIntents.openFile(context, item.uriString, item.mimeType)
                    infoTarget = null
                }) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Open")
                }
            },
            dismissButton = { TextButton(onClick = { infoTarget = null }) { Text("Close") } }
        )
    }
}
