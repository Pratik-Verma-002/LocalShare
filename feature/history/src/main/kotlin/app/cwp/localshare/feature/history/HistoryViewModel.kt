package app.cwp.localshare.feature.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.database.entity.FileTransferEntity
import app.cwp.localshare.core.database.entity.TransferEntity
import app.cwp.localshare.core.database.repository.HistoryRepository
import app.cwp.localshare.core.transfer.TransferEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class HistoryTab(val label: String) {
    ALL("All"),
    SENT("Sent"),
    RECEIVED("Received"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class HistoryUiState(
    val activeTab: HistoryTab = HistoryTab.ALL,
    val entries: List<TransferEntity> = emptyList(),
    val selectedDetails: Pair<TransferEntity, List<FileTransferEntity>>? = null
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: HistoryRepository,
    private val transferEngine: TransferEngine
) : ViewModel() {

    private val activeTab = MutableStateFlow(HistoryTab.ALL)
    private val selectedDetails = MutableStateFlow<Pair<TransferEntity, List<FileTransferEntity>>?>(null)

    val uiState: StateFlow<HistoryUiState> = combine(
        activeTab,
        historyRepository.observeAllHistory(),
        historyRepository.observeSentHistory(),
        historyRepository.observeReceivedHistory(),
        historyRepository.observeFailedHistory(),
        historyRepository.observeCancelledHistory(),
        selectedDetails
    ) { arr ->
        val tab = arr[0] as HistoryTab
        @Suppress("UNCHECKED_CAST")
        val all = arr[1] as List<TransferEntity>
        @Suppress("UNCHECKED_CAST")
        val sent = arr[2] as List<TransferEntity>
        @Suppress("UNCHECKED_CAST")
        val received = arr[3] as List<TransferEntity>
        @Suppress("UNCHECKED_CAST")
        val failed = arr[4] as List<TransferEntity>
        @Suppress("UNCHECKED_CAST")
        val cancelled = arr[5] as List<TransferEntity>
        @Suppress("UNCHECKED_CAST")
        val details = arr[6] as Pair<TransferEntity, List<FileTransferEntity>>?

        val list = when (tab) {
            HistoryTab.ALL -> all
            HistoryTab.SENT -> sent
            HistoryTab.RECEIVED -> received
            HistoryTab.FAILED -> failed
            HistoryTab.CANCELLED -> cancelled
        }
        HistoryUiState(activeTab = tab, entries = list, selectedDetails = details)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HistoryUiState())

    fun selectTab(tab: HistoryTab) {
        activeTab.value = tab
    }

    fun openDetails(transferId: String) {
        viewModelScope.launch {
            val rec = historyRepository.getTransferDetails(transferId)
            selectedDetails.value = rec?.let { it.transfer to it.files }
        }
    }

    fun closeDetails() {
        selectedDetails.value = null
    }

    fun retryTransfer(transferId: String) {
        transferEngine.retryTransfer(transferId)
    }

    fun removeEntry(transferId: String) {
        viewModelScope.launch {
            historyRepository.removeEntry(transferId)
            if (selectedDetails.value?.first?.transferId == transferId) {
                selectedDetails.value = null
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearAllHistory()
            selectedDetails.value = null
        }
    }
}
