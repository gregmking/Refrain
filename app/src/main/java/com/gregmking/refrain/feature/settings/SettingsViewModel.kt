package com.gregmking.refrain.feature.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.feature.lyrics.LyricsFolder
import com.gregmking.refrain.library.Backup
import com.gregmking.refrain.library.BackupContents
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.ListeningHistory
import com.gregmking.refrain.library.RestoreResult
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.db.LibraryStats
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.settings.SettingsRepository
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
    private val playback: PlayerConnection,
    private val lyricsFolder: LyricsFolder,
    private val history: ListeningHistory,
    private val backup: Backup,
) : ViewModel() {
    /** Saves the backup to [uri]; [then] gets what it holds, or null on failure. */
    fun backUp(uri: Uri, then: (BackupContents?) -> Unit) = viewModelScope.launch { then(backup.export(uri)) }

    /**
     * Restores the backup in [uri], switching folders as the file had them (which rescans);
     * [then] gets what was added, or null if it isn't a backup file.
     */
    fun restore(uri: Uri, then: (RestoreResult?) -> Unit) = viewModelScope.launch {
        val result = backup.import(uri)
        result?.folderChanges?.forEach { library.setFolderEnabled(it.path, it.enabled) }
        then(result)
    }

    /** Saves the listening history to [uri]; [then] gets how many listens, or null on failure. */
    fun exportHistory(uri: Uri, then: (Int?) -> Unit) = viewModelScope.launch { then(history.export(uri)) }

    /** Adds the listens in [uri]; [then] gets how many were new, or null if it isn't a history file. */
    fun importHistory(uri: Uri, then: (Int?) -> Unit) = viewModelScope.launch { then(history.import(uri)) }

    /** The folder .lrc files are read from, if the user granted one. */
    val lyricsFiles: StateFlow<Uri?> = lyricsFolder.uri
    fun setLyricsFolder(tree: Uri) = lyricsFolder.set(tree)
    fun clearLyricsFolder() = lyricsFolder.clear()

    val folders: StateFlow<List<FolderEntity>?> = library.folders.state(null)
    val lastSyncedAt: StateFlow<Long?> = library.lastSyncedAt.state(null)
    val scan: StateFlow<ScanState> = library.scanState
    val themeMode: StateFlow<ThemeMode> = settings.themeMode.state(ThemeMode.System)
    val matchCoverBrightness: StateFlow<Boolean> = settings.matchCoverBrightness.state(false)
    val normalizeVolume: StateFlow<Boolean> = settings.normalizeVolume.state(false)
    val lyricsOnline: StateFlow<Boolean> = settings.lyricsOnline.state(true)
    val crossfadeSeconds: StateFlow<Int> = settings.crossfadeSeconds.state(0)

    /** Songs, albums, artists and total length of the library, for Settings › Library. */
    val stats: StateFlow<LibraryStats?> = library.stats.state(null)

    fun setFolderEnabled(path: String, enabled: Boolean) = library.setFolderEnabled(path, enabled)
    fun rescan() = library.rescan()
    fun audioSession(): Int = playback.audioSession()
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settings.setThemeMode(mode) }
    fun setMatchCoverBrightness(on: Boolean) = viewModelScope.launch { settings.setMatchCoverBrightness(on) }
    fun setNormalizeVolume(on: Boolean) = viewModelScope.launch { settings.setNormalizeVolume(on) }
    fun setLyricsOnline(on: Boolean) = viewModelScope.launch { settings.setLyricsOnline(on) }
    fun setCrossfadeSeconds(seconds: Int) = viewModelScope.launch { settings.setCrossfadeSeconds(seconds) }

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}
