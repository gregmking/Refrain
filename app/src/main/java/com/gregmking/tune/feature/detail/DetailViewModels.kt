package com.gregmking.tune.feature.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.tune.library.LibraryRepository
import com.gregmking.tune.library.db.AlbumEntity
import com.gregmking.tune.library.db.ArtistEntity
import com.gregmking.tune.library.db.SongEntity
import com.gregmking.tune.playback.PlayContext
import com.gregmking.tune.playback.PlayerConnection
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
    private val playback: PlayerConnection,
) : ViewModel() {
    private val context = PlayContext.Artist(id)
    fun play() = playback.play(context)
    fun shuffle() = playback.play(context, shuffle = true)
    fun playSong(songId: Long) = playback.play(context, startSongId = songId)

    val artist: StateFlow<ArtistEntity?> = library.artist(id).state(null)
    val albums: StateFlow<List<AlbumEntity>> = library.albumsBy(id).state(emptyList())
    val songs: StateFlow<List<SongEntity>> = library.songsBy(id).state(emptyList())

    fun smallArt(key: String?): File? = library.smallArt(key)
    fun largeArt(key: String?): File? = library.largeArt(key)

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

    fun largeArt(key: String?): File? = library.largeArt(key)

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    @AssistedFactory interface Factory { fun create(id: Long): AlbumViewModel }
}
