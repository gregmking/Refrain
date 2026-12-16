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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.motion.rememberResponsiveFling
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions

/** Search: field in a tonal bar, then Albums, Artists, Genres, Playlists and Songs as you type. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    onGenre: (Long) -> Unit,
    onPlaylist: (Long) -> Unit,
    vm: SearchViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    val now = LocalNowPlaying.current
    val likedIds = LocalLikedIds.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    val words = remember(ui.query) { queryWords(ui.query) }
    val hit = MaterialTheme.colorScheme.onSurface
    val r = ui.results

    Column(Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .fillMaxWidth()
                    .height(72.dp)
                    .padding(start = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(AppIcons.ArrowBack), contentDescription = stringResource(R.string.back)) }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                    if (vm.field.text.isEmpty()) {
                        Text(stringResource(R.string.search_hint), style = MaterialTheme.typography.bodyLarge.copy(fontSize = MaterialTheme.typography.titleLarge.fontSize), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BasicTextField(
                        state = vm.field,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = MaterialTheme.typography.titleLarge.fontSize,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                AnimatedVisibility(
                    visible = vm.field.text.isNotEmpty(),
                    enter = scaleIn(Motion.component(), initialScale = 0.7f) + fadeIn(Motion.fade()),
                    exit = scaleOut(Motion.component(), targetScale = 0.7f) + fadeOut(Motion.fade()),
                ) {
                    IconButton(
                        onClick = { vm.field.clearText(); focus.requestFocus(); keyboard?.show() },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(painterResource(AppIcons.Close), contentDescription = stringResource(R.string.clear))
                    }
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
            flingBehavior = rememberResponsiveFling(),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal).union(WindowInsets.ime)),
        ) {
            if (r.albums.isNotEmpty()) {
                item(contentType = "title") { GroupTitle(stringResource(R.string.albums)) }
                item(contentType = "albums") {
                    LazyRow(flingBehavior = rememberResponsiveFling(), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                        items(r.albums, key = { it.id }) { a ->
                            // Small bottom corners, and captions inset, so the press ripple's shape never clips text.
                            Surface(shape = RoundedCornerShape(20.dp, 20.dp, 12.dp, 12.dp), color = androidx.compose.ui.graphics.Color.Transparent) {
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
                    MediaRow(
                        title = highlight(s.title, words, hit),
                        subtitle = highlight(plainSubtitle, words, hit),
                        index = i, count = r.songs.size,
                        onClick = { keyboard?.hide(); vm.playSong(s) },
                        onLongClick = {
                            keyboard?.hide()
                            actions(
                                ActionTarget.Song(
                                    s.id, s.albumId, s.artistId, s.title,
                                    plainSubtitle, art,
                                ),
                            )
                        },
                        art = art, artSize = 44.dp,
                        current = now.isCurrent(s.id), playing = now.playing, liked = s.id in likedIds,
                    )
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
