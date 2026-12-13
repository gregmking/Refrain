package com.gregmking.refrain.feature.library

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.sectionLetter
import com.gregmking.refrain.library.db.SongEntity
import java.io.File

private const val EMPTY = "No music found yet. Turn on a folder in Settings › Music folders."

@Composable
fun ArtistsTab(
    vm: LibraryViewModel,
    padding: PaddingValues,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onArtist: (Long) -> Unit,
) {
    val artists by vm.artists.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val list = artists.orEmpty()
    LibraryScaffold(
        title = "Artists",
        subtitle = artists?.let { count(it.size, "artist") },
        isEmpty = artists?.isEmpty(),
        scan = scan,
        emptyMessage = EMPTY,
        contentPadding = padding,
        onSearch = onSearch,
        onSettings = onSettings,
        onShuffle = vm::shuffleAll,
        sectionLabel = { i -> list.getOrNull(i)?.let { sectionLetter(it.sortName) } },
    ) {
        itemsIndexed(list, key = { _, a -> "row-${a.id}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, a ->
            MediaRow(
                title = a.name,
                subtitle = "${count(a.albumCount, "album")} · ${count(a.songCount, "song")}",
                index = i,
                count = list.size,
                onClick = { onArtist(a.id) },
                art = vm.smallArt(a.artKey),
                circleArt = true,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AlbumsTab(
    vm: LibraryViewModel,
    padding: PaddingValues,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onAlbum: (Long) -> Unit,
) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val grid by vm.albumsAsGrid.collectAsStateWithLifecycle()
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val haptics = rememberHaptics()
    val list = albums.orEmpty()
    LibraryScaffold(
        title = "Albums",
        subtitle = albums?.let { count(it.size, "album") },
        isEmpty = albums?.isEmpty(),
        scan = scan,
        emptyMessage = EMPTY,
        contentPadding = padding,
        onSearch = onSearch,
        onSettings = onSettings,
        onShuffle = vm::shuffleAll,
        sectionLabel = { i -> list.getOrNull(i)?.let { sectionLetter(it.sortTitle) } },
        subtitleActions = {
            // Connected tiles/list toggle (mockup: Albums). The selected one rounds fully.
            Row {
                listOf(true to AppIcons.GridView, false to AppIcons.ViewList).forEachIndexed { i, (isGrid, icon) ->
                    ToggleButton(
                        checked = grid == isGrid,
                        onCheckedChange = { if (grid != isGrid) { haptics.tick(); vm.setAlbumsAsGrid(isGrid) } },
                        shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.padding(start = if (i == 0) 0.dp else 2.dp).size(48.dp, 36.dp),
                    ) {
                        Icon(painterResource(icon), contentDescription = if (isGrid) "Tiles" else "List", modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    ) {
        // Switching tiles/list: the new layout fades in quickly. Keys differ per layout, so
        // items don't fly from their list slots to their tile slots.
        if (grid) {
            itemsIndexed(list, key = { _, a -> "tile-${a.id}" }, contentType = { _, _ -> "tile" }) { _, a ->
                AlbumTile(vm.smallArt(a.artKey), a.title, a.artistName, Modifier.animateItem(fadeInSpec = fade, placementSpec = null, fadeOutSpec = null)) { onAlbum(a.id) }
            }
        } else {
            itemsIndexed(list, key = { _, a -> a.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, a ->
                MediaRow(
                    title = a.title,
                    subtitle = listOfNotNull(a.artistName, a.year?.toString()).joinToString(" · "),
                    index = i,
                    count = list.size,
                    onClick = { onAlbum(a.id) },
                    art = vm.smallArt(a.artKey),
                    modifier = Modifier.animateItem(fadeInSpec = fade, placementSpec = null, fadeOutSpec = null),
                )
            }
        }
    }
}

/** Songs list items: letter headers between alphabetical groups (mockup: Songs). */
private sealed interface SongItem {
    data class Header(val letter: String) : SongItem
    data class Row(val song: SongEntity, val index: Int, val count: Int, val letter: String) : SongItem
}

@Composable
fun SongsTab(vm: LibraryViewModel, padding: PaddingValues, onSearch: () -> Unit, onSettings: () -> Unit) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val artByAlbum = remember(albums) { albums.orEmpty().associate { it.id to it.artKey } }
    val items = remember(songs) {
        buildList {
            songs.orEmpty().groupBy { sectionLetter(it.sortTitle) }.forEach { (letter, group) ->
                add(SongItem.Header(letter))
                group.forEachIndexed { i, s -> add(SongItem.Row(s, i, group.size, letter)) }
            }
        }
    }
    LibraryScaffold(
        title = "Songs",
        subtitle = songs?.let { count(it.size, "song") },
        isEmpty = songs?.isEmpty(),
        scan = scan,
        emptyMessage = EMPTY,
        contentPadding = padding,
        onSearch = onSearch,
        onSettings = onSettings,
        onShuffle = vm::shuffleAll,
        sectionLabel = { i ->
            when (val item = items.getOrNull(i)) {
                is SongItem.Header -> item.letter
                is SongItem.Row -> item.letter
                null -> null
            }
        },
    ) {
        itemsIndexed(
            items,
            key = { _, item -> if (item is SongItem.Row) item.song.id else "h-" + (item as SongItem.Header).letter },
            span = { _, _ -> GridItemSpan(maxLineSpan) },
            contentType = { _, item -> if (item is SongItem.Row) "row" else "header" },
        ) { _, item ->
            when (item) {
                is SongItem.Header -> Text(
                    item.letter,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
                )
                is SongItem.Row -> MediaRow(
                    title = item.song.title,
                    subtitle = "${item.song.artist} · ${item.song.album}",
                    index = item.index,
                    count = item.count,
                    onClick = { vm.playSong(item.song.id) },
                    art = vm.smallArt(artByAlbum[item.song.albumId]),
                    artSize = 44.dp,
                )
            }
        }
    }
}

/** Album grid tile (mockup: Albums, grid view). */
@Composable
private fun AlbumTile(art: File?, title: String, artist: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, color = androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(20.dp), modifier = modifier) {
        Column(Modifier.padding(bottom = 20.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
                CoverArt(art, RoundedCornerShape(20.dp), maxWidth)
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, top = 10.dp),
            )
            Text(
                artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}
