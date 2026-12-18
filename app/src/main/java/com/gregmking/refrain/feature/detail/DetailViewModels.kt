package com.gregmking.refrain.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.io.File

@HiltViewModel(assistedFactory = ArtistViewModel.Factory::class)
class ArtistViewModel @AssistedInject constructor(
    @Assisted id: Long,
    private val library: LibraryRepository,
    userData: UserDataRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    private val context = PlayContext.Artist(id)
    private val likedContext = PlayContext.LikedByArtist(id)
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)
    /** Plays the artist's liked songs from this one, as the full liked page would. */
    fun playLiked(songId: Long) = playback.play(likedContext, startSongId = songId)

    val artist: StateFlow<ArtistEntity?> = library.artist(id).state(null)
    val albums: StateFlow<List<AlbumEntity>> = library.albumsBy(id).state(emptyList())
    val songs: StateFlow<List<SongEntity>> = library.songsBy(id).state(emptyList())
    /** The artist's liked songs, most recently liked first. */
    val liked: StateFlow<List<SongEntity>> = userData.likedBy(id).state(emptyList())

    fun smallArt(key: String?): File? = library.smallArt(key)

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(id: Long): ArtistViewModel }
}

@HiltViewModel(assistedFactory = AlbumViewModel.Factory::class)
class AlbumViewModel @AssistedInject constructor(
    @Assisted id: Long,
    private val library: LibraryRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    private val context = PlayContext.Album(id)
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    val album: StateFlow<AlbumEntity?> = library.album(id).state(null)
    val songs: StateFlow<List<SongEntity>> = library.songsOn(id).state(emptyList())

    fun smallArt(key: String?): File? = library.smallArt(key)

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(id: Long): AlbumViewModel }
}

@HiltViewModel(assistedFactory = ArtistLikedViewModel.Factory::class)
class ArtistLikedViewModel @AssistedInject constructor(
    @Assisted artistId: Long,
    private val library: LibraryRepository,
    userData: UserDataRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    private val context = PlayContext.LikedByArtist(artistId)
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    val artist: StateFlow<ArtistEntity?> = library.artist(artistId).state(null)
    /** Most recently liked first; null until loaded. */
    val songs: StateFlow<List<SongEntity>?> = userData.likedBy(artistId).state(null)
    val covers: StateFlow<Covers> = library.covers

    fun smallArt(key: String?): File? = library.smallArt(key)

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(artistId: Long): ArtistLikedViewModel }
}

/** The order of an artist's album grid. */
enum class ArtistAlbumOrder { Newest, Oldest, Title }

@HiltViewModel(assistedFactory = ArtistAlbumsViewModel.Factory::class)
class ArtistAlbumsViewModel @AssistedInject constructor(
    @Assisted artistId: Long,
    private val library: LibraryRepository,
) : ViewModel() {
    val artist: StateFlow<ArtistEntity?> = library.artist(artistId).state(null)
    /** Newest first, undated last; null until loaded. */
    val albums: StateFlow<List<AlbumEntity>?> = library.albumsBy(artistId).state(null)

    fun smallArt(key: String?): File? = library.smallArt(key)

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(artistId: Long): ArtistAlbumsViewModel }
}

/** Undated albums stay last in both year orders. */
fun List<AlbumEntity>.ordered(order: ArtistAlbumOrder): List<AlbumEntity> = when (order) {
    ArtistAlbumOrder.Newest -> sortedWith(compareBy<AlbumEntity>({ it.year == null }, { -(it.year ?: 0) }, { it.sortTitle }))
    ArtistAlbumOrder.Oldest -> sortedWith(compareBy<AlbumEntity>({ it.year == null }, { it.year ?: 0 }, { it.sortTitle }))
    ArtistAlbumOrder.Title -> sortedBy { it.sortTitle }
}
