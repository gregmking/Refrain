package com.gregmking.refrain.feature.actions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.LocalLikedIds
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
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val likedIds = LocalLikedIds.current
    val liked = target is ActionTarget.Song && target.id in likedIds
    val scope = rememberCoroutineScope()
    fun pick(action: MediaAction) {
        scope.launch { state.hide() }.invokeOnCompletion {
            onDismiss()
            onAction(action)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.padding(bottom = 8.dp)) {
            Row(
                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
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
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            if (target is ActionTarget.Song) {
                ActionRow(
                    if (liked) AppIcons.FavoriteFilled else AppIcons.Favorite,
                    if (liked) R.string.unlike else R.string.like,
                ) { pick(MediaAction.ToggleLike) }
            }
            ActionRow(AppIcons.PlayNext, R.string.play_next) { pick(MediaAction.PlayNext) }
            ActionRow(AppIcons.AddToQueue, R.string.add_to_queue) { pick(MediaAction.AddToQueue) }
            ActionRow(AppIcons.AddToPlaylist, R.string.add_to_playlist) { pick(MediaAction.AddToPlaylist) }
            if (target is ActionTarget.Song && target.playlist != null) {
                ActionRow(AppIcons.RemoveFromQueue, R.string.remove_from_playlist) { pick(MediaAction.RemoveFromPlaylist) }
            }
            when (target) {
                is ActionTarget.Song -> {
                    if (target.albumId != hereAlbumId) ActionRow(AppIcons.Album, R.string.go_to_album) { pick(MediaAction.GoToAlbum) }
                    if (target.artistId != hereArtistId) ActionRow(AppIcons.Person, R.string.go_to_artist) { pick(MediaAction.GoToArtist) }
                    ActionRow(AppIcons.Info, R.string.song_info) { pick(MediaAction.SongInfo) }
                    ActionRow(AppIcons.Share, R.string.share) { pick(MediaAction.Share) }
                    ActionRow(AppIcons.Delete, R.string.delete) { pick(MediaAction.Delete) }
                }
                is ActionTarget.Album ->
                    if (target.artistId != hereArtistId) ActionRow(AppIcons.Person, R.string.go_to_artist) { pick(MediaAction.GoToArtist) }
                is ActionTarget.Artist -> Unit
            }
        }
    }
}

@Composable
private fun ActionRow(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
    }
}
