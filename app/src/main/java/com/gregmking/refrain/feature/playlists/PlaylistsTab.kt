package com.gregmking.refrain.feature.playlists

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.GroupedMenu
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.MenuAction
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.feature.actions.LocalSnackbars
import com.gregmking.refrain.feature.library.GridScroll
import com.gregmking.refrain.feature.library.LibraryScaffold
import com.gregmking.refrain.feature.library.LibraryViewModel
import com.gregmking.refrain.feature.stats.ListeningRowViewModel
import com.gregmking.refrain.library.SmartList
import kotlinx.coroutines.launch
import java.io.File

/**
 * The fourth tab: the smart lists (Liked songs, Recently added, Recently played), then the
 * user's own playlists, with New for making or importing one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistsTab(
    library: LibraryViewModel,
    vm: PlaylistsViewModel,
    padding: PaddingValues,
    scroll: GridScroll,
    onSettings: () -> Unit,
    onPlaylist: (Long) -> Unit,
    onGenres: () -> Unit,
    onFolders: () -> Unit,
    onStats: () -> Unit,
    listening: ListeningRowViewModel = hiltViewModel(),
) {
    val listeningLine by listening.line.collectAsStateWithLifecycle()
    val genres by vm.genreCount.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val counts by vm.smartCounts.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val scan by library.scan.collectAsStateWithLifecycle()
    val snackbars = LocalSnackbars.current
    val scope = rememberCoroutineScope()
    var naming by rememberSaveable { mutableStateOf(false) }
    val resources = LocalResources.current
    // Shown from a scope of its own: an effect would end, and take the snackbar with it, as soon
    // as the state that started it was cleared.
    fun tell(text: String) = scope.launch {
        snackbars.currentSnackbarData?.dismiss()
        snackbars.showSnackbar(text)
    }
    fun importFailed() = tell(resources.getString(R.string.import_failed))
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri) { r ->
            tell(
                when {
                    r == null -> resources.getString(R.string.import_failed)
                    r.playlistId == null -> resources.getString(R.string.import_nothing_matched, r.name)
                    else -> resources.getQuantityString(R.plurals.imported_playlist, r.total, r.matched, r.total, r.name)
                },
            )
        }
    }

    val list = playlists.orEmpty()
    val ready = playlists != null && counts != null && genres != null
    LibraryScaffold(
        title = stringResource(R.string.library),
        subtitle = playlists?.let { count(R.plurals.playlist_count, it.size) },
        isEmpty = if (ready) false else null,
        scan = scan,
        emptyMessage = "",
        contentPadding = padding,
        scroll = scroll,
        onSettings = onSettings,
        onShuffle = null,
    ) {
        val smart = listOf(
            Triple(SmartList.Liked, AppIcons.FavoriteFilled, R.string.liked_songs),
            Triple(SmartList.RecentlyAdded, AppIcons.NewReleases, R.string.recently_added),
            Triple(SmartList.RecentlyPlayed, AppIcons.History, R.string.recently_played),
        )
        itemsIndexed(smart, key = { _, s -> "smart-${s.first}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, (list, icon, label) ->
            MediaRow(
                title = stringResource(label),
                subtitle = counts?.get(list)?.let { count(R.plurals.song_count, it) },
                index = i,
                count = smart.size,
                onClick = { onPlaylist(list.id) },
                showArt = false,
                leading = { IconTile(icon, 56.dp) },
            )
        }
        item(key = "browse", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                stringResource(R.string.browse),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 12.dp).semantics { heading() },
            )
        }
        item(key = "listening", span = { GridItemSpan(maxLineSpan) }) {
            val line = listeningLine
            MediaRow(
                title = stringResource(R.string.your_listening),
                subtitle = when (line) {
                    is ListeningRowViewModel.Line.Minutes -> count(R.plurals.minutes_this_week, line.minutes.toInt())
                    is ListeningRowViewModel.Line.RecapReady -> stringResource(R.string.recap_ready, line.year)
                    ListeningRowViewModel.Line.Nothing -> stringResource(R.string.stats_summary_empty)
                    null -> null
                },
                index = 0,
                count = 3,
                // Opens the stats page, which leads with the recap while it's new.
                onClick = onStats,
                showArt = false,
                leading = { IconTile(if (line is ListeningRowViewModel.Line.RecapReady) AppIcons.Recap else AppIcons.Insights, 56.dp) },
            )
        }
        item(key = "genres", span = { GridItemSpan(maxLineSpan) }) {
            MediaRow(
                title = stringResource(R.string.genres),
                subtitle = genres?.let { count(R.plurals.genre_count, it) },
                index = 1,
                count = 3,
                onClick = onGenres,
                showArt = false,
                leading = { IconTile(AppIcons.Genre, 56.dp) },
            )
        }
        item(key = "folders", span = { GridItemSpan(maxLineSpan) }) {
            MediaRow(
                title = stringResource(R.string.folders),
                subtitle = stringResource(R.string.browse_folders_summary),
                index = 2,
                count = 3,
                onClick = onFolders,
                showArt = false,
                leading = { IconTile(AppIcons.Folder, 56.dp) },
            )
        }
        item(key = "yours", span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, top = 24.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.your_playlists),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Box {
                    var open by remember { mutableStateOf(false) }
                    FilledTonalButton(
                        onClick = { open = true },
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                    ) {
                        Icon(painterResource(AppIcons.Add), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.new_short))
                    }
                    GroupedMenu(
                        expanded = open,
                        onDismissRequest = { open = false },
                        groups = listOf(
                            listOf(
                                MenuAction(R.string.new_playlist, AppIcons.Edit) { naming = true },
                                // .m3u files rarely carry a reliable type, so any file can be picked.
                                MenuAction(R.string.import_playlist, AppIcons.FileOpen) {
                                    try { pickFile.launch(arrayOf("*/*")) } catch (_: ActivityNotFoundException) { importFailed() }
                                },
                            ),
                        ),
                    )
                }
            }
        }
        if (playlists != null && list.isEmpty()) {
            item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.no_playlists),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
        itemsIndexed(list, key = { _, p -> "playlist-${p.playlist.id}" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { i, p ->
            MediaRow(
                title = p.playlist.name,
                subtitle = count(R.plurals.song_count, p.songCount),
                index = i,
                count = list.size,
                onClick = { onPlaylist(p.playlist.id) },
                showArt = false,
                leading = { PlaylistArt(covers[p.firstAlbumId], 56.dp) },
            )
        }
    }

    if (naming) {
        PlaylistNameDialog(
            title = R.string.new_playlist,
            confirm = R.string.create,
            onConfirm = { name -> vm.create(name) { id -> scope.launch { onPlaylist(id) } } },
            onDismiss = { naming = false },
        )
    }
}

/**
 * A smart list or browse icon on an expressive M3E tonal shape, the size of a cover.
 * Real album art stays a clean rounded square; non-album icon tiles carry subtle M3E geometry.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IconTile(@DrawableRes icon: Int, size: Dp) {
    val shape = when (icon) {
        AppIcons.FavoriteFilled -> MaterialShapes.Cookie9Sided.toShape()
        AppIcons.NewReleases -> MaterialShapes.Clover4Leaf.toShape()
        AppIcons.History -> MaterialShapes.Cookie12Sided.toShape()
        AppIcons.Genre -> MaterialShapes.Cookie6Sided.toShape()
        AppIcons.Insights -> MaterialShapes.Pill.toShape()
        AppIcons.Recap -> MaterialShapes.Sunny.toShape()
        else -> MaterialShapes.Square.toShape()
    }
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(size * 0.44f))
    }
}

/** A playlist's first album cover, or the playlist icon while it's empty. */
@Composable
fun PlaylistArt(art: File?, size: Dp) {
    if (art != null) CoverArt(art, RoundedCornerShape(size / 5), size) else IconTile(AppIcons.Queue, size)
}
