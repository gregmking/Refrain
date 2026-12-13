package com.gregmking.refrain.feature.playlists

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.PlaylistSlot
import com.gregmking.refrain.library.ImportResult
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.PlaylistImporter
import com.gregmking.refrain.library.SmartList
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.db.PlaylistEntity
import com.gregmking.refrain.library.db.PlaylistSummary
import com.gregmking.refrain.library.db.PlaylistTrack
import com.gregmking.refrain.library.model.Genres
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** The Playlists tab, and adding to playlists from anywhere. */
@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
    private val importer: PlaylistImporter,
) : ViewModel() {
    val playlists: StateFlow<List<PlaylistSummary>?> = userData.playlists.state(null)
    val likedCount: StateFlow<Int> = userData.songs(SmartList.Liked).map { it.size }.state(0)
    val genreCount: StateFlow<Int?> = library.songs.map { Genres.all(it).size }.flowOn(Dispatchers.Default).state(null)
    private val artByAlbum: StateFlow<Map<Long, String?>> = library.albums.map { a -> a.associate { it.id to it.artKey } }.state(emptyMap())

    fun art(albumId: Long?): File? = albumId?.let { artByAlbum.value[it] }?.let(library::smallArt)

    fun create(name: String, then: (Long) -> Unit = {}) = viewModelScope.launch { then(userData.createPlaylist(name)) }

    fun import(uri: Uri, then: (ImportResult?) -> Unit) = viewModelScope.launch { then(importer.import(uri)) }

    /** Adds a song, or every song of an album or artist. [then] gets how many were new to the playlist. */
    fun add(target: ActionTarget, playlistId: Long, then: (Int) -> Unit) = viewModelScope.launch {
        then(userData.addToPlaylist(playlistId, songIds(target)))
    }

    fun createWith(name: String, target: ActionTarget, then: () -> Unit) = viewModelScope.launch {
        userData.createPlaylist(name, songIds(target))
        then()
    }

    fun remove(slot: PlaylistSlot) = viewModelScope.launch { userData.removeFromPlaylist(slot.playlistId, slot.position) }

    private suspend fun songIds(target: ActionTarget): List<Long> = when (target) {
        is ActionTarget.Song -> listOf(target.id)
        is ActionTarget.Album -> library.songsOn(target.id).first().map { it.id }
        is ActionTarget.Artist -> library.songsBy(target.id).first().map { it.id }
    }

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}

/** A playlist's page; negative ids are the smart lists, which can't be edited. */
@HiltViewModel(assistedFactory = PlaylistViewModel.Factory::class)
class PlaylistViewModel @AssistedInject constructor(
    @Assisted val id: Long,
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    val smart: SmartList? = SmartList.of(id)
    private val context = PlayContext.Playlist(id)

    val playlist: StateFlow<PlaylistEntity?> = (if (smart == null) userData.playlist(id) else flowOf(null)).state(null)
    val tracks: StateFlow<List<PlaylistTrack>?> = (
        smart?.let { list -> userData.songs(list).map { songs -> songs.mapIndexed { i, s -> PlaylistTrack(s, i) } } }
            ?: userData.tracks(id)
        ).state(null)
    private val artByAlbum: StateFlow<Map<Long, String?>> = library.albums.map { a -> a.associate { it.id to it.artKey } }.state(emptyMap())

    fun art(albumId: Long): File? = artByAlbum.value[albumId]?.let(library::smallArt)

    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    fun rename(name: String) = viewModelScope.launch { userData.renamePlaylist(id, name) }
    fun delete() = viewModelScope.launch { userData.deletePlaylist(id) }
    fun setOrder(songIds: List<Long>) = viewModelScope.launch { userData.setPlaylistSongs(id, songIds) }

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(id: Long): PlaylistViewModel }
}
