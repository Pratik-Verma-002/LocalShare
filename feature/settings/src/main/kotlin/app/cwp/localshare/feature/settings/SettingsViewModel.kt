package app.cwp.localshare.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.IncomingRequestPolicy
import app.cwp.localshare.core.common.model.ThemeMode
import app.cwp.localshare.core.common.model.WifiDiagnosticsInfo
import app.cwp.localshare.core.common.util.Formatters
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

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val diagnostics: WifiDiagnosticsInfo? = null,
    val statusMessage: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val historyRepository: HistoryRepository,
    private val fileRepository: FileRepository,
    private val networkDiagnostics: NetworkDiagnosticsRepository,
    private val discoveryManager: DiscoveryManager,
    private val transferEngine: TransferEngine,
    private val webSharingServer: WebSharingServer
) : ViewModel() {

    private val diagnosticsFlow = MutableStateFlow<WifiDiagnosticsInfo?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.preferences,
        diagnosticsFlow,
        messageFlow
    ) { prefs, diag, msg ->
        SettingsUiState(prefs, diag, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    fun setDeviceName(name: String) = viewModelScope.launch { preferencesRepository.setDeviceName(name) }
    fun setAvatarIndex(idx: Int) = viewModelScope.launch { preferencesRepository.setAvatarIndex(idx) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setDynamicColor(enabled) }
    fun setHapticFeedback(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setHapticFeedback(enabled) }

    fun setLanguage(code: String) {
        viewModelScope.launch {
            preferencesRepository.setLanguageCode(code)
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
        }
    }

    fun setDefaultReceiveFolderUri(uri: String?) = viewModelScope.launch {
        preferencesRepository.setDefaultReceiveFolderUri(uri)
    }
    fun setAutoOrganize(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setAutoOrganizeReceived(enabled) }
    fun setConflictPolicy(policy: ConflictPolicy) = viewModelScope.launch { preferencesRepository.setConflictPolicy(policy) }
    fun setTransferNotifications(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setTransferNotifications(enabled) }
    fun setMaxConcurrentJobs(jobs: Int) = viewModelScope.launch { preferencesRepository.setMaxConcurrentJobs(jobs) }
    fun setChunkSizeKb(kb: Int) = viewModelScope.launch { preferencesRepository.setChunkSizeKb(kb) }

    fun setDiscoverable(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setDiscoverable(enabled) }
    fun setIncomingRequestPolicy(policy: IncomingRequestPolicy) =
        viewModelScope.launch { preferencesRepository.setIncomingRequestPolicy(policy) }
    fun setSessionExpirationMinutes(mins: Int) =
        viewModelScope.launch { preferencesRepository.setSessionExpirationMinutes(mins) }
    fun setWebSharingHttps(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setWebSharingHttps(enabled) }
    fun setPreferredConnectionMethod(method: ConnectionMethod) =
        viewModelScope.launch { preferencesRepository.setPreferredConnectionMethod(method) }

    fun refreshDiagnostics() {
        val disc = discoveryManager.state.value
        val web = webSharingServer.state.value
        diagnosticsFlow.value = networkDiagnostics.collectDiagnostics(
            isLocalHotspotActive = disc.hotspotInfo.isActive,
            isPlayServicesNearbyAvailable = discoveryManager.isPlayServicesNearbyAvailable(),
            tlsServerRunning = transferEngine.isServerListening.value,
            tlsServerPort = transferEngine.serverPort.value,
            webServerRunning = web.isRunning,
            webServerUrl = web.serverUrl
        )
    }

    fun exportDiagnosticsText(): String {
        refreshDiagnostics()
        val info = diagnosticsFlow.value ?: return ""
        return networkDiagnostics.exportDiagnosticsText(info)
    }

    fun clearTempFiles() = viewModelScope.launch {
        val freed = fileRepository.clearTempFiles()
        messageFlow.value = "Cleared ${Formatters.formatBytes(freed)} of temporary files"
    }

    fun clearHistory() = viewModelScope.launch {
        historyRepository.clearAllHistory()
        messageFlow.value = "Transfer history cleared"
    }

    fun resetPreferences() = viewModelScope.launch {
        preferencesRepository.resetAllPreferences()
        messageFlow.value = "Application preferences reset to defaults"
    }

    fun clearMessage() {
        messageFlow.value = null
    }
}
