package app.cwp.localshare.feature.history

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.files.FileIntents
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.FileTypeBadge
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.StatusPill
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Transfer History", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Removing entries never deletes files on disk",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.entries.isNotEmpty()) {
                IconButton(onClick = { confirmClear = true }) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear history")
                }
            }
        }

        ScrollableTabRow(selectedTabIndex = state.activeTab.ordinal, edgePadding = 16.dp) {
            HistoryTab.entries.forEach { tab ->
                Tab(
                    selected = state.activeTab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    text = { Text(tab.label) }
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.entries.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = "No ${state.activeTab.label.lowercase()} transfers",
                        subtitle = "All verified sends and receives are safely persisted here."
                    )
                }
            } else {
                items(state.entries, key = { it.transferId }) { entry ->
                    val statusColor = when (entry.status) {
                        "COMPLETED" -> LocalShareColors.SuccessGreen
                        "FAILED", "DECLINED" -> LocalShareColors.ErrorRed
                        "CANCELLED" -> LocalShareColors.WarningAmber
                        else -> MaterialTheme.colorScheme.primary
                    }
                    LiquidGlassCard(onClick = { viewModel.openDetails(entry.transferId) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FileTypeBadge(
                                fileName = entry.folderRootName ?: "${entry.fileCount} files",
                                mimeType = "application/octet-stream"
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.folderRootName ?: "${entry.fileCount} file(s) • ${entry.peerDeviceName}",
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val duration = entry.completedAt?.let { Formatters.formatDuration(it - entry.createdAt) } ?: "--"
                                Text(
                                    "${entry.direction} • ${Formatters.formatBytes(entry.totalBytes)} • $duration",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    Formatters.formatDateTime(entry.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                StatusPill(label = entry.status, color = statusColor)
                                Row {
                                    if (entry.status == "FAILED" || entry.status == "CANCELLED") {
                                        IconButton(onClick = { viewModel.retryTransfer(entry.transferId) }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    IconButton(onClick = { viewModel.removeEntry(entry.transferId) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove entry", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.selectedDetails?.let { (transfer, files) ->
        AlertDialog(
            onDismissRequest = viewModel::closeDetails,
            title = { Text("Transfer Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Peer: ${transfer.peerDeviceName} (${transfer.peerDeviceModel})")
                    Text("Direction: ${transfer.direction} via ${transfer.connectionMethod}")
                    Text("Status: ${transfer.status}")
                    Text("Total Size: ${Formatters.formatBytes(transfer.totalBytes)}")
                    if (transfer.avgSpeedBytesPerSec > 0) {
                        Text("Avg Speed: ${Formatters.formatSpeed(transfer.avgSpeedBytesPerSec)}")
                    }
                    if (!transfer.errorMessage.isNullOrBlank()) {
                        Text("Error: ${transfer.errorMessage}", color = LocalShareColors.ErrorRed)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Files (${files.size}):", style = MaterialTheme.typography.labelLarge)
                    files.take(6).forEach { f ->
                        val actionableUri = f.destinationUri ?: f.sourceUri
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                f.relativePath,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (!actionableUri.isNullOrBlank()) {
                                IconButton(onClick = { FileIntents.openFile(context, actionableUri, f.mimeType) }) {
                                    Icon(Icons.Rounded.OpenInNew, contentDescription = "Open file", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { FileIntents.shareFile(context, actionableUri, f.mimeType, f.fileName) }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share file", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::closeDetails) { Text("Close") }
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear Transfer History?") },
            text = { Text("This clears history records from the database without deleting any received or sent files.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = LocalShareColors.ErrorRed),
                    onClick = { viewModel.clearHistory(); confirmClear = false }
                ) { Text("Clear History") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
        )
    }
}
