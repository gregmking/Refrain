package com.gregmking.tune.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.tune.core.design.ThemeMode
import com.gregmking.tune.library.LibraryRepository
import com.gregmking.tune.library.db.FolderEntity
import com.gregmking.tune.library.scan.ScanState
import com.gregmking.tune.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val folders: StateFlow<List<FolderEntity>?> = library.folders.state(null)
    val lastSyncedAt: StateFlow<Long?> = library.lastSyncedAt.state(null)
    val scan: StateFlow<ScanState> = library.scanState
    val themeMode: StateFlow<ThemeMode> = settings.themeMode.state(ThemeMode.System)
    val normalizeVolume: StateFlow<Boolean> = settings.normalizeVolume.state(false)

    fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    fun rescan() = library.rescan()
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settings.setThemeMode(mode) }
    fun setNormalizeVolume(on: Boolean) = viewModelScope.launch { settings.setNormalizeVolume(on) }

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}
