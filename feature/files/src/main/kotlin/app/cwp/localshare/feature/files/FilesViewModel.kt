package app.cwp.localshare.feature.files

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.cwp.localshare.core.common.model.FileCategory
import app.cwp.localshare.core.common.model.FileItem
import app.cwp.localshare.core.common.model.StorageInfo
import app.cwp.localshare.core.files.DuplicateGroup
import app.cwp.localshare.core.files.FileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

enum class FilesSortMode { DATE, NAME, SIZE }

data class FilesUiState(
    val activeCategory: FileCategory = FileCategory.RECEIVED,
    val currentLocalDir: File? = null,
    val customSafTreeUri: Uri? = null,
    val items: List<FileItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val isGridView: Boolean = false,
    val searchQuery: String = "",
    val sortMode: FilesSortMode = FilesSortMode.DATE,
    val isLoading: Boolean = false,
    val storageInfo: StorageInfo = StorageInfo(0L, 0L, 0L),
    val duplicates: List<DuplicateGroup> = emptyList(),
    val computedSha256: String? = null,
    val message: String? = null
) {
    val filteredItems: List<FileItem>
        get() {
            val q = searchQuery.trim()
            val list = if (q.isEmpty()) items else items.filter { it.name.contains(q, ignoreCase = true) }
            return when (sortMode) {
                FilesSortMode.DATE -> list.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenByDescending { it.lastModified })
                FilesSortMode.NAME -> list.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
                FilesSortMode.SIZE -> list.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenByDescending { it.sizeBytes })
            }
        }
}

@HiltViewModel
class FilesViewModel @Inject constructor(
    private val fileRepository: FileRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FilesUiState())
    val uiState: StateFlow<FilesUiState> = _uiState.asStateFlow()

    init {
        loadSection(FileCategory.RECEIVED)
    }

    fun loadSection(category: FileCategory) {
        _uiState.update {
            it.copy(
                activeCategory = category,
                customSafTreeUri = null,
                currentLocalDir = when (category) {
                    FileCategory.RECEIVED -> fileRepository.getAppReceivedDirectory()
                    FileCategory.SENT -> fileRepository.getAppSentDirectory()
                    else -> null
                },
                isLoading = true,
                selectedIds = emptySet()
            )
        }
        viewModelScope.launch {
            val storage = fileRepository.getStorageInfo()
            val list = runCatching { fileRepository.queryCategory(category) }.getOrDefault(emptyList())
            _uiState.update { it.copy(items = list, storageInfo = storage, isLoading = false) }
        }
    }

    fun openDirectory(dir: File) {
        _uiState.update { it.copy(currentLocalDir = dir, isLoading = true, selectedIds = emptySet()) }
        viewModelScope.launch {
            val list = fileRepository.listLocalDirectory(dir)
            _uiState.update { it.copy(items = list, isLoading = false) }
        }
    }

    fun openSafFolder(treeUri: Uri) {
        _uiState.update { it.copy(customSafTreeUri = treeUri, activeCategory = FileCategory.FOLDERS, isLoading = true) }
        viewModelScope.launch {
            val list = fileRepository.listSafDirectory(treeUri)
            _uiState.update { it.copy(items = list, isLoading = false, message = "Opened SAF folder") }
        }
    }

    fun toggleGridView() = _uiState.update { it.copy(isGridView = !it.isGridView) }
    fun setSearchQuery(q: String) = _uiState.update { it.copy(searchQuery = q) }
    fun setSortMode(mode: FilesSortMode) = _uiState.update { it.copy(sortMode = mode) }

    fun toggleSelect(id: String) {
        _uiState.update { s ->
            val next = if (id in s.selectedIds) s.selectedIds - id else s.selectedIds + id
            s.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _uiState.update { s -> s.copy(selectedIds = s.filteredItems.map { it.id }.toSet()) }
    }

    fun clearSelection() = _uiState.update { it.copy(selectedIds = emptySet()) }

    fun createFolder(name: String) {
        val dir = _uiState.value.currentLocalDir ?: fileRepository.getAppReceivedDirectory()
        viewModelScope.launch {
            val res = fileRepository.createFolder(dir, name)
            res.onSuccess {
                _uiState.update { it.copy(message = "Created folder '$name'") }
                openDirectory(dir)
            }.onFailure { err ->
                _uiState.update { it.copy(message = err.message) }
            }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        val path = item.path ?: return
        viewModelScope.launch {
            fileRepository.renameLocalFile(File(path), newName)
                .onSuccess {
                    _uiState.update { it.copy(message = "Renamed to $newName") }
                    refreshCurrent()
                }
                .onFailure { err -> _uiState.update { it.copy(message = err.message) } }
        }
    }

    fun copySelectedToReceived() {
        val selected = _uiState.value.items.filter { it.id in _uiState.value.selectedIds && it.path != null }
        val dest = fileRepository.getAppReceivedDirectory()
        viewModelScope.launch {
            var count = 0
            selected.forEach { item ->
                if (fileRepository.copyLocalFile(File(item.path!!), dest).isSuccess) count++
            }
            _uiState.update { it.copy(message = "Copied $count item(s) to LocalShare/Received", selectedIds = emptySet()) }
            refreshCurrent()
        }
    }

    fun moveSelectedToSent() {
        val selected = _uiState.value.items.filter { it.id in _uiState.value.selectedIds && it.path != null }
        val dest = fileRepository.getAppSentDirectory()
        viewModelScope.launch {
            var count = 0
            selected.forEach { item ->
                if (fileRepository.moveLocalFile(File(item.path!!), dest).isSuccess) count++
            }
            _uiState.update { it.copy(message = "Moved $count item(s) to LocalShare/Sent", selectedIds = emptySet()) }
            refreshCurrent()
        }
    }

    fun deleteSelected() {
        val selected = _uiState.value.items.filter { it.id in _uiState.value.selectedIds && it.path != null }
        viewModelScope.launch {
            var deleted = 0
            selected.forEach { item ->
                if (fileRepository.deleteLocalFile(File(item.path!!))) deleted++
            }
            _uiState.update { it.copy(message = "Deleted $deleted item(s)", selectedIds = emptySet()) }
            refreshCurrent()
        }
    }

    fun scanDuplicates() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val dupes = fileRepository.findDuplicates(_uiState.value.items)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    duplicates = dupes,
                    message = if (dupes.isEmpty()) "No duplicate files detected in this folder" else "Found ${dupes.size} duplicate group(s)"
                )
            }
        }
    }

    fun computeItemSha256(item: FileItem) {
        _uiState.update { it.copy(computedSha256 = "Computing...") }
        viewModelScope.launch {
            val hash = runCatching { fileRepository.computeSha256(item.uriString) }.getOrElse { "Unavailable" }
            _uiState.update { it.copy(computedSha256 = hash) }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private fun refreshCurrent() {
        val dir = _uiState.value.currentLocalDir
        val saf = _uiState.value.customSafTreeUri
        when {
            saf != null -> openSafFolder(saf)
            dir != null -> openDirectory(dir)
            else -> loadSection(_uiState.value.activeCategory)
        }
    }
}
