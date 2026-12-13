package com.gregmking.refrain.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.AlbumSort
import com.gregmking.refrain.library.model.ArtistSort
import com.gregmking.refrain.library.model.SongSort
import com.gregmking.refrain.library.model.Sorting
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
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
    val artistSort: StateFlow<ArtistSort> = settings.artistSort.state(ArtistSort.Name)
    val albumSort: StateFlow<AlbumSort> = settings.albumSort.state(AlbumSort.Title)
    val songSort: StateFlow<SongSort> = settings.songSort.state(SongSort.Title)

    // Sorted off the main thread: a library can be thousands of songs.
    val artists: StateFlow<List<ArtistEntity>?> = combine(library.artists, settings.artistSort, Sorting::artists)
        .flowOn(Dispatchers.Default).state(null)
    val albums: StateFlow<List<AlbumEntity>?> = combine(library.albums, library.songs, settings.albumSort) { albums, songs, sort ->
        Sorting.albums(albums, sort, if (sort == AlbumSort.DateAdded) Sorting.albumDatesAdded(songs) else emptyMap())
    }.flowOn(Dispatchers.Default).state(null)
    val songs: StateFlow<List<SongEntity>?> = combine(library.songs, settings.songSort, Sorting::songs)
        .flowOn(Dispatchers.Default).state(null)

    fun setArtistSort(sort: ArtistSort) = viewModelScope.launch { settings.setArtistSort(sort) }
    fun setAlbumSort(sort: AlbumSort) = viewModelScope.launch { settings.setAlbumSort(sort) }
    fun setSongSort(sort: SongSort) = viewModelScope.launch { settings.setSongSort(sort) }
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
