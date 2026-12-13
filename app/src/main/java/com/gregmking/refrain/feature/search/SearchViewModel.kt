package com.gregmking.refrain.feature.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.SearchResults
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.io.File
import javax.inject.Inject

data class SearchUi(val query: String, val results: SearchResults)

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    /** A song found by search plays within its album, from that song. */
    fun playSong(song: SongEntity) = playback.play(PlayContext.Album(song.albumId), startSongId = song.id)

    val field = TextFieldState()

    val ui: StateFlow<SearchUi> = snapshotFlow { field.text.toString().trim() }
        .distinctUntilChanged()
        .debounce { if (it.isEmpty()) 0 else 120 } // results update as you type, without querying every keystroke
        .mapLatest { q -> SearchUi(q, library.search(q)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUi("", SearchResults.Empty))

    /** Album id -> cover key, for song results. */
    val albumArt: StateFlow<Map<Long, String?>> = library.albums
        .map { list -> list.associate { it.id to it.artKey } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun smallArt(key: String?): File? = library.smallArt(key)
}
