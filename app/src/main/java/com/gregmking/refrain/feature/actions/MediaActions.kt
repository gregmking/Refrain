package com.gregmking.refrain.feature.actions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.core.ui.segmentedColors
import kotlinx.coroutines.launch
import java.io.File

/** What a long press (or a page's ⋮) offers actions for. */
sealed interface ActionTarget {
    val title: String
    val subtitle: String?
    val art: File?

    data class Song(
        val id: Long,
        val albumId: Long,
        val artistId: Long,
        override val title: String,
        override val subtitle: String?,
        override val art: File?,
        /** Where it sits in a playlist, when pressed on that playlist's page: offers Remove. */
        val playlist: PlaylistSlot? = null,
    ) : ActionTarget

    data class Album(
        val id: Long,
        val artistId: Long,
        override val title: String,
        override val subtitle: String?,
        override val art: File?,
    ) : ActionTarget

    data class Artist(
        val id: Long,
        override val title: String,
        override val art: File?,
    ) : ActionTarget {
        override val subtitle: String? get() = null
    }
}

/** A song's place in a playlist. */
data class PlaylistSlot(val playlistId: Long, val position: Int)

/** Opens the actions sheet for a song, album or artist. Provided by the app shell. */
val LocalMediaActions = staticCompositionLocalOf<(ActionTarget) -> Unit> { {} }

/** Opens the add-to-playlist sheet directly, as Now Playing's menu does. Provided by the app shell. */
val LocalAddToPlaylist = staticCompositionLocalOf<(ActionTarget) -> Unit> { {} }

/** The app's snackbars, for a short confirmation from any screen. Provided by the app shell. */
val LocalSnackbars = staticCompositionLocalOf { androidx.compose.material3.SnackbarHostState() }

/** What the actions sheet can do; the shell carries each one out. */
enum class MediaAction { ToggleLike, PlayNext, AddToQueue, AddToPlaylist, RemoveFromPlaylist, GoToAlbum, GoToArtist, SongInfo, Share, Delete }

/**
 * The actions sheet: what was pressed at the top, then what can be done with it. "Go to" rows
 * are left out where they'd lead to the page already open ([hereAlbumId], [hereArtistId]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaActionsSheet(
    target: ActionTarget,
    hereAlbumId: Long?,
    hereArtistId: Long?,
    onAction: (MediaAction) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val likedIds = LocalLikedIds.current
    val liked = target is ActionTarget.Song && target.id in likedIds
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf(false) }
    fun pick(action: MediaAction) {
        if (picked) return
        picked = true
        scope.launch { state.hide() }.invokeOnCompletion {
            onDismiss()
            onAction(action)
        }
    }
    val primaryActions = buildList {
        if (target is ActionTarget.Song) {
            add(
                SheetAction(
                    icon = if (liked) AppIcons.FavoriteFilled else AppIcons.Favorite,
                    label = if (liked) R.string.unlike else R.string.like,
                    action = MediaAction.ToggleLike,
                    accent = liked,
                ),
            )
        }
        add(SheetAction(AppIcons.PlayNext, R.string.play_next, MediaAction.PlayNext))
        add(SheetAction(AppIcons.AddToQueue, R.string.add_to_queue, MediaAction.AddToQueue))
        add(SheetAction(AppIcons.AddToPlaylist, R.string.add_to_playlist, MediaAction.AddToPlaylist))
        if (target is ActionTarget.Song && target.playlist != null) {
            add(SheetAction(AppIcons.RemoveFromQueue, R.string.remove_from_playlist, MediaAction.RemoveFromPlaylist))
        }
    }
    val secondaryActions = buildList {
        when (target) {
            is ActionTarget.Song -> {
                if (target.albumId != hereAlbumId) add(SheetAction(AppIcons.Album, R.string.go_to_album, MediaAction.GoToAlbum))
                if (target.artistId != hereArtistId) add(SheetAction(AppIcons.Person, R.string.go_to_artist, MediaAction.GoToArtist))
                add(SheetAction(AppIcons.Info, R.string.song_info, MediaAction.SongInfo))
                add(SheetAction(AppIcons.Share, R.string.share, MediaAction.Share))
                add(SheetAction(AppIcons.Delete, R.string.delete, MediaAction.Delete, destructive = true))
            }
            is ActionTarget.Album ->
                if (target.artistId != hereArtistId) add(SheetAction(AppIcons.Person, R.string.go_to_artist, MediaAction.GoToArtist))
            is ActionTarget.Artist -> Unit
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        ) {
            Row(
                Modifier.padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CoverArt(target.art, if (target is ActionTarget.Artist) CircleShape else RoundedCornerShape(10.dp), 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(target.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    target.subtitle?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            ActionGroup(primaryActions, ::pick)
            if (secondaryActions.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                ActionGroup(secondaryActions, ::pick)
            }
        }
    }
}

private data class SheetAction(
    @param:DrawableRes val icon: Int,
    @param:StringRes val label: Int,
    val action: MediaAction,
    val accent: Boolean = false,
    val destructive: Boolean = false,
)

@Composable
private fun ActionGroup(actions: List<SheetAction>, onPick: (MediaAction) -> Unit) {
    val c = MaterialTheme.colorScheme
    actions.forEachIndexed { i, item ->
        val iconTint = when {
            item.destructive -> c.error
            item.accent -> c.primary
            else -> c.onSurfaceVariant
        }
        val textColor = if (item.destructive) c.error else c.onSurface
        SegmentedListItem(
            onClick = { onPick(item.action) },
            shapes = ListItemDefaults.segmentedShapes(i, actions.size),
            colors = segmentedColors(c.surfaceContainerHigh),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (i < actions.lastIndex) SegmentGap else 0.dp)
                .semantics { role = Role.Button },
            leadingContent = { Icon(painterResource(item.icon), contentDescription = null, tint = iconTint) },
        ) {
            Text(stringResource(item.label), style = MaterialTheme.typography.bodyLarge, color = textColor)
        }
    }
}
