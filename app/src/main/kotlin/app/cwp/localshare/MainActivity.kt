package app.cwp.localshare

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.cwp.localshare.core.datastore.AppPreferences
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.notifications.NotificationContracts
import app.cwp.localshare.core.pairing.QrPairingManager
import app.cwp.localshare.core.permissions.PermissionManager
import app.cwp.localshare.core.ui.theme.LocalShareTheme
import app.cwp.localshare.feature.devices.DevicesScreen
import app.cwp.localshare.feature.files.FilesScreen
import app.cwp.localshare.feature.history.HistoryScreen
import app.cwp.localshare.feature.home.HomeScreen
import app.cwp.localshare.feature.receive.ReceiveScreen
import app.cwp.localshare.feature.send.SendScreen
import app.cwp.localshare.feature.send.SendViewModel
import app.cwp.localshare.feature.settings.SettingsScreen
import app.cwp.localshare.feature.websharing.WebSharingScreen
import app.cwp.localshare.onboarding.OnboardingScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

private object Routes {
    const val HOME = "home"
    const val SEND = "send"
    const val RECEIVE = "receive"
    const val FILES = "files"
    const val HISTORY = "history"
    const val DEVICES = "devices"
    const val SETTINGS = "settings"
    const val WEB_SHARING = "websharing"
}

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector
)

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var permissionManager: PermissionManager
    @Inject lateinit var qrPairingManager: QrPairingManager

    private var pendingSharedUris by mutableStateOf<List<Uri>>(emptyList())
    private var pendingSharedText by mutableStateOf<String?>(null)
    private var pendingTargetRoute by mutableStateOf<String?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val prefs by preferencesRepository.preferences.collectAsStateWithLifecycle(initialValue = AppPreferences())
            val windowSize = calculateWindowSizeClass(this)
            val isTablet = windowSize.widthSizeClass >= WindowWidthSizeClass.Medium
            val scope = rememberCoroutineScope()

            LocalShareTheme(themeMode = prefs.themeMode, dynamicColor = prefs.dynamicColor) {
                if (!prefs.onboardingCompleted) {
                    OnboardingScreen(
                        permissionManager = permissionManager,
                        onFinish = {
                            scope.launch { preferencesRepository.setOnboardingCompleted(true) }
                        }
                    )
                } else {
                    LocalShareAppShell(
                        isTablet = isTablet,
                        permissionManager = permissionManager,
                        qrPairingManager = qrPairingManager,
                        pendingSharedUris = pendingSharedUris,
                        pendingSharedText = pendingSharedText,
                        pendingTargetRoute = pendingTargetRoute,
                        onConsumedSharedPayload = {
                            pendingSharedUris = emptyList()
                            pendingSharedText = null
                            pendingTargetRoute = null
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (uri != null) {
                    pendingSharedUris = listOf(uri)
                    pendingTargetRoute = Routes.SEND
                } else if (!text.isNullOrBlank()) {
                    pendingSharedText = text
                    pendingTargetRoute = Routes.SEND
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                } else {
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                }
                if (uris.isNotEmpty()) {
                    pendingSharedUris = uris
                    pendingTargetRoute = Routes.SEND
                }
            }
            NotificationContracts.ACTION_OPEN_RECEIVE -> {
                pendingTargetRoute = Routes.RECEIVE
            }
            NotificationContracts.ACTION_OPEN_TRANSFER -> {
                pendingTargetRoute = Routes.SEND
            }
        }
    }
}

@Composable
private fun LocalShareAppShell(
    isTablet: Boolean,
    permissionManager: PermissionManager,
    qrPairingManager: QrPairingManager,
    pendingSharedUris: List<Uri>,
    pendingSharedText: String?,
    pendingTargetRoute: String?,
    onConsumedSharedPayload: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val tabs = listOf(
        BottomNavTab(Routes.HOME, R.string.nav_home, Icons.Rounded.Home),
        BottomNavTab(Routes.SEND, R.string.nav_send, Icons.Rounded.ArrowUpward),
        BottomNavTab(Routes.RECEIVE, R.string.nav_receive, Icons.Rounded.ArrowDownward),
        BottomNavTab(Routes.FILES, R.string.nav_files, Icons.Rounded.Folder),
        BottomNavTab(Routes.HISTORY, R.string.nav_history, Icons.Rounded.History)
    )

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(pendingTargetRoute) {
        if (pendingTargetRoute != null) {
            navigateTab(pendingTargetRoute)
        }
    }

    val showChrome = currentRoute in tabs.map { it.route } ||
        currentRoute in setOf(Routes.DEVICES, Routes.SETTINGS, Routes.WEB_SHARING)

    Scaffold(
        bottomBar = {
            if (!isTablet && showChrome) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (isTablet && showChrome) {
                NavigationRail {
                    tabs.forEach { tab ->
                        NavigationRailItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                    navController = navController,
                    startDestination = Routes.HOME,
                    enterTransition = { fadeIn() },
                    exitTransition = { fadeOut() }
                ) {
                    composable(Routes.HOME) {
                        HomeScreen(
                            onNavigateSend = { navigateTab(Routes.SEND) },
                            onNavigateReceive = { navigateTab(Routes.RECEIVE) },
                            onNavigateConnect = { navController.navigate(Routes.DEVICES) },
                            onNavigateFiles = { navigateTab(Routes.FILES) },
                            onNavigateHistory = { navigateTab(Routes.HISTORY) },
                            onNavigateSettings = { navController.navigate(Routes.SETTINGS) },
                            onNavigateWebShare = { navController.navigate(Routes.WEB_SHARING) }
                        )
                    }
                    composable(Routes.SEND) {
                        val sendViewModel: SendViewModel = hiltViewModel()
                        LaunchedEffect(pendingSharedUris, pendingSharedText) {
                            if (pendingSharedUris.isNotEmpty()) {
                                sendViewModel.addSafFiles(pendingSharedUris)
                                onConsumedSharedPayload()
                            } else if (!pendingSharedText.isNullOrBlank()) {
                                sendViewModel.addTextOrUrlShare("shared_text", pendingSharedText)
                                onConsumedSharedPayload()
                            }
                        }
                        SendScreen(
                            permissionManager = permissionManager,
                            qrPairingManager = qrPairingManager,
                            viewModel = sendViewModel
                        )
                    }
                    composable(Routes.RECEIVE) {
                        ReceiveScreen(permissionManager = permissionManager)
                    }
                    composable(Routes.FILES) {
                        FilesScreen()
                    }
                    composable(Routes.HISTORY) {
                        HistoryScreen()
                    }
                    composable(Routes.DEVICES) {
                        DevicesScreen()
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(onOpenDevices = { navController.navigate(Routes.DEVICES) })
                    }
                    composable(Routes.WEB_SHARING) {
                        WebSharingScreen()
                    }
                }
            }
        }
    }
}
