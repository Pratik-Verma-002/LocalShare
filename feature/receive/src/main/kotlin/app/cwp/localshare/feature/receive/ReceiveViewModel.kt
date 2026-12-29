package app.cwp.localshare.feature.receive

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.common.model.ConflictPolicy
import app.cwp.localshare.core.common.model.IncomingTransferRequest
import app.cwp.localshare.core.common.model.TransferDirection
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.datastore.AppPreferences
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.discovery.DiscoveryManager
import app.cwp.localshare.core.discovery.HotspotInfo
import app.cwp.localshare.core.network.NetworkDiagnosticsRepository
import app.cwp.localshare.core.pairing.QrPairingManager
import app.cwp.localshare.core.pairing.QrPairingPayload
import app.cwp.localshare.core.transfer.TransferEngine
import app.cwp.localshare.core.transfer.TransferForegroundService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ReceiveUiState(
    val preferences: AppPreferences = AppPreferences(),
    val isReceiving: Boolean = false,
    val localIp: String? = null,
    val port: Int = 52890,
    val qrBitmap: Bitmap? = null,
    val pairingUri: String = "",
    val pairingPayload: QrPairingPayload? = null,
    val hotspotInfo: HotspotInfo = HotspotInfo(),
    val incomingRequests: List<IncomingTransferRequest> = emptyList(),
    val receiveSessions: List<TransferSession> = emptyList()
)

@HiltViewModel
class ReceiveViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val discoveryManager: DiscoveryManager,
    private val transferEngine: TransferEngine,
    private val qrPairingManager: QrPairingManager,
    private val diagnosticsRepository: NetworkDiagnosticsRepository
) : ViewModel() {

    private val qrState = MutableStateFlow<Triple<Bitmap?, String, QrPairingPayload?>>(Triple(null, "", null))

    val uiState: StateFlow<ReceiveUiState> = combine(
        preferencesRepository.preferences,
        transferEngine.isServerListening,
        transferEngine.serverPort,
        transferEngine.incomingRequests,
        transferEngine.sessions,
        discoveryManager.state,
        qrState
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        val prefs = arr[0] as AppPreferences
        val listening = arr[1] as Boolean
        val port = arr[2] as Int
        val requests = arr[3] as List<IncomingTransferRequest>
        val sessions = arr[4] as List<TransferSession>
        val disc = arr[5] as app.cwp.localshare.core.discovery.DiscoveryState
        @Suppress("UNCHECKED_CAST")
        val qr = arr[6] as Triple<Bitmap?, String, QrPairingPayload?>
        ReceiveUiState(
            preferences = prefs,
            isReceiving = listening,
            localIp = diagnosticsRepository.getPreferredLocalIp(),
            port = port,
            qrBitmap = qr.first,
            pairingUri = qr.second,
            pairingPayload = qr.third,
            hotspotInfo = disc.hotspotInfo,
            incomingRequests = requests,
            receiveSessions = sessions.filter { it.direction == TransferDirection.RECEIVE }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReceiveUiState())

    fun startReceiving() {
        TransferForegroundService.startReceiveMode(context)
        regenerateQr()
    }

    fun stopReceiving() {
        TransferForegroundService.stopReceiveMode(context)
    }

    fun regenerateQr() {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val port = if (transferEngine.isServerListening.value) transferEngine.serverPort.value
            else transferEngine.startReceiverServer()
            val ip = diagnosticsRepository.getPreferredLocalIp() ?: "127.0.0.1"
            val payload = qrPairingManager.createPairingPayload(
                deviceName = prefs.deviceName,
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                ipAddress = ip,
                port = port,
                ttlMinutes = prefs.sessionExpirationMinutes,
                singleUse = false
            )
            val uri = qrPairingManager.encodePayloadUri(payload)
            val bitmap = qrPairingManager.generateQrBitmap(uri, 600)
            qrState.value = Triple(bitmap, uri, payload)
        }
    }

    fun acceptRequest(transferId: String, conflictPolicy: ConflictPolicy) {
        transferEngine.respondToIncomingRequest(transferId, accepted = true, conflictPolicy = conflictPolicy)
    }

    fun declineRequest(transferId: String) {
        transferEngine.respondToIncomingRequest(transferId, accepted = false)
    }

    fun setDestinationFolderUri(uri: String) {
        viewModelScope.launch {
            preferencesRepository.setDefaultReceiveFolderUri(uri)
        }
    }

    fun toggleAutoOrganize(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setAutoOrganizeReceived(enabled)
        }
    }

    fun toggleHotspot() {
        if (discoveryManager.state.value.hotspotInfo.isActive) {
            discoveryManager.stopLocalHotspot()
        } else {
            discoveryManager.startLocalHotspot()
        }
    }

    fun cancelTransfer(id: String) = transferEngine.cancelTransfer(id)
}
