package com.gregmking.refrain.feature.library

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.rememberMagneticStacks
import com.gregmking.refrain.core.ui.sectionLetter
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.actions.SongSwipeRow
import com.gregmking.refrain.library.model.AlbumSort
import com.gregmking.refrain.library.model.ArtistSort
import com.gregmking.refrain.library.model.SongSort
import com.gregmking.refrain.library.model.TagNormalizer
import java.io.File


@Composable
fun ArtistsTab(
    vm: LibraryViewModel,
    padding: PaddingValues,
    scroll: GridScroll,
    onSettings: () -> Unit,
    onArtist: (Long) -> Unit,
) {
    val artists by vm.artists.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    val scan by vm.scan.collectAsStateWithLifecycle()
    val sort by vm.artistSort.collectAsStateWithLifecycle()
    val list = artists.orEmpty()
    LibraryScaffold(
        title = stringResource(R.string.artists),
        subtitle = artists?.let { count(R.plurals.artist_count, it.size) },
        isEmpty = artists?.isEmpty(),
        scan = scan,
        emptyMessage = stringResource(R.string.library_empty),
        contentPadding = padding,
        scroll = scroll,
        onSettings = onSettings,
        onShuffle = vm::shuffleAll,
        subtitleActions = {
            SortButton(listOf(ArtistSort.Name to R.string.sort_name, ArtistSort.MostSongs to R.string.sort_most_songs), sort, vm::setArtistSort)
        },
        sectionLabel = { i -> if (sort == ArtistSort.Name) list.getOrNull(i)?.let { sectionLetter(it.sortName) } else null },
    ) {
        itemsIndexed(list, key = { _, a -> "row-${a.id}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, a ->
            MediaRow(
                title = a.name,
                subtitle = stringResource(R.string.two_parts, count(R.plurals.album_count, a.albumCount), count(R.plurals.song_count, a.songCount)),
                index = i,
                count = list.size,
                onClick = { onArtist(a.id) },
                art = vm.smallArt(a.artKey),
                circleArt = true,
                onLongClick = { actions(ActionTarget.Artist(a.id, a.name, vm.smallArt(a.artKey))) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AlbumsTab(
    vm: LibraryViewModel,
    padding: PaddingValues,
    scroll: GridScroll,
    onSettings: () -> Unit,
    onAlbum: (Long) -> Unit,
) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val grid by vm.albumsAsGrid.collectAsStateWithLifecycle()
    val sort by vm.albumSort.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    fun target(a: com.gregmking.refrain.library.db.AlbumEntity) = ActionTarget.Album(a.id, a.artistId, a.title, a.artistName, vm.smallArt(a.artKey))
    val fade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val haptics = rememberHaptics()
    val list = albums.orEmpty()
    LibraryScaffold(
        title = stringResource(R.string.albums),
        subtitle = albums?.let { count(R.plurals.album_count, it.size) },
        isEmpty = albums?.isEmpty(),
        scan = scan,
        emptyMessage = stringResource(R.string.library_empty),
        contentPadding = padding,
        scroll = scroll,
        onSettings = onSettings,
        onShuffle = vm::shuffleAll,
        sectionLabel = { i ->
            list.getOrNull(i)?.let { a ->
                when (sort) {
                    AlbumSort.Title -> sectionLetter(a.sortTitle)
                    AlbumSort.Artist -> sectionLetter(TagNormalizer.sortKey(a.artistName))
                    AlbumSort.Year -> a.year?.toString() ?: "#"
                    AlbumSort.DateAdded -> null
                }
            }
        },
        subtitleActions = {
            SortButton(
                listOf(
                    AlbumSort.Title to R.string.sort_title,
                    AlbumSort.Artist to R.string.sort_artist,
                    AlbumSort.Year to R.string.sort_year,
                    AlbumSort.DateAdded to R.string.sort_date_added,
                ),
                sort,
                vm::setAlbumSort,
            )
            // Connected tiles/list toggle: selected rounds fully; pressed segment widens slightly while its neighbour yields.
            Row(Modifier.padding(start = 8.dp)) {
                val sources = remember { List(2) { MutableInteractionSource() } }
                val pressed0 by sources[0].collectIsPressedAsState()
                val pressed1 by sources[1].collectIsPressedAsState()
                val widths = listOf(
                    animateDpAsState(48.dp + when { pressed0 -> 4.dp; pressed1 -> -4.dp; else -> 0.dp }, Motion.component(), label = "grid-w").value,
                    animateDpAsState(48.dp + when { pressed1 -> 4.dp; pressed0 -> -4.dp; else -> 0.dp }, Motion.component(), label = "list-w").value,
                )
                listOf(true to AppIcons.GridView, false to AppIcons.ViewList).forEachIndexed { i, (isGrid, icon) ->
                    ToggleButton(
                        checked = grid == isGrid,
                        onCheckedChange = { if (grid != isGrid) { haptics.tick(); vm.setAlbumsAsGrid(isGrid) } },
                        shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        interactionSource = sources[i],
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.padding(start = if (i == 0) 0.dp else 2.dp).size(widths[i], 40.dp),
                    ) {
                        Icon(painterResource(icon), contentDescription = stringResource(if (isGrid) R.string.view_tiles else R.string.view_list), modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
    ) {
        // Switching tiles/list: the new layout fades in quickly. Keys differ per layout, so
        // items don't fly from their list slots to their tile slots.
        if (grid) {
            itemsIndexed(list, key = { _, a -> "tile-${a.id}" }, contentType = { _, _ -> "tile" }) { _, a ->
                AlbumTile(
                    vm.smallArt(a.artKey), a.title, a.artistName,
                    Modifier.animateItem(fadeInSpec = fade, placementSpec = null, fadeOutSpec = null),
                    onLongClick = { actions(target(a)) },
                ) { onAlbum(a.id) }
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
                    onLongClick = { actions(target(a)) },
                )
            }
        }
    }
}

@Composable
fun SongsTab(vm: LibraryViewModel, padding: PaddingValues, scroll: GridScroll, onSettings: () -> Unit) {
    val page by vm.songsPage.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    val now = LocalNowPlaying.current
    val likedIds = LocalLikedIds.current
    val stacks = rememberMagneticStacks()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val sort by vm.songSort.collectAsStateWithLifecycle()
    val items = page?.items.orEmpty()
    LibraryScaffold(
        title = stringResource(R.string.songs),
        subtitle = page?.let { count(R.plurals.song_count, it.songCount) },
        isEmpty = page?.let { it.songCount == 0 },
        scan = scan,
        emptyMessage = stringResource(R.string.library_empty),
        contentPadding = padding,
        scroll = scroll,
        onSettings = onSettings,
        onShuffle = vm::shuffleAll,
        subtitleActions = {
            SortButton(
                listOf(
                    SongSort.Title to R.string.sort_title,
                    SongSort.Artist to R.string.sort_artist,
                    SongSort.Album to R.string.sort_album,
                    SongSort.DateAdded to R.string.sort_date_added,
                ),
                sort,
                vm::setSongSort,
            )
        },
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
                is SongItem.Row -> {
                    val s = item.song
                    val subtitle = stringResource(R.string.two_parts, s.artist, s.album)
                    val art = covers[s.albumId]
                    val target = ActionTarget.Song(s.id, s.albumId, s.artistId, s.title, subtitle, art)
                    SongSwipeRow(target, stacks.of(item.letter.orEmpty()), item.index, item.count) { shape ->
                        MediaRow(
                            title = s.title,
                            subtitle = subtitle,
                            index = item.index,
                            count = item.count,
                            onClick = { vm.playSong(s.id) },
                            art = art,
                            artSize = 44.dp,
                            onLongClick = { actions(target) },
                            current = now.isCurrent(s.id),
                            playing = now.playing,
                            liked = s.id in likedIds,
                            shape = shape,
                        )
                    }
                }
            }
        }
    }
}

/** Album grid tile with a subtle spring press scale. [subtitle]: the artist, or the year on an artist's own grid. */
@Composable
internal fun AlbumTile(
    art: File?,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.97f else 1f, Motion.component(), label = "tile-scale")
    Surface(
        color = androidx.compose.ui.graphics.Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        },
    ) {
        Column(
            Modifier
                .combinedClickable(
                    interactionSource = source,
                    indication = LocalIndication.current,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = stringResource(R.string.more_options),
                )
                .padding(bottom = 20.dp),
        ) {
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
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}
