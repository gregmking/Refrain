package com.gregmking.refrain.feature.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.SearchResults
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.library.db.PlaylistSummary
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.GenreSummary
import com.gregmking.refrain.library.model.Genres
import com.gregmking.refrain.library.model.TagNormalizer
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.io.File
import javax.inject.Inject

data class SearchUi(
    val query: String,
    val results: SearchResults,
    val genres: List<GenreSummary> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
) {
    val isEmpty get() = results.isEmpty && genres.isEmpty() && playlists.isEmpty()
}

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val library: LibraryRepository,
    userData: UserDataRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    // Few enough to match in memory: grouped once when search first opens, then kept up to date.
    // Lazy, as this view model lives as long as the app's main screen, not just while searching.
    private val genres by lazy {
        library.songsWithGenre.map(Genres::summaries).flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }
    private val playlists by lazy { userData.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, null) }

    /** A song found by search plays within its album, from that song. */
    fun playSong(song: SongEntity) = playback.play(PlayContext.Album(song.albumId), startSongId = song.id)

    val field = TextFieldState()

    val ui: StateFlow<SearchUi> = snapshotFlow { field.text.toString().trim() }
        .distinctUntilChanged()
        .debounce { if (it.isEmpty()) 0 else 120 } // results update as you type, without querying every keystroke
        .onStart {
            // Start grouping genres when search opens, so it's done before the first query.
            genres
            playlists
        }
        .mapLatest { q ->
            if (q.isEmpty()) return@mapLatest SearchUi("", SearchResults.Empty)
            val words = TagNormalizer.searchWords(q)
            fun matches(name: String) = words.isNotEmpty() && TagNormalizer.searchKey(name).let { key -> words.all { it in key } }
            SearchUi(
                q,
                library.search(q),
                genres = genres.filterNotNull().first().filter { matches(it.name) },
                playlists = playlists.filterNotNull().first().filter { matches(it.playlist.name) },
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUi("", SearchResults.Empty))

    /** Shared album covers by album id, ready on the first frame. */
    val covers: StateFlow<Covers> = library.covers

    fun smallArt(key: String?): File? = library.smallArt(key)
}
