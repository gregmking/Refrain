package com.gregmking.refrain.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.model.FolderListing
import com.gregmking.refrain.library.model.Folders
import com.gregmking.refrain.library.model.Genre
import com.gregmking.refrain.library.model.GenreSummary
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
import javax.inject.Inject

/** Album covers by album id, for rows that show a song's or a genre's art. */
abstract class ArtViewModel(library: LibraryRepository) : ViewModel() {
    val covers: StateFlow<Covers> = library.covers

    protected fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}

/** A lookup's answer, so "not found" ([value] null) can be told apart from "still loading" (no answer yet). */
data class Found<T>(val value: T)

@HiltViewModel
class GenresViewModel @Inject constructor(library: LibraryRepository) : ArtViewModel(library) {
    // Only songs with a genre tag are loaded, and grouped off the main thread.
    val genres: StateFlow<List<GenreSummary>?> = library.songsWithGenre.map(Genres::summaries).flowOn(Dispatchers.Default).state(null)
}

@HiltViewModel(assistedFactory = GenreViewModel.Factory::class)
class GenreViewModel @AssistedInject constructor(
    @Assisted val id: Long,
    library: LibraryRepository,
    private val playback: PlayerConnection,
) : ArtViewModel(library) {
    /** Null while loading; then the genre, or [Found.value] null if no song has it any more. */
    val genre: StateFlow<Found<Genre?>?> = library.songsWithGenre.map { songs -> Found(Genres.one(songs, id)) }
        .flowOn(Dispatchers.Default).state(null)

    private val context = PlayContext.Genre(id)
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    @AssistedFactory interface Factory { fun create(id: Long): GenreViewModel }
}

/** [total], [durationMs] and [coverAlbumId] take in everything in the folder and below. */
data class FolderPage(val path: String, val listing: FolderListing, val total: Int, val durationMs: Long = 0, val coverAlbumId: Long? = null)

@HiltViewModel(assistedFactory = FolderViewModel.Factory::class)
class FolderViewModel @AssistedInject constructor(
    @Assisted val path: String,
    library: LibraryRepository,
    private val playback: PlayerConnection,
) : ArtViewModel(library) {
    /** The folder shown (the top skips past a lone folder), its contents, and how many songs are in it and below. */
    val page: StateFlow<FolderPage?> = library.songsUnderFolder(path)
        .map { songs ->
            val shown = if (path.isEmpty()) Folders.top(songs) else path
            val under = songs.filter { it.relativePath.startsWith(shown) }
            FolderPage(shown, Folders.list(songs, shown), under.size, under.sumOf { it.durationMs }, Folders.firstSong(under)?.albumId)
        }
        .flowOn(Dispatchers.Default).state(null)

    private fun context() = PlayContext.Folder(Folders.id(page.value?.path ?: path))
    fun play() = playback.play(context())
    fun shuffle() = playback.play(context(), shuffle = true)
    fun playSong(songId: Long) = playback.play(context(), startSongId = songId)

    @AssistedFactory interface Factory { fun create(path: String): FolderViewModel }
}
