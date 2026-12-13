package com.gregmking.refrain.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Lists are null until the database answers, so screens can tell "loading" from "empty". */
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    val artists: StateFlow<List<ArtistEntity>?> = library.artists.state(null)
    val albums: StateFlow<List<AlbumEntity>?> = library.albums.state(null)
    val songs: StateFlow<List<SongEntity>?> = library.songs.state(null)
    val scan: StateFlow<ScanState> = library.scanState
    val albumsAsGrid: StateFlow<Boolean> = settings.albumsAsGrid.state(true)

    fun setAlbumsAsGrid(grid: Boolean) = viewModelScope.launch { settings.setAlbumsAsGrid(grid) }

    fun smallArt(artKey: String?): File? = library.smallArt(artKey)

    /** Every tab's Shuffle shuffles the whole library. */
    fun shuffleAll() = playback.play(PlayContext.AllSongs, shuffle = true)
    fun playSong(id: Long) = playback.play(PlayContext.AllSongs, startSongId = id)

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T) =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}
