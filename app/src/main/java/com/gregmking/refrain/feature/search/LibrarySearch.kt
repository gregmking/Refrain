package com.gregmking.refrain.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.AppBarWithSearch
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.RefrainSnackbarHost
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.rememberMagneticStackState
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.SongSwipeRow
import com.gregmking.refrain.feature.actions.LocalMediaActions
import kotlinx.coroutines.launch

/**
 * The search shared by the library tabs: Material's app bar with search on each tab, which expands
 * into a full-screen search view. One [state] and query for the whole app, so the bar a tab shows
 * and the view it opens stay in step.
 */
@Stable
class LibrarySearch(val state: SearchBarState, val field: TextFieldState)

val LocalLibrarySearch = staticCompositionLocalOf<LibrarySearch> { error("No LibrarySearch provided") }

/** The top of every library tab: the search bar, and Settings beside it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibrarySearchBar(onSettings: () -> Unit) {
    val search = LocalLibrarySearch.current
    AppBarWithSearch(
        state = search.state,
        inputField = { SearchField(search) },
        actions = {
            IconButton(onClick = onSettings, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(AppIcons.Settings), contentDescription = stringResource(R.string.settings))
            }
        },
        colors = SearchBarDefaults.appBarWithSearchColors(appBarContainerColor = Color.Transparent),
        // The tab already keeps clear of the status bar.
        windowInsets = WindowInsets(0),
    )
}

/**
 * The full-screen search view the bar expands into: Albums, Artists, Genres, Playlists and Songs
 * as you type. Picking a page to open collapses it first (see LibraryShell), and back returns to it.
 */
@Composable
fun LibrarySearchView(
    vm: SearchViewModel,
    snackbars: SnackbarHostState,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    onGenre: (Long) -> Unit,
    onPlaylist: (Long) -> Unit,
) {
    val search = LocalLibrarySearch.current
    ExpandedFullScreenSearchBar(state = search.state, inputField = { SearchField(search) }) {
        Box(Modifier.fillMaxSize()) {
            SearchResults(vm, onArtist, onAlbum, onGenre, onPlaylist)
            // The view covers the app, so messages from its actions ("Added to queue") show here.
            RefrainSnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** The query field, in both the bar and the view: back arrow and clear button while expanded. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchField(search: LibrarySearch) {
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val expanded = search.state.currentValue == SearchBarValue.Expanded
    SearchBarDefaults.InputField(
        textFieldState = search.field,
        searchBarState = search.state,
        onSearch = { keyboard?.hide() },
        placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = {
            if (expanded) {
                IconButton(onClick = { scope.launch { search.state.animateToCollapsed() } }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(AppIcons.ArrowBack), contentDescription = stringResource(R.string.back))
                }
            } else {
                Icon(painterResource(AppIcons.Search), contentDescription = null)
            }
        },
        trailingIcon = {
            AnimatedVisibility(
                visible = expanded && search.field.text.isNotEmpty(),
                enter = scaleIn(Motion.component(), initialScale = 0.7f) + fadeIn(Motion.fade()),
                exit = scaleOut(Motion.component(), targetScale = 0.7f) + fadeOut(Motion.fade()),
            ) {
                IconButton(onClick = { search.field.clearText() }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(AppIcons.Close), contentDescription = stringResource(R.string.clear))
                }
            }
        },
    )
}

@Composable
private fun SearchResults(
    vm: SearchViewModel,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    onGenre: (Long) -> Unit,
    onPlaylist: (Long) -> Unit,
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    val now = LocalNowPlaying.current
    val likedIds = LocalLikedIds.current
    val songStack = rememberMagneticStackState()
    val keyboard = LocalSoftwareKeyboardController.current
    val words = remember(ui.query) { queryWords(ui.query) }
    val hit = MaterialTheme.colorScheme.onSurface
    val r = ui.results

    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
        // The view already keeps its content clear of the system bars and keyboard.
        modifier = Modifier.fillMaxSize(),
    ) {
        if (r.albums.isNotEmpty()) {
            item(contentType = "title") { GroupTitle(stringResource(R.string.albums)) }
            item(contentType = "albums") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    items(r.albums, key = { it.id }) { a ->
                        // Small bottom corners, and captions inset, so the press ripple's shape never clips text.
                        Surface(shape = RoundedCornerShape(20.dp, 20.dp, 12.dp, 12.dp), color = Color.Transparent) {
                            Column(
                                Modifier
                                    .combinedClickable(
                                        onLongClickLabel = stringResource(R.string.more_options),
                                        onLongClick = {
                                            keyboard?.hide()
                                            actions(ActionTarget.Album(a.id, a.artistId, a.title, a.artistName, vm.smallArt(a.artKey)))
                                        },
                                    ) { keyboard?.hide(); onAlbum(a.id) }
                                    .width(128.dp)
                                    .padding(bottom = 8.dp),
                            ) {
                                CoverArt(vm.smallArt(a.artKey), RoundedCornerShape(20.dp), 128.dp)
                                Text(
                                    highlight(a.title, words, hit),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
                                )
                                Text(
                                    a.artistName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        if (r.artists.isNotEmpty()) {
            item(contentType = "title") { GroupTitle(stringResource(R.string.artists)) }
            itemsIndexed(r.artists, key = { _, a -> "artist-${a.id}" }) { i, a ->
                MediaRow(
                    title = highlight(a.name, words, hit),
                    subtitle = null,
                    index = i, count = r.artists.size,
                    onClick = { keyboard?.hide(); onArtist(a.id) },
                    onLongClick = { keyboard?.hide(); actions(ActionTarget.Artist(a.id, a.name, vm.smallArt(a.artKey))) },
                    art = vm.smallArt(a.artKey), circleArt = true, artSize = 44.dp,
                )
            }
        }
        if (ui.genres.isNotEmpty()) {
            item(contentType = "title") { GroupTitle(stringResource(R.string.genres)) }
            itemsIndexed(ui.genres, key = { _, g -> "genre-${g.id}" }) { i, g ->
                MediaRow(
                    title = highlight(g.name, words, hit),
                    subtitle = AnnotatedString(count(R.plurals.song_count, g.songCount)),
                    index = i, count = ui.genres.size,
                    onClick = { keyboard?.hide(); onGenre(g.id) },
                    art = covers[g.coverAlbumId], artSize = 44.dp,
                )
            }
        }
        if (ui.playlists.isNotEmpty()) {
            item(contentType = "title") { GroupTitle(stringResource(R.string.playlists)) }
            itemsIndexed(ui.playlists, key = { _, p -> "playlist-${p.playlist.id}" }) { i, p ->
                MediaRow(
                    title = highlight(p.playlist.name, words, hit),
                    subtitle = AnnotatedString(count(R.plurals.song_count, p.songCount)),
                    index = i, count = ui.playlists.size,
                    onClick = { keyboard?.hide(); onPlaylist(p.playlist.id) },
                    art = p.firstAlbumId?.let { covers[it] }, artSize = 44.dp,
                )
            }
        }
        if (r.songs.isNotEmpty()) {
            item(contentType = "title") { GroupTitle(stringResource(R.string.songs)) }
            itemsIndexed(r.songs, key = { _, s -> "song-${s.id}" }) { i, s ->
                val plainSubtitle = stringResource(R.string.two_parts, s.artist, s.album)
                val art = covers[s.albumId]
                val target = ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, plainSubtitle, art)
                SongSwipeRow(target, songStack, i, r.songs.size) { shape ->
                    MediaRow(
                        title = highlight(s.title, words, hit),
                        subtitle = highlight(plainSubtitle, words, hit),
                        index = i, count = r.songs.size,
                        onClick = { keyboard?.hide(); vm.playSong(s) },
                        onLongClick = { keyboard?.hide(); actions(target) },
                        art = art, artSize = 44.dp,
                        current = now.isCurrent(s.id), playing = now.playing, liked = s.id in likedIds,
                        shape = shape,
                    )
                }
            }
        }
        if (ui.query.isNotEmpty() && ui.isEmpty) {
            item {
                Text(
                    stringResource(R.string.search_no_results, ui.query),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 64.dp),
                )
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 12.dp, top = 20.dp, bottom = 12.dp).semantics { heading() },
    )
}
