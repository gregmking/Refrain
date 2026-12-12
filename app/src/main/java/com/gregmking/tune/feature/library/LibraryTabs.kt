package com.gregmking.tune.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.tune.core.design.listItem
import com.gregmking.tune.core.haptics.rememberHaptics
import com.gregmking.tune.core.ui.AppIcons
import com.gregmking.tune.core.ui.CoverArt
import com.gregmking.tune.core.ui.SegmentGap
import com.gregmking.tune.core.ui.count
import com.gregmking.tune.core.ui.segmentShape
import java.io.File

@Composable
fun ArtistsTab(vm: LibraryViewModel, padding: PaddingValues, onSearch: () -> Unit, onSettings: () -> Unit) {
    val artists by vm.artists.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    LibraryScaffold(
        title = "Artists",
        isEmpty = artists?.isEmpty(),
        scan = scan,
        emptyMessage = "No music found yet. Turn on a folder in Settings › Music folders.",
        contentPadding = padding,
        onSearch = onSearch,
        onSettings = onSettings,
    ) {
        val list = artists.orEmpty()
        itemsIndexed(list, key = { _, a -> a.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, a ->
            ListRow(
                art = vm.smallArt(a.artKey),
                circleArt = true,
                title = a.name,
                subtitle = "${count(a.albumCount, "album")} · ${count(a.songCount, "song")}",
                index = i,
                count = list.size,
            )
        }
    }
}

@Composable
fun AlbumsTab(vm: LibraryViewModel, padding: PaddingValues, onSearch: () -> Unit, onSettings: () -> Unit) {
    val albums by vm.albums.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val grid by vm.albumsAsGrid.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LibraryScaffold(
        title = "Albums",
        isEmpty = albums?.isEmpty(),
        scan = scan,
        emptyMessage = "No music found yet. Turn on a folder in Settings › Music folders.",
        contentPadding = padding,
        onSearch = onSearch,
        onSettings = onSettings,
        titleActions = {
            IconButton(onClick = { haptics.toggle(!grid); vm.setAlbumsAsGrid(!grid) }) {
                Icon(
                    painterResource(if (grid) AppIcons.ViewList else AppIcons.GridView),
                    contentDescription = if (grid) "Show as list" else "Show as grid",
                )
            }
        },
    ) {
        val list = albums.orEmpty()
        if (grid) {
            itemsIndexed(list, key = { _, a -> a.id }, contentType = { _, _ -> "tile" }) { _, a ->
                AlbumTile(vm.smallArt(a.artKey), a.title, a.artistName)
            }
        } else {
            itemsIndexed(list, key = { _, a -> a.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, a ->
                ListRow(
                    art = vm.smallArt(a.artKey),
                    circleArt = false,
                    title = a.title,
                    subtitle = listOfNotNull(a.artistName, a.year?.toString()).joinToString(" · "),
                    index = i,
                    count = list.size,
                )
            }
        }
    }
}

@Composable
fun SongsTab(vm: LibraryViewModel, padding: PaddingValues, onSearch: () -> Unit, onSettings: () -> Unit) {
    val songs by vm.songs.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val artByAlbum = albums.orEmpty().associate { it.id to it.artKey }
    LibraryScaffold(
        title = "Songs",
        isEmpty = songs?.isEmpty(),
        scan = scan,
        emptyMessage = "No music found yet. Turn on a folder in Settings › Music folders.",
        contentPadding = padding,
        onSearch = onSearch,
        onSettings = onSettings,
    ) {
        val list = songs.orEmpty()
        itemsIndexed(list, key = { _, s -> s.id }, span = { _, _ -> GridItemSpan(maxLineSpan) }, contentType = { _, _ -> "row" }) { i, s ->
            ListRow(
                art = vm.smallArt(artByAlbum[s.albumId]),
                circleArt = false,
                title = s.title,
                subtitle = "${s.artist} · ${s.album}",
                index = i,
                count = list.size,
            )
        }
    }
}

/** One row of an M3 Expressive segmented list (mockups: Artists, Songs, Albums list view). */
@Composable
private fun ListRow(
    art: File?,
    circleArt: Boolean,
    title: String,
    subtitle: String,
    index: Int,
    count: Int,
) {
    Surface(
        shape = segmentShape(index, count),
        color = MaterialTheme.colorScheme.listItem,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = SegmentGap),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CoverArt(art, if (circleArt) CircleShape else RoundedCornerShape(12.dp), 56.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Album grid tile (mockup: Albums, grid view). */
@Composable
private fun AlbumTile(art: File?, title: String, artist: String) {
    Column(Modifier.padding(bottom = 20.dp)) {
        CoverArtFill(art)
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

@Composable
private fun CoverArtFill(art: File?) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        CoverArt(art, RoundedCornerShape(20.dp), maxWidth)
    }
}
