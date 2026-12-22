package com.gregmking.refrain.feature.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.feature.actions.ActionTarget
import kotlinx.coroutines.launch

/**
 * Pick a playlist for a song, album or artist, or make a new one with it. [onDone] gets the
 * confirmation to show: "Added to …", or "Already in …" when nothing was new to it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(target: ActionTarget, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val vm: PlaylistsViewModel = hiltViewModel()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var naming by rememberSaveable { mutableStateOf(false) }
    var picked by remember { mutableStateOf(false) }
    val addedTo = stringResource(R.string.added_to_playlist)
    val alreadyIn = stringResource(R.string.already_in_playlist)
    fun close(message: String) {
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); onDone(message) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            Text(
                stringResource(R.string.add_to_playlist),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 2.dp),
            )
            Text(
                target.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !picked, role = Role.Button) { if (!picked) naming = true }
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                IconTile(AppIcons.Add, 48.dp)
                Text(stringResource(R.string.new_playlist), style = MaterialTheme.typography.bodyLarge)
            }
            playlists.orEmpty().forEach { p ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !picked, role = Role.Button) {
                            if (picked) return@clickable
                            picked = true
                            vm.add(target, p.playlist.id) { added ->
                                close((if (added > 0) addedTo else alreadyIn).format(p.playlist.name))
                            }
                        }
                        .heightIn(min = 64.dp)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PlaylistArt(covers[p.firstAlbumId], 48.dp)
                    Column(Modifier.weight(1f)) {
                        Text(p.playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            count(R.plurals.song_count, p.songCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    if (naming) {
        PlaylistNameDialog(
            title = R.string.new_playlist,
            confirm = R.string.create,
            onConfirm = { name ->
                if (!picked) {
                    picked = true
                    vm.createWith(name, target) { close(addedTo.format(name)) }
                }
            },
            onDismiss = { naming = false },
        )
    }
}
