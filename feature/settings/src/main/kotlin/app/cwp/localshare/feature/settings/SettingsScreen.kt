package app.cwp.localshare.feature.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.IncomingRequestPolicy
import app.cwp.localshare.core.common.model.ThemeMode
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.theme.LocalShareColors

@Composable
fun SettingsScreen(
    onOpenDevices: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences

    var showDeviceNameDialog by remember { mutableStateOf(false) }
    var deviceNameInput by remember(prefs.deviceName) { mutableStateOf(prefs.deviceName) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var showPrivacyPolicy by remember { mutableStateOf(false) }
    var showLicenses by remember { mutableStateOf(false) }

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
            viewModel.setDefaultReceiveFolderUri(uri.toString())
        }
    }

    val avatarGradients = listOf(
        listOf(LocalShareColors.ElectricBlue, LocalShareColors.Cyan),
        listOf(LocalShareColors.Violet, LocalShareColors.ElectricBlue),
        listOf(Color(0xFF00BFA5), LocalShareColors.Cyan),
        listOf(Color(0xFFFF6D00), Color(0xFFFFAB00)),
        listOf(Color(0xFFD500F9), LocalShareColors.Violet),
        listOf(Color(0xFF2979FF), Color(0xFF00E676))
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
            Text("LocalShare by CWP", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

        // GENERAL
        item {
            Text("General", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Device Name", style = MaterialTheme.typography.titleMedium)
                        Text(prefs.deviceName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { showDeviceNameDialog = true }) { Text("Edit") }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("Profile Avatar", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    avatarGradients.forEachIndexed { idx, colors ->
                        val selected = prefs.avatarIndex == idx
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(colors))
                                .then(
                                    if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    else Modifier
                                )
                                .clickable { viewModel.setAvatarIndex(idx) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(prefs.deviceName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Language", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = prefs.languageCode == "en",
                        onClick = { viewModel.setLanguage("en") },
                        label = { Text("English") }
                    )
                    FilterChip(
                        selected = prefs.languageCode == "hi",
                        onClick = { viewModel.setLanguage("hi") },
                        label = { Text("हिन्दी (Hindi)") }
                    )
                }

                SettingSwitchRow("Dynamic Color (Android 12+)", prefs.dynamicColor, viewModel::setDynamicColor)
                SettingSwitchRow("Haptic Feedback", prefs.hapticFeedbackEnabled, viewModel::setHapticFeedback)
            }
        }

        // TRANSFER
        item {
            Text("Transfer", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            LiquidGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default Receiving Folder", style = MaterialTheme.typography.titleMedium)
                        Text(
                            prefs.defaultReceiveFolderUri ?: "App Downloads/LocalShare/Received",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { folderLauncher.launch(null) }) { Text("Select") }
                }
                SettingSwitchRow("Auto-organize received files", prefs.autoOrganizeReceived, viewModel::setAutoOrganize)
                SettingSwitchRow("Transfer notifications", prefs.transferNotifications, viewModel::setTransferNotifications)

                Spacer(modifier = Modifier.height(8.dp))
                Text("File Conflict Handling", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ConflictPolicy.entries) { policy ->
                        FilterChip(
                            selected = prefs.conflictPolicy == policy,
                            onClick = { viewModel.setConflictPolicy(policy) },
                            label = { Text(policy.name) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Max Concurrent Jobs: ${prefs.maxConcurrentJobs}", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = prefs.maxConcurrentJobs.toFloat(),
                    onValueChange = { viewModel.setMaxConcurrentJobs(it.toInt()) },
                    valueRange = 1f..4f,
                    steps = 2
                )

                Text("Chunk Size: ${prefs.chunkSizeKb} KB", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(64, 256, 512, 1024).forEach { kb ->
                        FilterChip(
                            selected = prefs.chunkSizeKb == kb,
                            onClick = { viewModel.setChunkSizeKb(kb) },
                            label = { Text("${kb}KB") }
                        )
                    }
                }
                TextButton(onClick = viewModel::clearHistory) { Text("Clear Transfer History") }
            }
        }

        // PRIVACY
        item {
            Text("Privacy & Security", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            LiquidGlassCard {
                SettingSwitchRow("Discoverable on local network", prefs.isDiscoverable, viewModel::setDiscoverable)
                SettingSwitchRow("Use HTTPS for Web Sharing", prefs.webSharingRequireHttps, viewModel::setWebSharingHttps)

                Spacer(modifier = Modifier.height(8.dp))
                Text("Incoming Request Policy", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(IncomingRequestPolicy.entries) { policy ->
                        FilterChip(
                            selected = prefs.incomingRequestPolicy == policy,
                            onClick = { viewModel.setIncomingRequestPolicy(policy) },
                            label = { Text(policy.name.replace('_', ' ')) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Pairing Expiration: ${prefs.sessionExpirationMinutes} min", style = MaterialTheme.typography.labelLarge)
                Slider(
                    value = prefs.sessionExpirationMinutes.toFloat(),
                    onValueChange = { viewModel.setSessionExpirationMinutes(it.toInt()) },
                    valueRange = 2f..30f
                )

                OutlinedButton(onClick = onOpenDevices, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Devices, contentDescription = null)
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Manage Trusted Devices")
                }
            }
        }

        // ADVANCED
        item {
            Text("Advanced", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            LiquidGlassCard {
                Text("Preferred Connection Method", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ConnectionMethod.entries) { m ->
                        FilterChip(
                            selected = prefs.preferredConnectionMethod == m,
                            onClick = { viewModel.setPreferredConnectionMethod(m) },
                            label = { Text(m.name.replace('_', ' ')) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Transfer Engine: TLS 1.3/1.2 • ECDSA P-256 Identity • SHA-256 Verified Chunk Streaming",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.refreshDiagnostics()
                            showDiagnosticsDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Diagnostics")
                    }
                    OutlinedButton(
                        onClick = {
                            val text = viewModel.exportDiagnosticsText()
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, "Export Diagnostics"))
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Export") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    TextButton(onClick = viewModel::clearTempFiles) { Text("Clear Temp Files") }
                    TextButton(onClick = viewModel::resetPreferences) { Text("Reset Preferences") }
                }
            }
        }

        // ABOUT
        item {
            Text("About", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))
            LiquidGlassCard {
                Text("LocalShare v1.0.0", style = MaterialTheme.typography.titleMedium)
                Text("Developed by CWP • Offline-First Local Transfer", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Contact: github.com/Pratik-Verma-002/LocalShare", style = MaterialTheme.typography.labelSmall, color = LocalShareColors.CyanDeep)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 6.dp)) {
                    TextButton(onClick = { showPrivacyPolicy = true }) { Text("Privacy Policy") }
                    TextButton(onClick = { showLicenses = true }) { Text("Open-Source Licenses") }
                }
            }
        }
    }

    if (showDeviceNameDialog) {
        AlertDialog(
            onDismissRequest = { showDeviceNameDialog = false },
            title = { Text("Device Name") },
            text = { OutlinedTextField(value = deviceNameInput, onValueChange = { deviceNameInput = it }, singleLine = true) },
            confirmButton = {
                Button(onClick = { viewModel.setDeviceName(deviceNameInput); showDeviceNameDialog = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDeviceNameDialog = false }) { Text("Cancel") } }
        )
    }

    if (showDiagnosticsDialog) {
        val d = state.diagnostics
        AlertDialog(
            onDismissRequest = { showDiagnosticsDialog = false },
            title = { Text("Network Diagnostics") },
            text = {
                if (d == null) Text("Collecting...")
                else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Wi-Fi Enabled: ${d.isWifiEnabled}")
                    Text("Wi-Fi Connected: ${d.isWifiConnected}")
                    Text("SSID: ${d.ssid ?: "Unavailable"}")
                    Text("IPv4: ${d.ipAddresses.joinToString().ifBlank { "None" }}")
                    Text("Link Speed: ${d.linkSpeedMbps} Mbps • Freq: ${d.frequencyMhz} MHz")
                    Text("Wi-Fi Direct Supported: ${d.isWifiP2pSupported}")
                    Text("Play Services Nearby: ${d.isPlayServicesNearbyAvailable}")
                    Text("TLS Receiver: ${if (d.tlsServerRunning) "Port ${d.tlsServerPort}" else "Stopped"}")
                    Text("Web Portal: ${d.webServerUrl ?: "Stopped"}")
                }
            },
            confirmButton = { TextButton(onClick = { showDiagnosticsDialog = false }) { Text("Close") } }
        )
    }

    if (showPrivacyPolicy) {
        AlertDialog(
            onDismissRequest = { showPrivacyPolicy = false },
            title = { Text("LocalShare Privacy Policy") },
            text = {
                Text(
                    "LocalShare by CWP operates strictly offline on your local network. Files, metadata, and device identities are never uploaded to third-party cloud servers, and the app includes zero analytics or advertising SDKs. Transfers use TLS encryption, SHA-256 verification, and explicit user consent."
                )
            },
            confirmButton = { TextButton(onClick = { showPrivacyPolicy = false }) { Text("OK") } }
        )
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text("Open-Source Licenses") },
            text = {
                Text(
                    "• Android Jetpack (Compose, Material 3, Room, DataStore, CameraX, Hilt) — Apache 2.0\n" +
                        "• Kotlin & Kotlinx Coroutines / Serialization — Apache 2.0\n" +
                        "• ZXing Core — Apache 2.0\n" +
                        "• BouncyCastle (bcprov / bcpkix) — MIT / BouncyCastle License\n" +
                        "• Coil — Apache 2.0"
                )
            },
            confirmButton = { TextButton(onClick = { showLicenses = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
