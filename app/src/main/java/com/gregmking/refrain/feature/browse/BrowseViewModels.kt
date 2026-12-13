package com.gregmking.refrain.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.model.FolderListing
import com.gregmking.refrain.library.model.Folders
import com.gregmking.refrain.library.model.Genre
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
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.io.File
import javax.inject.Inject

/** Album covers by album id, for rows that show a song's or a genre's art. */
abstract class ArtViewModel(private val library: LibraryRepository) : ViewModel() {
    private val artByAlbum: StateFlow<Map<Long, String?>> =
        library.albums.map { a -> a.associate { it.id to it.artKey } }.state(emptyMap())

    fun art(albumId: Long?): File? = albumId?.let { artByAlbum.value[it] }?.let(library::smallArt)

    protected fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}

@HiltViewModel
class GenresViewModel @Inject constructor(library: LibraryRepository) : ArtViewModel(library) {
    // Worked out from the songs each time they change: a few thousand rows, off the main thread.
    val genres: StateFlow<List<Genre>?> = library.songs.map(Genres::all).flowOn(Dispatchers.Default).state(null)
}

@HiltViewModel(assistedFactory = GenreViewModel.Factory::class)
class GenreViewModel @AssistedInject constructor(
    @Assisted val id: Long,
    library: LibraryRepository,
    private val playback: PlayerConnection,
) : ArtViewModel(library) {
    val genre: StateFlow<Genre?> = library.songs.map { songs -> Genres.all(songs).firstOrNull { it.id == id } }
        .flowOn(Dispatchers.Default).state(null)

    private val context = PlayContext.Genre(id)
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    @AssistedFactory interface Factory { fun create(id: Long): GenreViewModel }
}

@HiltViewModel(assistedFactory = FolderViewModel.Factory::class)
class FolderViewModel @AssistedInject constructor(
    @Assisted val path: String,
    library: LibraryRepository,
    private val playback: PlayerConnection,
) : ArtViewModel(library) {
    /** The folder's contents, and how many songs are in it and below. */
    val listing: StateFlow<Pair<FolderListing, Int>?> = library.songs
        .map { songs -> Folders.list(songs, path) to songs.count { it.relativePath.startsWith(path) } }
        .flowOn(Dispatchers.Default).state(null)

    private val context = PlayContext.Folder(Folders.id(path))
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    @AssistedFactory interface Factory { fun create(path: String): FolderViewModel }
}
