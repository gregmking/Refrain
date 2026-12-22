package com.gregmking.refrain.feature.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MagneticStackState
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.PlayShuffleButtons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.rememberMagneticStackState
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.actions.SongSwipeRow
import com.gregmking.refrain.feature.detail.DetailScaffold
import com.gregmking.refrain.feature.detail.loadingItem
import com.gregmking.refrain.feature.playlists.IconTile
import com.gregmking.refrain.feature.playlists.PlaylistArt
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.Folders
import java.io.File

/** Every genre in the library, each with its song count. */
@Composable
fun GenresScreen(contentPadding: PaddingValues, onBack: () -> Unit, onGenre: (Long) -> Unit, vm: GenresViewModel = hiltViewModel()) {
    val genres by vm.genres.collectAsStateWithLifecycle()
    val list = genres.orEmpty()
    val covers by vm.covers.collectAsStateWithLifecycle()
    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            PageHeader(
                tile = { IconTile(AppIcons.Genre, 160.dp) },
                title = stringResource(R.string.genres),
                subtitle = genres?.let { count(R.plurals.genre_count, it.size) },
                empty = if (genres != null && list.isEmpty()) stringResource(R.string.no_genres) else null,
            )
        }
        loadingItem(genres == null)
        itemsIndexed(list, key = { _, g -> g.id }) { i, g ->
            MediaRow(
                title = g.name,
                subtitle = count(R.plurals.song_count, g.songCount),
                index = i,
                count = list.size,
                onClick = { onGenre(g.id) },
                showArt = false,
                leading = { PlaylistArt(covers[g.coverAlbumId], 56.dp) },
                modifier = Modifier.animateItem(fadeInSpec = Motion.fade(), placementSpec = null, fadeOutSpec = null).padding(horizontal = 12.dp),
            )
        }
    }
}

/** One genre's songs, by artist and album, with Play and Shuffle. */
@Composable
fun GenreScreen(
    id: Long,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    vm: GenreViewModel = hiltViewModel<GenreViewModel, GenreViewModel.Factory>(key = "genre-$id") { it.create(id) },
) {
    val found by vm.genre.collectAsStateWithLifecycle()
    val genre = found?.value
    val songs = genre?.songs.orEmpty()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val stack = rememberMagneticStackState()
    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            PageHeader(
                tile = { PlaylistArt(covers[songs.firstOrNull()?.albumId], 160.dp) },
                title = genre?.name.orEmpty(),
                subtitle = genre?.let {
                    listOfNotNull(
                        count(R.plurals.song_count, songs.size),
                        songs.takeIf { it.isNotEmpty() }?.let { runningTime(it.sumOf { s -> s.durationMs }) },
                    ).joinToString(" · ")
                },
                onPlay = vm::play.takeIf { songs.isNotEmpty() },
                onShuffle = vm::shuffle,
                empty = if (found != null && genre == null) stringResource(R.string.genre_gone) else null,
            )
        }
        loadingItem(found == null)
        songRows(songs, covers, stack, vm::playSong)
    }
}

/** A folder: its subfolders, then the songs directly in it. Play and Shuffle take in everything below. */
@Composable
fun FolderScreen(
    path: String,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onFolder: (String) -> Unit,
    vm: FolderViewModel = hiltViewModel<FolderViewModel, FolderViewModel.Factory>(key = "folder-$path") { it.create(path) },
) {
    val page by vm.page.collectAsStateWithLifecycle()
    val shown = page?.path ?: path
    val contents = page?.listing
    val total = page?.total ?: 0
    val folders = contents?.folders.orEmpty()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val stack = rememberMagneticStackState()
    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            PageHeader(
                tile = { FolderArt(page?.coverAlbumId?.let { covers[it] }, 160.dp) },
                title = Folders.name(shown).ifEmpty { stringResource(R.string.folders) },
                subtitle = contents?.let {
                    listOfNotNull(
                        if (folders.isNotEmpty()) count(R.plurals.folder_count, folders.size) else null,
                        count(R.plurals.song_count, total),
                        if (total > 0) runningTime(page?.durationMs ?: 0) else null,
                    ).joinToString(" · ")
                },
                onPlay = vm::play.takeIf { total > 0 },
                onShuffle = vm::shuffle,
                path = shown.trimEnd('/').takeIf { it.contains('/') },
            )
        }
        loadingItem(page == null)
        itemsIndexed(folders, key = { _, f -> "folder-${f.path}" }) { i, f ->
            MediaRow(
                title = f.name,
                subtitle = count(R.plurals.song_count, f.songCount),
                index = i,
                count = folders.size,
                onClick = { onFolder(f.path) },
                showArt = false,
                leading = { FolderArt(f.coverAlbumId?.let { covers[it] }, 56.dp) },
                modifier = Modifier.animateItem(fadeInSpec = Motion.fade(), placementSpec = null, fadeOutSpec = null).padding(horizontal = 12.dp),
            )
        }
        if (folders.isNotEmpty() && contents?.songs?.isNotEmpty() == true) {
            item(key = "gap") { androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 16.dp)) }
        }
        songRows(contents?.songs.orEmpty(), covers, stack, vm::playSong)
    }
}

/** A folder's cover, from the first song it plays, or the folder icon where that has none. */
@Composable
private fun FolderArt(art: File?, size: Dp) {
    if (art != null) CoverArt(art, RoundedCornerShape(size / 5), size) else IconTile(AppIcons.Folder, size)
}

/** Cover or icon, title, a count line, then Play/Shuffle, as on album and playlist pages. */
@Composable
private fun PageHeader(
    tile: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    onPlay: (() -> Unit)? = null,
    onShuffle: () -> Unit = {},
    empty: String? = null,
    path: String? = null,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        tile()
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 18.dp, bottom = 4.dp).semantics { heading() },
        )
        if (path != null) {
            Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onPlay != null) {
            PlayShuffleButtons(onPlay = onPlay, onShuffle = onShuffle, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))
        } else {
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 16.dp))
        }
        if (empty != null) {
            Text(
                empty,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/** Song rows with covers; a tap plays from that song, a long press opens the actions sheet. */
private fun LazyListScope.songRows(songs: List<SongEntity>, covers: Covers, stack: MagneticStackState, play: (Long) -> Unit) {
    itemsIndexed(songs, key = { _, s -> "song-${s.id}" }) { i, s ->
        val actions = LocalMediaActions.current
        val now = LocalNowPlaying.current
        val likedIds = LocalLikedIds.current
        val cover = covers[s.albumId]
        val target = ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, s.artist, cover)
        SongSwipeRow(target, stack, i, songs.size, Modifier.animateItem(fadeInSpec = Motion.fade(), placementSpec = null, fadeOutSpec = null).padding(horizontal = 12.dp)) { shape ->
            MediaRow(
                title = s.title,
                subtitle = s.artist,
                index = i,
                count = songs.size,
                onClick = { play(s.id) },
                onLongClick = { actions(target) },
                art = cover,
                current = now.isCurrent(s.id),
                playing = now.playing,
                liked = s.id in likedIds,
                shape = shape,
            )
        }
    }
}
