package com.gregmking.refrain.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.core.ui.sectionLetter
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.AlbumSort
import com.gregmking.refrain.library.model.ArtistSort
import com.gregmking.refrain.library.model.SongSort
import com.gregmking.refrain.library.model.Sorting
import com.gregmking.refrain.library.model.TagNormalizer
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** Songs list items: letter headers between alphabetical groups, built off the main thread. */
sealed interface SongItem {
    data class Header(val letter: String) : SongItem
    data class Row(val song: SongEntity, val index: Int, val count: Int, val letter: String?) : SongItem
}

/** Pre-grouped songs list and song count for the Songs tab. */
data class SongsPage(val songCount: Int, val items: List<SongItem>)

/**
 * Lists are null until the database answers, so screens can tell "loading" from "empty".
 * Eagerly started for the shell so switching between Artists, Albums and Songs never waits on a
 * cold first query.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    val artistSort: StateFlow<ArtistSort> = settings.artistSort.eagerState(ArtistSort.Name)
    val albumSort: StateFlow<AlbumSort> = settings.albumSort.eagerState(AlbumSort.Title)
    val songSort: StateFlow<SongSort> = settings.songSort.eagerState(SongSort.Title)

    // Sorted and grouped off the main thread: a library can be thousands of songs.
    val artists: StateFlow<List<ArtistEntity>?> = combine(library.artists, settings.artistSort, Sorting::artists)
        .flowOn(Dispatchers.Default).eagerState(null)
    val albums: StateFlow<List<AlbumEntity>?> = settings.albumSort.flatMapLatest { sort ->
        if (sort == AlbumSort.DateAdded) {
            combine(library.albums, library.albumDatesAdded) { albums, dates -> Sorting.albums(albums, sort, dates) }
        } else {
            library.albums.map { albums -> Sorting.albums(albums, sort, emptyMap()) }
        }
    }.flowOn(Dispatchers.Default).eagerState(null)
    val songsPage: StateFlow<SongsPage?> = combine(library.songs, settings.songSort) { songs, sort ->
        val sorted = Sorting.songs(songs, sort)
        SongsPage(sorted.size, buildSongItems(sorted, sort))
    }.flowOn(Dispatchers.Default).eagerState(null)

    val covers: StateFlow<Covers> = library.covers

    fun setArtistSort(sort: ArtistSort) = viewModelScope.launch { settings.setArtistSort(sort) }
    fun setAlbumSort(sort: AlbumSort) = viewModelScope.launch { settings.setAlbumSort(sort) }
    fun setSongSort(sort: SongSort) = viewModelScope.launch { settings.setSongSort(sort) }
    val scan: StateFlow<ScanState> = library.scanState
    val albumsAsGrid: StateFlow<Boolean> = settings.albumsAsGrid.eagerState(true)

    fun setAlbumsAsGrid(grid: Boolean) = viewModelScope.launch { settings.setAlbumsAsGrid(grid) }

    fun smallArt(artKey: String?): File? = library.smallArt(artKey)

    /** Every tab's Shuffle shuffles the whole library. */
    fun shuffleAll() = playback.play(PlayContext.AllSongs, shuffle = true)
    fun playSong(id: Long) = playback.play(PlayContext.AllSongs, startSongId = id)

    private fun <T> Flow<T>.eagerState(initial: T) = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    private fun buildSongItems(list: List<SongEntity>, sort: SongSort): List<SongItem> = buildList {
        if (sort == SongSort.DateAdded) {
            list.forEachIndexed { i, s -> add(SongItem.Row(s, i, list.size, null)) }
        } else {
            list.groupBy { s ->
                when (sort) {
                    SongSort.Artist -> sectionLetter(TagNormalizer.sortKey(s.artist))
                    SongSort.Album -> sectionLetter(TagNormalizer.sortKey(s.album))
                    else -> sectionLetter(s.sortTitle)
                }
            }.forEach { (letter, group) ->
                add(SongItem.Header(letter))
                group.forEachIndexed { i, s -> add(SongItem.Row(s, i, group.size, letter)) }
            }
        }
    }
}
