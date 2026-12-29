package app.cwp.localshare.feature.websharing

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.util.Formatters
import app.cwp.localshare.core.ui.components.EmptyStateCard
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.StatusPill
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun WebSharingScreen(
    viewModel: WebSharingViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val server = state.serverState

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.addFilesToPortal(uris)
    }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Web Local Sharing", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Share with nearby PCs & browsers on your Wi-Fi without installing an app",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    label = if (server.isRunning) "Live" else "Stopped",
                    color = if (server.isRunning) LocalShareColors.SuccessGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            LiquidGlassCard(accentBorder = server.isRunning) {
                if (!server.lastError.isNullOrBlank()) {
                    Text(server.lastError!!, color = LocalShareColors.ErrorRed, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                if (server.isRunning && server.serverUrl != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        state.qrBitmap?.let { bmp ->
                            Box(
                                modifier = Modifier
                                    .size(160.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(8.dp)
                            ) {
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Web Portal QR", modifier = Modifier.fillMaxSize())
                            }
                        }
                        Column(modifier = Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Local Browser URL", style = MaterialTheme.typography.titleMedium)
                            Text(server.serverUrl!!, style = MaterialTheme.typography.bodyMedium, color = LocalShareColors.CyanDeep)
                            Text("Expires: ${Formatters.formatTime(server.expiresAt)}", style = MaterialTheme.typography.labelSmall)
                            Text("Active browser sessions: ${server.activeSessionsCount}", style = MaterialTheme.typography.labelSmall)
                            Row {
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("LocalShare Web URL", server.serverUrl))
                                    Toast.makeText(context, "URL copied", Toast.LENGTH_SHORT).show()
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy URL")
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = viewModel::stopServer,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = LocalShareColors.ErrorRed)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Stop Web Sharing Server")
                    }
                } else {
                    Text(
                        "Security Notice: The temporary server binds only to your local Wi-Fi/hotspot interface, uses a short-lived access token, sanitizes filenames, and expires automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(onClick = viewModel::startServer, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start Temporary Web Server")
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
                Text("Files Published for Download (${server.sharedFiles.size})", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Files")
                }
            }
        }

        if (server.sharedFiles.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Language,
                    title = "No download files staged",
                    subtitle = "Add files to let browsers download them, or upload directly from a browser to this device."
                )
            }
        } else {
            items(server.sharedFiles, key = { it.id }) { file ->
                LiquidGlassCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(file.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(Formatters.formatBytes(file.sizeBytes), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (server.activityLogs.isNotEmpty()) {
            item {
                Text("Session Activity Log", style = MaterialTheme.typography.titleMedium)
            }
            items(server.activityLogs, key = { it.id }) { log ->
                LiquidGlassCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(log.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(Formatters.formatTime(log.timestamp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
