package app.cwp.localshare.feature.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.common.model.ConnectionMethod
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.database.entity.TrustedDeviceEntity
import app.cwp.localshare.core.database.repository.TrustedDeviceRepository
import app.cwp.localshare.core.discovery.DiscoveryManager
import app.cwp.localshare.core.pairing.QrPairingManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DevicesUiState(
    val isDiscovering: Boolean = false,
    val nearbyDevices: List<DeviceInfo> = emptyList(),
    val trustedDevices: List<TrustedDeviceEntity> = emptyList(),
    val statusMessage: String? = null
)

@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val discoveryManager: DiscoveryManager,
    private val trustedDeviceRepository: TrustedDeviceRepository,
    private val qrPairingManager: QrPairingManager
) : ViewModel() {

    private val messageState = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DevicesUiState> = combine(
        discoveryManager.state,
        trustedDeviceRepository.observeTrustedDevices(),
        messageState
    ) { disc, trusted, msg ->
        DevicesUiState(
            isDiscovering = disc.isDiscovering,
            nearbyDevices = disc.nearbyDevices,
            trustedDevices = trusted,
            statusMessage = msg ?: disc.statusMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DevicesUiState())

    fun toggleDiscovery() {
        if (discoveryManager.state.value.isDiscovering) {
            discoveryManager.stopDiscovery()
        } else {
            discoveryManager.startDiscovery()
        }
    }

    fun connectDevice(device: DeviceInfo) {
        if (device.connectionMethod == ConnectionMethod.WIFI_DIRECT && !device.wifiDirectMac.isNullOrBlank()) {
            discoveryManager.connectWifiDirect(device.wifiDirectMac!!) { res ->
                messageState.value = res.fold(
                    onSuccess = { "Connected via Wi-Fi Direct to ${device.deviceName}" },
                    onFailure = { it.message ?: "Wi-Fi Direct connection failed" }
                )
            }
        } else {
            messageState.value = "Ready to transfer with ${device.deviceName} (${device.ipAddress ?: "LAN"})"
        }
    }

    fun trustFromQr(rawQr: String) {
        qrPairingManager.decodePayloadUri(rawQr).onSuccess { payload ->
            val dev = payload.toDeviceInfo()
            discoveryManager.upsertManualOrQrDevice(dev)
            viewModelScope.launch {
                trustedDeviceRepository.trustDevice(
                    device = dev,
                    publicKeyBase64 = payload.publicKeyBase64,
                    nickname = dev.deviceName,
                    autoAccept = false
                )
                messageState.value = "Added ${dev.deviceName} to Trusted Devices"
            }
        }.onFailure { err ->
            messageState.value = err.message ?: "Invalid QR pairing payload"
        }
    }

    fun trustDiscoveredDevice(device: DeviceInfo) {
        if (device.publicKeyFingerprint.isBlank()) {
            messageState.value = "Device has no verified cryptographic fingerprint yet. Pair via QR to trust."
            return
        }
        viewModelScope.launch {
            trustedDeviceRepository.trustDevice(
                device = device,
                publicKeyBase64 = device.publicKeyFingerprint,
                nickname = device.deviceName,
                autoAccept = false
            )
            messageState.value = "Trusted ${device.deviceName}"
        }
    }

    fun setAutoAccept(deviceId: String, autoAccept: Boolean) {
        viewModelScope.launch {
            trustedDeviceRepository.setAutoAccept(deviceId, autoAccept)
        }
    }

    fun renameTrustedDevice(deviceId: String, nickname: String) {
        viewModelScope.launch {
            trustedDeviceRepository.renameDevice(deviceId, nickname)
        }
    }

    fun forgetTrustedDevice(deviceId: String) {
        viewModelScope.launch {
            trustedDeviceRepository.removeTrustedDevice(deviceId)
            messageState.value = "Device forgotten"
        }
    }

    fun clearMessage() {
        messageState.value = null
    }
}
