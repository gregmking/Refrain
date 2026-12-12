package com.gregmking.tune.feature.library

import com.gregmking.tune.core.ui.segmentShape
import com.gregmking.tune.core.ui.SegmentGap
import com.gregmking.tune.core.motion.Motion
import com.gregmking.tune.core.motion.LocalSharedTransitionScope
import com.gregmking.tune.core.design.listItem
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateBounds
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.BoundsTransform
import com.gregmking.tune.core.motion.sharedElement
import com.gregmking.tune.core.motion.SharedKeys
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
import com.gregmking.tune.core.haptics.rememberHaptics
import com.gregmking.tune.core.ui.AppIcons
import com.gregmking.tune.core.ui.CoverArt
import com.gregmking.tune.core.ui.MediaRow
import com.gregmking.tune.core.ui.count
import com.gregmking.tune.core.ui.sectionLetter
import com.gregmking.tune.library.db.SongEntity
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
        itemsIndexed(list, key = { _, a -> a.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, a ->
            MediaRow(
                title = a.name,
                subtitle = "${count(a.albumCount, "album")} · ${count(a.songCount, "song")}",
                index = i,
                count = list.size,
                onClick = { onArtist(a.id) },
                art = vm.smallArt(a.artKey),
                circleArt = true,
                artKey = SharedKeys.artistArt(a.id),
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
        // One item per album in both views, so switching views reflows the same covers and text
        // from tile to row positions instead of swapping one list for another.
        itemsIndexed(
            list,
            key = { _, a -> a.id },
            span = { _, _ -> GridItemSpan(if (grid) 1 else maxLineSpan) },
            contentType = { _, _ -> "album" },
        ) { i, a ->
            AlbumItem(
                grid = grid,
                index = i,
                count = list.size,
                art = vm.smallArt(a.artKey),
                title = a.title,
                subtitle = if (grid) a.artistName else listOfNotNull(a.artistName, a.year?.toString()).joinToString(" · "),
                artKey = SharedKeys.albumArt(a.id),
            ) { onAlbum(a.id) }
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

/**
 * An album as a grid tile (mockup: Albums, grid view) or a list row (list view). The cover and
 * the text are the same nodes in both, laid out by one measure policy, and each animates its
 * bounds, so the tiles ⇄ list toggle moves every cover from its tile to its row (02 §3).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun AlbumItem(
    grid: Boolean,
    index: Int,
    count: Int,
    art: File?,
    title: String,
    subtitle: String,
    artKey: Any,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val look = LocalSharedTransitionScope.current
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.geometry.Rect>()
    val bounds = remember(spec) { BoundsTransform { _, _ -> spec } }
    fun Modifier.reflow() = if (look != null) animateBounds(look, boundsTransform = bounds) else this
    val background by animateColorAsState(if (grid) Color.Transparent else c.listItem, Motion.color(), label = "album-bg")
    val artCorner by animateDpAsState(if (grid) 20.dp else 12.dp, Motion.component(), label = "album-art-corner")

    Surface(
        onClick = onClick,
        color = background,
        shape = if (grid) RoundedCornerShape(20.dp) else segmentShape(index, count),
        modifier = Modifier.reflow().fillMaxWidth().padding(bottom = if (grid) 0.dp else SegmentGap),
    ) {
        Layout(
            content = {
                Box(Modifier.reflow()) {
                    CoverArt(art, RoundedCornerShape(artCorner), 56.dp, Modifier.fillMaxSize().sharedElement(artKey))
                }
                Column(Modifier.reflow()) {
                    Text(
                        title,
                        style = if (grid) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = if (grid) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        ) { (cover, text), constraints ->
            val w = constraints.maxWidth
            if (grid) {
                val coverP = cover.measure(Constraints.fixed(w, w))
                val pad = 4.dp.roundToPx()
                val textP = text.measure(Constraints(maxWidth = (w - 2 * pad).coerceAtLeast(0)))
                val top = w + 10.dp.roundToPx()
                layout(w, top + textP.height + 20.dp.roundToPx()) {
                    coverP.place(0, 0)
                    textP.place(pad, top)
                }
            } else {
                val h16 = 16.dp.roundToPx()
                val v8 = 8.dp.roundToPx()
                val side = 56.dp.roundToPx()
                val coverP = cover.measure(Constraints.fixed(side, side))
                val textX = h16 + side + h16
                val textP = text.measure(Constraints(maxWidth = (w - textX - h16).coerceAtLeast(0)))
                val height = maxOf(side, textP.height) + 2 * v8
                layout(w, height) {
                    coverP.place(h16, (height - side) / 2)
                    textP.place(textX, (height - textP.height) / 2)
                }
            }
        }
    }
}
