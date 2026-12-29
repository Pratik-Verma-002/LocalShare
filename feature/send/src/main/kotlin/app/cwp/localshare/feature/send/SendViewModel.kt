package app.cwp.localshare.feature.send

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.common.model.DeviceInfo
import app.cwp.localshare.core.common.model.FileCategory
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.model.TransferDirection
import app.cwp.localshare.core.common.model.TransferSession
import app.cwp.localshare.core.datastore.UserPreferencesRepository
import app.cwp.localshare.core.discovery.DiscoveryManager
import app.cwp.localshare.core.files.FileRepository
import app.cwp.localshare.core.pairing.QrPairingManager
import app.cwp.localshare.core.permissions.PermissionGroup
import app.cwp.localshare.core.permissions.PermissionManager
import app.cwp.localshare.core.transfer.TransferEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class FileSortOrder {
    DATE_DESC,
    NAME_ASC,
    SIZE_DESC
}

data class SendUiState(
    val selectedCategory: FileCategory = FileCategory.PHOTOS,
    val items: List<FileItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val customAddedItems: List<FileItem> = emptyList(),
    val folderRootName: String? = null,
    val searchQuery: String = "",
    val sortOrder: FileSortOrder = FileSortOrder.DATE_DESC,
    val isLoading: Boolean = false,
    val nearbyDevices: List<DeviceInfo> = emptyList(),
    val selectedDeviceIds: Set<String> = emptySet(),
    val pairedTokens: Map<String, String> = emptyMap(),
    val isDiscovering: Boolean = false,
    val outgoingSessions: List<TransferSession> = emptyList(),
    val hasMediaPermission: Boolean = true,
    val hasDiscoveryPermission: Boolean = true,
    val hasCameraPermission: Boolean = false,
    val hapticEnabled: Boolean = true,
    val statusBanner: String? = null
) {
    val allAvailableItems: List<FileItem>
        get() = (customAddedItems + items).distinctBy { it.id }

    val filteredItems: List<FileItem>
        get() {
            val searched = if (searchQuery.isBlank()) allAvailableItems else {
                allAvailableItems.filter {
                    it.name.contains(searchQuery, ignoreCase = true) ||
                        (it.packageName?.contains(searchQuery, ignoreCase = true) == true)
                }
            }
            return when (sortOrder) {
                FileSortOrder.DATE_DESC -> searched.sortedByDescending { it.lastModified }
                FileSortOrder.NAME_ASC -> searched.sortedBy { it.name.lowercase() }
                FileSortOrder.SIZE_DESC -> searched.sortedByDescending { it.sizeBytes }
            }
        }

    val selectedItems: List<FileItem>
        get() = allAvailableItems.filter { it.id in selectedIds }

    val totalSelectedBytes: Long
        get() = selectedItems.sumOf { it.sizeBytes }
}

@HiltViewModel
class SendViewModel @Inject constructor(
    private val fileRepository: FileRepository,
    private val discoveryManager: DiscoveryManager,
    private val qrPairingManager: QrPairingManager,
    private val transferEngine: TransferEngine,
    private val permissionManager: PermissionManager,
    preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val localState = MutableStateFlow(SendUiState())

    val uiState: StateFlow<SendUiState> = combine(
        localState,
        discoveryManager.state,
        transferEngine.sessions,
        preferencesRepository.preferences
    ) { local, disc, sessions, prefs ->
        local.copy(
            nearbyDevices = disc.nearbyDevices,
            isDiscovering = disc.isDiscovering,
            outgoingSessions = sessions.filter { it.direction == TransferDirection.SEND },
            hasMediaPermission = permissionManager.isAnyMediaGranted(),
            hasDiscoveryPermission = permissionManager.isGranted(PermissionGroup.DISCOVERY),
            hasCameraPermission = permissionManager.isGranted(PermissionGroup.CAMERA),
            hapticEnabled = prefs.hapticFeedbackEnabled
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SendUiState())

    init {
        loadCategory(FileCategory.PHOTOS)
    }

    fun loadCategory(category: FileCategory) {
        localState.update { it.copy(selectedCategory = category, isLoading = true, statusBanner = null) }
        viewModelScope.launch {
            val loaded = runCatching { fileRepository.queryCategory(category) }.getOrDefault(emptyList())
            localState.update { it.copy(items = loaded, isLoading = false) }
        }
    }

    fun refreshPermissions() {
        localState.update {
            it.copy(
                hasMediaPermission = permissionManager.isAnyMediaGranted(),
                hasDiscoveryPermission = permissionManager.isGranted(PermissionGroup.DISCOVERY),
                hasCameraPermission = permissionManager.isGranted(PermissionGroup.CAMERA)
            )
        }
        loadCategory(localState.value.selectedCategory)
    }

    fun setSearchQuery(query: String) {
        localState.update { it.copy(searchQuery = query) }
    }

    fun setSortOrder(order: FileSortOrder) {
        localState.update { it.copy(sortOrder = order) }
    }

    fun toggleFileSelection(item: FileItem) {
        localState.update { state ->
            val next = if (item.id in state.selectedIds) state.selectedIds - item.id else state.selectedIds + item.id
            state.copy(selectedIds = next)
        }
    }

    fun selectAllVisible() {
        localState.update { state ->
            val visibleIds = uiState.value.filteredItems.map { it.id }.toSet()
            state.copy(selectedIds = state.selectedIds + visibleIds)
        }
    }

    fun deselectAll() {
        localState.update { it.copy(selectedIds = emptySet(), folderRootName = null) }
    }

    fun addSafFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolved = uris.mapNotNull { fileRepository.resolveUriToFileItem(it) }
            localState.update { state ->
                val mergedCustom = (resolved + state.customAddedItems).distinctBy { it.id }
                state.copy(
                    customAddedItems = mergedCustom,
                    selectedIds = state.selectedIds + resolved.map { it.id },
                    statusBanner = "Added ${resolved.size} file(s) via Storage Access Framework"
                )
            }
        }
    }

    fun addSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            localState.update { it.copy(isLoading = true) }
            val (folderName, treeFiles) = fileRepository.expandSafFolder(treeUri)
            localState.update { state ->
                val mergedCustom = (treeFiles + state.customAddedItems).distinctBy { it.id }
                state.copy(
                    isLoading = false,
                    customAddedItems = mergedCustom,
                    selectedIds = state.selectedIds + treeFiles.map { it.id },
                    folderRootName = folderName,
                    statusBanner = "Added folder '$folderName' (${treeFiles.size} files, structure preserved)"
                )
            }
        }
    }

    fun addTextOrUrlShare(title: String, body: String, extension: String = "txt") {
        if (body.isBlank()) return
        viewModelScope.launch {
            val item = fileRepository.createTextShareFile(title, body, extension)
            localState.update { state ->
                state.copy(
                    customAddedItems = listOf(item) + state.customAddedItems,
                    selectedIds = state.selectedIds + item.id,
                    statusBanner = "Prepared ${item.name} for sharing"
                )
            }
        }
    }

    fun toggleDeviceSelection(deviceId: String) {
        localState.update { state ->
            val next = if (deviceId in state.selectedDeviceIds) {
                state.selectedDeviceIds - deviceId
            } else {
                state.selectedDeviceIds + deviceId
            }
            state.copy(selectedDeviceIds = next)
        }
    }

    fun startOrRestartDiscovery() {
        discoveryManager.startDiscovery()
    }

    fun handleQrScanned(rawQr: String): Result<DeviceInfo> {
        val result = qrPairingManager.decodePayloadUri(rawQr)
        result.onSuccess { payload ->
            val device = payload.toDeviceInfo()
            discoveryManager.upsertManualOrQrDevice(device)
            localState.update { state ->
                state.copy(
                    selectedDeviceIds = state.selectedDeviceIds + device.deviceId,
                    pairedTokens = state.pairedTokens + (device.deviceId to payload.ephemeralToken),
                    statusBanner = "Paired via QR with ${device.deviceName}"
                )
            }
        }.onFailure { err ->
            localState.update { it.copy(statusBanner = err.message ?: "Invalid QR code") }
        }
        return result.map { it.toDeviceInfo() }
    }

    fun connectManualIp(ip: String, port: Int) {
        val trimmed = ip.trim()
        if (trimmed.isBlank()) return
        val device = DeviceInfo(
            deviceId = "manual_$trimmed:$port",
            deviceName = "Device ($trimmed)",
            deviceModel = "Manual LAN",
            osVersion = "Unknown",
            ipAddress = trimmed,
            port = port
        )
        discoveryManager.upsertManualOrQrDevice(device)
        localState.update {
            it.copy(
                selectedDeviceIds = it.selectedDeviceIds + device.deviceId,
                statusBanner = "Added $trimmed:$port"
            )
        }
    }

    fun sendNow() {
        val current = uiState.value
        val filesToSend = current.selectedItems
        val targetDevices = current.nearbyDevices.filter { it.deviceId in current.selectedDeviceIds }
        if (filesToSend.isEmpty() || targetDevices.isEmpty()) return

        targetDevices.forEach { target ->
            val token = current.pairedTokens[target.deviceId]
            transferEngine.sendFilesToDevices(
                targets = listOf(target),
                files = filesToSend,
                folderRootName = current.folderRootName,
                pairingToken = token
            )
        }
        localState.update {
            it.copy(statusBanner = "Started transfer to ${targetDevices.size} device(s)")
        }
    }

    fun pauseTransfer(id: String) = transferEngine.pauseTransfer(id)
    fun resumeTransfer(id: String) = transferEngine.resumeTransfer(id)
    fun cancelTransfer(id: String) = transferEngine.cancelTransfer(id)
    fun retryTransfer(id: String) = transferEngine.retryTransfer(id)
    fun clearBanner() = localState.update { it.copy(statusBanner = null) }
}
