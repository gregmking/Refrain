package com.gregmking.refrain.feature.settings

import com.gregmking.refrain.feature.lyrics.LyricsFolder
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryStats(val songs: Int, val albums: Int, val artists: Int, val durationMs: Long)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val playback: PlayerConnection,
    private val lyricsFolder: LyricsFolder,
) : ViewModel() {
    /** The folder .lrc files are read from, if the user granted one. */
    val lyricsFiles: StateFlow<Uri?> = lyricsFolder.uri
    fun setLyricsFolder(tree: Uri) = lyricsFolder.set(tree)
    fun clearLyricsFolder() = lyricsFolder.clear()

    val folders: StateFlow<List<FolderEntity>?> = library.folders.state(null)
    val lastSyncedAt: StateFlow<Long?> = library.lastSyncedAt.state(null)
    val scan: StateFlow<ScanState> = library.scanState
    val themeMode: StateFlow<ThemeMode> = settings.themeMode.state(ThemeMode.System)
    val normalizeVolume: StateFlow<Boolean> = settings.normalizeVolume.state(false)
    val lyricsOnline: StateFlow<Boolean> = settings.lyricsOnline.state(true)
    val crossfadeSeconds: StateFlow<Int> = settings.crossfadeSeconds.state(0)

    /** Songs, albums, artists and total length of the library, for Settings › Library. */
    val stats: StateFlow<LibraryStats?> = combine(library.songs, library.albums, library.artists) { s, al, ar ->
        LibraryStats(s.size, al.size, ar.size, s.sumOf { it.durationMs })
    }.flowOn(Dispatchers.Default).state(null)

    fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    fun rescan() = library.rescan()
    fun audioSession(): Int = playback.audioSession()
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settings.setThemeMode(mode) }
    fun setNormalizeVolume(on: Boolean) = viewModelScope.launch { settings.setNormalizeVolume(on) }
    fun setLyricsOnline(on: Boolean) = viewModelScope.launch { settings.setLyricsOnline(on) }
    fun setCrossfadeSeconds(seconds: Int) = viewModelScope.launch { settings.setCrossfadeSeconds(seconds) }

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}
