package app.cwp.localshare.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.common.model.StorageInfo
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.common.model.WifiDiagnosticsInfo
import app.cwp.localshare.core.database.entity.TransferEntity
import app.cwp.localshare.core.database.repository.HistoryRepository
import app.cwp.localshare.core.datastore.AppPreferences
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.discovery.DiscoveryManager
import app.cwp.localshare.core.files.FileRepository
import app.cwp.localshare.core.network.NetworkDiagnosticsRepository
import app.cwp.localshare.core.network.WebSharingServer
import app.cwp.localshare.core.transfer.TransferEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val preferences: AppPreferences = AppPreferences(),
    val nearbyDevices: List<DeviceInfo> = emptyList(),
    val isDiscovering: Boolean = false,
    val isReceiverActive: Boolean = false,
    val activeSessions: List<TransferSession> = emptyList(),
    val recentHistory: List<TransferEntity> = emptyList(),
    val storageInfo: StorageInfo = StorageInfo(0L, 0L, 0L),
    val diagnostics: WifiDiagnosticsInfo? = null
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    preferencesRepository: UserPreferencesRepository,
    private val discoveryManager: DiscoveryManager,
    private val transferEngine: TransferEngine,
    historyRepository: HistoryRepository,
    private val fileRepository: FileRepository,
    private val networkDiagnostics: NetworkDiagnosticsRepository,
    private val webSharingServer: WebSharingServer
) : ViewModel() {

    private val storageState = MutableStateFlow(StorageInfo(0L, 0L, 0L))
    private val diagnosticsState = MutableStateFlow<WifiDiagnosticsInfo?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        preferencesRepository.preferences,
        discoveryManager.state,
        transferEngine.sessions,
        transferEngine.isServerListening,
        historyRepository.observeRecentTransfers(5),
        storageState,
        diagnosticsState
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val prefs = arr[0] as AppPreferences
        val disc = arr[1] as app.cwp.localshare.core.discovery.DiscoveryState
        val sessions = arr[2] as List<TransferSession>
        val serverListening = arr[3] as Boolean
        val recent = arr[4] as List<TransferEntity>
        val storage = arr[5] as StorageInfo
        val diag = arr[6] as WifiDiagnosticsInfo?
        HomeUiState(
            preferences = prefs,
            nearbyDevices = disc.nearbyDevices,
            isDiscovering = disc.isDiscovering,
            isReceiverActive = serverListening,
            activeSessions = sessions,
            recentHistory = recent,
            storageInfo = storage,
            diagnostics = diag
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        viewModelScope.launch {
            storageState.value = fileRepository.getStorageInfo()
            val disc = discoveryManager.state.value
            val web = webSharingServer.state.value
            diagnosticsState.value = networkDiagnostics.collectDiagnostics(
                isLocalHotspotActive = disc.hotspotInfo.isActive,
                isPlayServicesNearbyAvailable = discoveryManager.isPlayServicesNearbyAvailable(),
                tlsServerRunning = transferEngine.isServerListening.value,
                tlsServerPort = transferEngine.serverPort.value,
                webServerRunning = web.isRunning,
                webServerUrl = web.serverUrl
            )
        }
    }

    fun toggleDiscovery() {
        if (discoveryManager.state.value.isDiscovering) {
            discoveryManager.stopDiscovery()
        } else {
            discoveryManager.startDiscovery()
        }
    }
}
