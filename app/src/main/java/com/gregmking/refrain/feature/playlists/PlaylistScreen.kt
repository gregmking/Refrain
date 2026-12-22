package com.gregmking.refrain.feature.playlists

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.LocalNowPlaying
import com.gregmking.refrain.core.ui.MagneticSwipeRow
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.MenuAction
import com.gregmking.refrain.core.ui.PlayShuffleButtons
import com.gregmking.refrain.core.ui.SwipeActions
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.core.ui.rememberMagneticStackState
import com.gregmking.refrain.core.ui.rememberStackRowShape
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.core.ui.segmentShape
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.actions.LocalMediaActions
import com.gregmking.refrain.feature.actions.LocalSnackbars
import com.gregmking.refrain.feature.actions.PlaylistSlot
import com.gregmking.refrain.feature.actions.SongSwipeRow
import com.gregmking.refrain.feature.detail.DetailScaffold
import com.gregmking.refrain.library.SmartList
import com.gregmking.refrain.library.db.PlaylistTrack
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * A playlist or smart list: cover, name, count and running time, Play/Shuffle, then its songs.
 * The user's own playlists can be reordered by their handles, renamed and deleted (⋮).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlaylistScreen(
    id: Long,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
    onBack: () -> Unit,
    vm: PlaylistViewModel = hiltViewModel<PlaylistViewModel, PlaylistViewModel.Factory>(key = "playlist-$id") { it.create(id) },
) {
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val loaded by vm.tracks.collectAsStateWithLifecycle()
    val editing by vm.editing.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    val librarySongs by vm.librarySongs.collectAsStateWithLifecycle()
    val actions = LocalMediaActions.current
    val now = LocalNowPlaying.current
    val likedIds = LocalLikedIds.current
    val haptics = rememberHaptics()
    val editable = vm.smart == null
    // Every song on Liked songs is already liked, so repeating a heart on each row would add noise.
    val showLiked = vm.smart != SmartList.Liked
    val title = when (vm.smart) {
        SmartList.Liked -> stringResource(R.string.liked_songs)
        SmartList.RecentlyAdded -> stringResource(R.string.recently_added)
        SmartList.RecentlyPlayed -> stringResource(R.string.recently_played)
        null -> playlist?.name.orEmpty()
    }

    // Drags reorder this copy; the new order is saved when the finger lifts.
    var tracks by remember { mutableStateOf(loaded.orEmpty()) }
    var dragging by remember { mutableStateOf(false) }
    // Blocks overlapping drags, moves, swipes and sheet removes until Room emits compacted positions.
    var busy by remember { mutableStateOf(false) }
    val locked = busy || editing
    LaunchedEffect(loaded) {
        if (!dragging) {
            tracks = loaded.orEmpty()
            busy = false
        }
    }
    LaunchedEffect(loaded, dragging) {
        if (!dragging && !busy) {
            tracks = loaded.orEmpty()
        }
    }
    fun save() {
        val order = tracks.map { it.position }
        val current = loaded.orEmpty().map { it.position }
        if (order == current) return
        busy = true
        vm.setOrder(order) { changed ->
            if (!changed) {
                busy = false
                tracks = loaded.orEmpty()
            }
        }
    }
    fun move(from: Int, to: Int) {
        if (locked || dragging || from == to || to !in tracks.indices) return
        tracks = tracks.toMutableList().apply { add(to, removeAt(from)) }
        save()
    }

    val listState = rememberLazyListState()
    val stack = rememberMagneticStackState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = tracks.indexOfFirst { it.position == from.key }
        val b = tracks.indexOfFirst { it.position == to.key }
        if (a >= 0 && b >= 0 && a != b) {
            haptics.scrubTick()
            tracks = tracks.toMutableList().apply { add(b, removeAt(a)) }
            stack.reorderingIndex = b
        }
    }

    val snackbars = LocalSnackbars.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    fun removeTrack(track: PlaylistTrack) {
        if (dragging || locked) return
        busy = true
        tracks = tracks.filterNot { it.position == track.position }
        vm.remove(track.position) { songId ->
            if (songId == null) {
                busy = false
                tracks = loaded.orEmpty()
                return@remove
            }
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                val result = snackbars.showSnackbar(
                    resources.getString(R.string.removed_from_playlist),
                    actionLabel = resources.getString(R.string.undo),
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) vm.undoRemove(track.position, songId)
            }
        }
    }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) vm.export(uri) { ok, loadedName ->
            val label = loadedName?.ifBlank { null } ?: title
            scope.launch {
                snackbars.currentSnackbarData?.dismiss()
                snackbars.showSnackbar(
                    if (ok) resources.getString(R.string.exported_playlist, label) else resources.getString(R.string.export_failed),
                )
            }
        }
    }

    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var pickingSongs by rememberSaveable { mutableStateOf(false) }

    DetailScaffold(
        onBack,
        contentPadding,
        state = listState,
        topActions = if (editable && playlist != null) {
            {
                IconButton(onClick = { haptics.press(); pickingSongs = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(AppIcons.Add), contentDescription = stringResource(R.string.add_songs))
                }
            }
        } else null,
        moreMenu = if (editable && playlist == null) null else listOf(
            listOfNotNull(
                MenuAction(R.string.export_playlist, AppIcons.Download) {
                    try {
                        exportFile.launch(title.replace('/', '-') + ".m3u8")
                    } catch (_: ActivityNotFoundException) {
                        scope.launch {
                            snackbars.currentSnackbarData?.dismiss()
                            snackbars.showSnackbar(resources.getString(R.string.export_failed))
                        }
                    }
                }.takeIf { tracks.isNotEmpty() },
            ),
            if (editable) {
                listOf(
                    MenuAction(R.string.rename, AppIcons.Edit) { renaming = true },
                    MenuAction(R.string.delete_playlist, AppIcons.Delete) { deleting = true },
                )
            } else emptyList(),
        ),
    ) {
        item(contentType = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                when (vm.smart) {
                    SmartList.Liked -> IconTile(AppIcons.FavoriteFilled, 160.dp)
                    SmartList.RecentlyAdded -> IconTile(AppIcons.NewReleases, 160.dp)
                    SmartList.RecentlyPlayed -> IconTile(AppIcons.History, 160.dp)
                    null -> PlaylistArt(covers[tracks.firstOrNull()?.song?.albumId], 160.dp)
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 18.dp, bottom = 4.dp).semantics { heading() },
                )
                if (loaded != null) {
                    Text(
                        listOfNotNull(count(R.plurals.song_count, tracks.size), tracks.takeIf { it.isNotEmpty() }?.let { runningTime(it.sumOf { t -> t.song.durationMs }) })
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (tracks.isNotEmpty()) {
                    PlayShuffleButtons(onPlay = vm::play, onShuffle = vm::shuffle, modifier = Modifier.padding(top = 18.dp, bottom = 16.dp))
                } else if (loaded != null) {
                    Text(
                        stringResource(
                            when (vm.smart) {
                                SmartList.Liked -> R.string.empty_liked
                                SmartList.RecentlyAdded -> R.string.empty_recently_added
                                SmartList.RecentlyPlayed -> R.string.empty_recently_played
                                null -> R.string.empty_playlist
                            },
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 32.dp),
                    )
                    if (editable && playlist != null) {
                        FilledTonalButton(
                            onClick = { haptics.press(); pickingSongs = true },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.padding(top = 16.dp),
                        ) {
                            Icon(painterResource(AppIcons.Add), contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.add_songs))
                        }
                    }
                }
            }
        }
        itemsIndexed(tracks, key = { _, t -> t.position }, contentType = { _, _ -> "track" }) { i, t ->
            val s = t.song
            val art = covers[s.albumId]
            val target = ActionTarget.Song(
                s.id, s.albumId, s.artistId, s.title, s.artist, art,
                playlist = if (editable) PlaylistSlot(vm.id, t.position) else null,
            )
            if (editable) {
                ReorderableItem(reorder, key = t.position) { lifted ->
                    val lift by animateDpAsState(if (lifted) 8.dp else 0.dp, Motion.fade(), label = "lift")
                    val dragScale by animateFloatAsState(if (lifted) 1.02f else 1f, Motion.component(), label = "drag-scale")
                    val shape = rememberStackRowShape(stack, i, tracks.size)
                    val moveUp = stringResource(R.string.move_up)
                    val moveDown = stringResource(R.string.move_down)
                    val removeLabel = stringResource(R.string.remove_from_playlist)
                    val remove = SwipeActions.remove(AppIcons.RemoveFromQueue) { removeTrack(t) }
                    MagneticSwipeRow(
                        stack = stack,
                        index = i,
                        shape = shape,
                        startAction = remove,
                        endAction = remove,
                        enabled = !lifted && !locked,
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .semantics {
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction(moveUp) { move(i, i - 1); true }.takeIf { i > 0 },
                                    CustomAccessibilityAction(moveDown) { move(i, i + 1); true }.takeIf { i < tracks.lastIndex },
                                    CustomAccessibilityAction(removeLabel) { removeTrack(t); true },
                                )
                            },
                    ) {
                        TrackRow(
                            t, i, tracks.size, art, now.isCurrent(s.id), now.playing, showLiked && s.id in likedIds,
                            onClick = { vm.playSong(s.id) },
                            onLongClick = { if (!locked && !dragging) actions(target) },
                            shape = shape,
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = dragScale
                                    scaleY = dragScale
                                }
                                .shadow(lift.coerceAtLeast(0.dp), shape),
                            handle = {
                                Box(
                                    Modifier
                                        .size(48.dp) // the minimum touch target
                                        // The handle owns its touches: holding it before dragging mustn't
                                        // count as a long press on the row, which opens the actions sheet.
                                        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
                                        .draggableHandle(
                                            enabled = !locked,
                                            onDragStarted = {
                                                dragging = true
                                                stack.reorderingIndex = tracks.indexOfFirst { it.position == t.position }
                                                haptics.threshold()
                                            },
                                            onDragStopped = {
                                                dragging = false
                                                stack.reorderingIndex = -1
                                                save()
                                                haptics.release()
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(painterResource(AppIcons.DragHandle), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                        )
                    }
                }
            } else {
                // Smart lists: the swipes every song list has.
                SongSwipeRow(target, stack, i, tracks.size, Modifier.padding(horizontal = 12.dp)) { shape ->
                    TrackRow(
                        t, i, tracks.size, art, now.isCurrent(s.id), now.playing, showLiked && s.id in likedIds,
                        onClick = { vm.playSong(s.id) },
                        onLongClick = { actions(target) },
                        shape = shape,
                    )
                }
            }
        }
    }

    if (renaming) {
        PlaylistNameDialog(
            title = R.string.rename_playlist,
            confirm = R.string.save,
            initial = playlist?.name.orEmpty(),
            onConfirm = vm::rename,
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        DeletePlaylistDialog(
            name = playlist?.name.orEmpty(),
            onConfirm = { vm.delete(); onBack() },
            onDismiss = { deleting = false },
        )
    }
    if (pickingSongs) {
        val existingIds = remember(tracks) { tracks.mapTo(HashSet()) { it.song.id } }
        AddSongsSheet(
            songs = librarySongs,
            existingIds = existingIds,
            covers = covers,
            onAdd = { ids ->
                vm.addSongs(ids) { added ->
                    if (added > 0) {
                        scope.launch {
                            snackbars.currentSnackbarData?.dismiss()
                            snackbars.showSnackbar(resources.getQuantityString(R.plurals.added_songs_to_playlist, added, formatNumber(added)))
                        }
                    }
                }
            },
            onDismiss = { pickingSongs = false },
        )
    }
}

@Composable
private fun TrackRow(
    t: PlaylistTrack,
    index: Int,
    count: Int,
    art: java.io.File?,
    current: Boolean,
    playing: Boolean,
    liked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = segmentShape(index, count),
    handle: (@Composable () -> Unit)? = null,
) {
    MediaRow(
        title = androidx.compose.ui.text.AnnotatedString(t.song.title),
        subtitle = androidx.compose.ui.text.AnnotatedString(t.song.artist),
        index = index,
        count = count,
        onClick = onClick,
        onLongClick = onLongClick,
        art = art,
        current = current,
        playing = playing,
        liked = liked,
        shape = shape,
        action = handle,
        modifier = modifier,
    )
}
