package app.cwp.localshare.feature.websharing

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.files.FileRepository
import app.cwp.localshare.core.network.WebSharingServer
import app.cwp.localshare.core.network.WebSharingState
import app.cwp.localshare.core.pairing.QrPairingManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WebSharingUiState(
    val serverState: WebSharingState = WebSharingState(),
    val qrBitmap: Bitmap? = null
)

@HiltViewModel
class WebSharingViewModel @Inject constructor(
    private val webSharingServer: WebSharingServer,
    private val qrPairingManager: QrPairingManager,
    private val fileRepository: FileRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val qrBitmapFlow = MutableStateFlow<Bitmap?>(null)

    val uiState: StateFlow<WebSharingUiState> = combine(
        webSharingServer.state,
        qrBitmapFlow
    ) { server, qr ->
        WebSharingUiState(serverState = server, qrBitmap = qr)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WebSharingUiState())

    fun startServer() {
        viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val res = webSharingServer.startServer(
                port = prefs.webSharingPort,
                useHttps = prefs.webSharingRequireHttps,
                ttlMinutes = prefs.sessionExpirationMinutes,
                initialSharedFiles = webSharingServer.state.value.sharedFiles
            )
            res.onSuccess { url ->
                qrBitmapFlow.value = qrPairingManager.generateQrBitmap(url, 520)
            }
        }
    }

    fun stopServer() {
        webSharingServer.stopServer()
        qrBitmapFlow.value = null
    }

    fun addFilesToPortal(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolved = uris.mapNotNull { fileRepository.resolveUriToFileItem(it) }
            val merged = (webSharingServer.state.value.sharedFiles + resolved).distinctBy { it.id }
            webSharingServer.updateSharedFiles(merged)
        }
    }
}
