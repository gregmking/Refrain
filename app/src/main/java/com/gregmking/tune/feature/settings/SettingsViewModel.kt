package com.gregmking.tune.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.tune.library.LibraryRepository
import com.gregmking.tune.library.db.FolderEntity
import com.gregmking.tune.library.scan.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(private val library: LibraryRepository) : ViewModel() {
    val folders: StateFlow<List<FolderEntity>?> =
        library.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val lastSyncedAt: StateFlow<Long?> =
        library.lastSyncedAt.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val scan: StateFlow<ScanState> = library.scanState

    fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    fun rescan() = library.rescan()
}
