package com.gregmking.refrain.feature.playlists

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.di.ApplicationScope
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.PlaylistSlot
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.ImportResult
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.PlaylistImporter
import com.gregmking.refrain.library.SmartList
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.db.PlaylistEntity
import com.gregmking.refrain.library.db.PlaylistSummary
import com.gregmking.refrain.library.db.PlaylistTrack
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.Genres
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The Playlists tab, and adding to playlists from anywhere. Lives for the shell so counts and
 * playlists are already loaded when the user switches to the tab, with nothing popping in late.
 */
@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
    private val importer: PlaylistImporter,
) : ViewModel() {
    val playlists: StateFlow<List<PlaylistSummary>?> = userData.playlists.eagerState(null)
    /** Song counts for the smart lists, by list; null until loaded. */
    val smartCounts: StateFlow<Map<SmartList, Int>?> = combine(
        SmartList.entries.map { list -> userData.songCount(list).distinctUntilChanged().map { list to it } },
    ) { it.toMap() }.eagerState(null)
    val genreCount: StateFlow<Int?> = library.rawGenres.map(Genres::count).distinctUntilChanged()
        .flowOn(Dispatchers.Default).eagerState(null)
    val covers: StateFlow<Covers> = library.covers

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

    /** [then] gets the removed song's id, for [undoRemove]. */
    fun remove(slot: PlaylistSlot, then: (Long) -> Unit) = viewModelScope.launch {
        userData.removeFromPlaylist(slot.playlistId, slot.position)?.let(then)
    }

    fun undoRemove(slot: PlaylistSlot, songId: Long) = viewModelScope.launch {
        userData.insertIntoPlaylist(slot.playlistId, slot.position, songId)
    }

    private suspend fun songIds(target: ActionTarget): List<Long> = when (target) {
        is ActionTarget.Song -> listOf(target.id)
        is ActionTarget.Album -> library.songsOn(target.id).first().map { it.id }
        is ActionTarget.Artist -> library.songsBy(target.id).first().map { it.id }
    }

    private fun <T> Flow<T>.eagerState(initial: T) = stateIn(viewModelScope, SharingStarted.Eagerly, initial)
}

/** A playlist's page; negative ids are the smart lists, which can't be edited. */
@HiltViewModel(assistedFactory = PlaylistViewModel.Factory::class)
class PlaylistViewModel @AssistedInject constructor(
    @Assisted val id: Long,
    @ApplicationScope private val appScope: CoroutineScope,
    private val library: LibraryRepository,
    private val userData: UserDataRepository,
    private val playback: PlayerConnection,
    private val files: PlaylistImporter,
) : ViewModel() {
    val smart: SmartList? = SmartList.of(id)
    private val context = PlayContext.Playlist(id)

    val playlist: StateFlow<PlaylistEntity?> = (if (smart == null) userData.playlist(id) else flowOf(null)).state(null)
    val tracks: StateFlow<List<PlaylistTrack>?> = (
        smart?.let { list -> userData.songs(list).map { songs -> songs.mapIndexed { i, s -> PlaylistTrack(s, i) } } }
            ?: userData.tracks(id)
        ).state(null)
    val editing: StateFlow<Boolean> = userData.editingPlaylists.map { id in it }.distinctUntilChanged().state(false)
    val covers: StateFlow<Covers> = library.covers
    /** All library songs, sorted by title, for the Add songs picker on editable playlists. */
    val librarySongs: StateFlow<List<SongEntity>> = (if (smart == null) library.songs else flowOf(emptyList())).state(emptyList())

    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    fun addSongs(songIds: List<Long>, then: (Int) -> Unit) = appScope.launch {
        val added = userData.addToPlaylist(id, songIds)
        withContext(Dispatchers.Main.immediate) { then(added) }
    }

    fun rename(name: String) = appScope.launch { userData.renamePlaylist(id, name) }
    fun delete() = appScope.launch { userData.deletePlaylist(id) }
    /** Saves the playlist's songs, in order, to the .m3u8 file the user created at [uri]. */
    fun export(uri: Uri, then: (Boolean, String?) -> Unit) = appScope.launch {
        val songs = smart?.let { userData.songs(it).first() } ?: userData.tracks(id).first().map { it.song }
        val name = if (smart == null) userData.playlistName(id) else null
        val ok = files.export(uri, songs)
        withContext(Dispatchers.Main.immediate) { then(ok, name) }
    }
    /** Saves a drag: [positions] are the shown tracks' stored positions, in their new order. */
    fun setOrder(positions: List<Int>, then: (Boolean) -> Unit = {}) = appScope.launch {
        val changed = userData.reorderPlaylist(id, positions)
        withContext(Dispatchers.Main.immediate) { then(changed) }
    }

    /** Removes the track at [position]; [then] receives the removed song id (or null) for [undoRemove]. */
    fun remove(position: Int, then: (Long?) -> Unit) = appScope.launch {
        val removed = userData.removeFromPlaylist(id, position)
        withContext(Dispatchers.Main.immediate) { then(removed) }
    }

    fun undoRemove(position: Int, songId: Long) = appScope.launch {
        userData.insertIntoPlaylist(id, position, songId)
    }

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(id: Long): PlaylistViewModel }
}
