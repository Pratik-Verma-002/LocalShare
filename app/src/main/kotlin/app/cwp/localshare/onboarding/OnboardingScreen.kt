package app.cwp.localshare.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.cwp.localshare.core.permissions.PermissionGroup
import app.cwp.localshare.core.permissions.PermissionManager
import app.cwp.localshare.core.ui.components.LiquidGlassCard
import app.cwp.localshare.core.ui.components.LocalShareLogo
import app.cwp.localshare.core.ui.components.TwoDeviceTransferIllustration
import app.cwp.localshare.core.ui.theme.LocalShareColors
import kotlinx.coroutines.launch

private data class OnboardingPage(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun OnboardingScreen(
    permissionManager: PermissionManager,
    onFinish: () -> Unit
) {
    val pages = listOf(
        OnboardingPage(
            title = "Welcome to LocalShare",
            description = "Premium offline file transfer by CWP. Share photos, 4K videos, folders, and APKs across nearby devices with zero cloud servers.",
            icon = Icons.Rounded.Speed,
            accent = LocalShareColors.ElectricBlue
        ),
        OnboardingPage(
            title = "TLS Encrypted & Verified",
            description = "Every transfer uses TLS 1.3/1.2 encryption, ECDSA device identity keys, and SHA-256 checksum validation before saving.",
            icon = Icons.Rounded.Lock,
            accent = LocalShareColors.CyanDeep
        ),
        OnboardingPage(
            title = "Wi-Fi, Direct & QR Pairing",
            description = "Discover peers automatically over local Wi-Fi, Wi-Fi Direct, Local-Only Hotspot, or pair in one scan with expiring QR codes.",
            icon = Icons.Rounded.QrCode2,
            accent = LocalShareColors.Violet
        ),
        OnboardingPage(
            title = "Contextual Permissions",
            description = "Grant nearby Wi-Fi discovery and notifications when ready. You can always browse files via Android's Storage Access Framework without full storage access.",
            icon = Icons.Rounded.WifiTethering,
            accent = LocalShareColors.SuccessGreen
        )
    )

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LocalShareLogo(size = 36.dp)
                Text("LocalShare", style = MaterialTheme.typography.titleLarge)
            }
            TextButton(onClick = onFinish) { Text("Skip") }
        }

        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { idx ->
            val page = pages[idx]
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LiquidGlassCard(accentBorder = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(page.accent, LocalShareColors.Cyan))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(page.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        if (idx == 0) {
                            TwoDeviceTransferIllustration(isActive = true)
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        Text(page.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            page.description,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        AnimatedVisibility(visible = idx == pages.lastIndex, enter = fadeIn()) {
                            Column(
                                modifier = Modifier.padding(top = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val needed = permissionManager.requiredPermissions(PermissionGroup.DISCOVERY) +
                                            permissionManager.requiredPermissions(PermissionGroup.NOTIFICATIONS)
                                        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Enable Discovery & Notifications")
                                }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(pages.size) { i ->
                    val active = pagerState.currentPage == i
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(8.dp)
                            .size(width = if (active) 24.dp else 8.dp, height = 8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                    )
                }
            }

            Button(
                onClick = {
                    if (pagerState.currentPage < pages.lastIndex) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onFinish()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    if (pagerState.currentPage < pages.lastIndex) "Continue" else "Get Started",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
