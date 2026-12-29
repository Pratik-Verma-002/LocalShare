package app.cwp.localshare.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.cwp.localshare.core.common.model.TransferDirection
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.common.model.TransferStatus
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun TransferSessionCard(
    session: TransferSession,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showDetails by remember { mutableStateOf(false) }
    val animatedProgress by animateFloatAsState(session.progressFraction, label = "transferProgress")
    val firstFile = session.files.firstOrNull()
    val statusColor = when (session.status) {
        TransferStatus.COMPLETED -> LocalShareColors.SuccessGreen
        TransferStatus.FAILED, TransferStatus.DECLINED -> LocalShareColors.ErrorRed
        TransferStatus.CANCELLED -> LocalShareColors.WarningAmber
        TransferStatus.PAUSED -> LocalShareColors.VioletSoft
        else -> MaterialTheme.colorScheme.primary
    }

    LiquidGlassCard(modifier = modifier.fillMaxWidth(), accentBorder = session.status == TransferStatus.IN_PROGRESS) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FileTypeBadge(
                fileName = firstFile?.fileName ?: "Transfer",
                mimeType = firstFile?.mimeType ?: "application/octet-stream"
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val title = if (session.files.size == 1) {
                    firstFile?.fileName ?: "1 file"
                } else {
                    session.folderRootName ?: "${session.files.size} files"
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        imageVector = if (session.direction == TransferDirection.SEND) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${if (session.direction == TransferDirection.SEND) "To" else "From"} ${session.peerDevice.deviceName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            StatusPill(
                label = when (session.status) {
                    TransferStatus.PENDING_APPROVAL -> "Waiting"
                    TransferStatus.QUEUED -> "Queued"
                    TransferStatus.CONNECTING -> "Connecting"
                    TransferStatus.IN_PROGRESS -> "${session.progressPercent}%"
                    TransferStatus.PAUSED -> "Paused"
                    TransferStatus.VERIFYING -> "SHA-256"
                    TransferStatus.COMPLETED -> "Verified"
                    TransferStatus.FAILED -> "Failed"
                    TransferStatus.CANCELLED -> "Cancelled"
                    TransferStatus.DECLINED -> "Declined"
                },
                color = statusColor,
                icon = if (session.status == TransferStatus.COMPLETED) Icons.Rounded.CheckCircle else null
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = statusColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeCap = StrokeCap.Round
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${Formatters.formatBytes(session.bytesTransferred)} / ${Formatters.formatBytes(session.totalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (session.status == TransferStatus.IN_PROGRESS) {
                    Text(
                        text = "${Formatters.formatSpeed(session.speedBytesPerSec)} • ETA ${Formatters.formatEta(session.etaSeconds)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalShareColors.CyanDeep,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (!session.errorMessage.isNullOrBlank()) {
                    Text(
                        text = session.errorMessage!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalShareColors.ErrorRed,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                when (session.status) {
                    TransferStatus.IN_PROGRESS, TransferStatus.CONNECTING -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel")
                        }
                    }
                    TransferStatus.PAUSED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Resume")
                        }
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel")
                        }
                    }
                    TransferStatus.FAILED, TransferStatus.CANCELLED -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry")
                        }
                    }
                    TransferStatus.QUEUED, TransferStatus.PENDING_APPROVAL -> {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel")
                        }
                    }
                    else -> Unit
                }
                IconButton(onClick = { showDetails = true }) {
                    Icon(Icons.Rounded.Info, contentDescription = "Details")
                }
            }
        }
    }

    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Transfer Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Transfer ID: ${session.transferId.take(12)}...", style = MaterialTheme.typography.bodyMedium)
                    Text("Peer: ${session.peerDevice.deviceName} (${session.peerDevice.deviceModel})", style = MaterialTheme.typography.bodyMedium)
                    Text("Transport: ${session.connectionMethod.name}", style = MaterialTheme.typography.bodyMedium)
                    Text("Status: ${session.status.name}", style = MaterialTheme.typography.bodyMedium)
                    Text("Files (${session.files.size}):", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    session.files.take(6).forEach { f ->
                        Text(
                            "• ${f.relativePath} (${Formatters.formatBytes(f.totalBytes)})",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (session.files.size > 6) {
                        Text("...and ${session.files.size - 6} more", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDetails = false }) { Text("Close") }
            }
        )
    }
}
