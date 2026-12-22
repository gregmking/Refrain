package com.gregmking.refrain.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.scan.ScanState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(private val library: LibraryRepository) : ViewModel() {
    val folders: StateFlow<List<FolderEntity>?> =
        library.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val scan: StateFlow<ScanState> = library.scanState
    val setupStarted: StateFlow<Boolean> = library.setupScanStarted
    val setupFailed: StateFlow<Boolean> = library.setupScanFailed

    fun permissionChanged() = library.refreshPermission()
    fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    fun continueWithFolders() = library.finishFolderSetup()
    fun retrySetupScan() = library.finishFolderSetup()
    fun backToFolders() = library.cancelFolderSetup()
}
