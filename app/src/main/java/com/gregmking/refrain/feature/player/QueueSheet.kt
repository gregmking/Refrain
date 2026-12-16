package com.gregmking.refrain.feature.player

import android.os.Bundle
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.motion.ThresholdLatch
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.LocalLikedIds
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.SegmentGap
import com.gregmking.refrain.feature.playlists.PlaylistNameDialog
import com.gregmking.refrain.playback.Commands
import com.gregmking.refrain.playback.QueueArgs
import com.gregmking.refrain.playback.playOrder
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** One queued song. [key] stays unique when a song is queued twice. */
private class QueueEntry(val key: String, val windowIndex: Int, val item: MediaItem)

/** The queue in play order: the current song, where it sits in that order, and what follows. */
private class QueueSnapshot(val current: MediaItem?, val currentPosition: Int, val upNext: List<QueueEntry>) {
    companion object {
        fun of(player: Player): QueueSnapshot {
            val timeline = player.currentTimeline
            val order = player.playOrder()
            val position = order.indexOf(player.currentMediaItemIndex)
            val window = Timeline.Window()
            val seen = HashMap<String, Int>()
            val upNext = order.drop(position + 1).map { windowIndex ->
                val item = timeline.getWindow(windowIndex, window).mediaItem
                val n = seen.merge(item.mediaId, 1, Int::plus)
                QueueEntry("${item.mediaId}#$n", windowIndex, item)
            }
            return QueueSnapshot(player.currentMediaItem, position, upNext)
        }
    }
}

@Composable
private fun rememberQueue(player: Player): QueueSnapshot {
    var snapshot by remember(player) { mutableStateOf(QueueSnapshot.of(player)) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    )
                ) snapshot = QueueSnapshot.of(player)
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return snapshot
}

/**
 * The queue, from Now Playing: the current song, then what plays next in the order it will play.
 * Tap a song to play it, drag its handle to move it, swipe it away to take it out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(player: Player, onDismiss: () -> Unit, vm: PlayerViewModel = hiltViewModel()) {
    val queue = rememberQueue(player)
    val now = rememberNowPlaying(player)
    val likedIds = LocalLikedIds.current
    // Shown inside the sheet's own dialog window so confirmations aren't hidden behind it.
    val snackbars = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    // The list as shown: follows the player, except mid-drag, when it follows the finger.
    var upNext by remember { mutableStateOf(queue.upNext) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var savingPlaylist by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(queue) { if (dragFrom < 0) upNext = queue.upNext }
    val queueSongIds = remember(queue.current, upNext) {
        buildList {
            queue.current?.mediaId?.toLongOrNull()?.let(::add)
            upNext.forEach { it.item.mediaId.toLongOrNull()?.let(::add) }
        }
    }

    fun position(entry: QueueEntry) = upNext.indexOfFirst { it.key == entry.key }

    /** Up-next positions to play-order positions, for the service. */
    fun move(from: Int, to: Int) {
        if (from == to || from < 0 || to < 0) return
        val first = queue.currentPosition + 1
        (player as? MediaController)?.sendCustomCommand(
            SessionCommand(Commands.MOVE_IN_QUEUE, Bundle.EMPTY),
            QueueArgs.bundle(first + from, first + to),
        )
    }

    /** Checked against the song, in case the queue changed since it was drawn. */
    fun ifStillThere(entry: QueueEntry, action: (Int) -> Unit) {
        val index = entry.windowIndex
        if (index < player.mediaItemCount && player.getMediaItemAt(index).mediaId == entry.item.mediaId) action(index)
    }

    fun remove(entry: QueueEntry) {
        upNext = upNext.filterNot { it.key == entry.key }
        ifStillThere(entry) { player.removeMediaItem(it) }
    }

    val listState = rememberLazyListState()
    val reorder = rememberReorderableLazyListState(listState) { from, to ->
        val a = upNext.indexOfFirst { it.key == from.key }
        val b = upNext.indexOfFirst { it.key == to.key }
        if (a >= 0 && b >= 0 && a != b) {
            haptics.scrubTick()
            upNext = upNext.toMutableList().apply { add(b, removeAt(a)) }
        }
    }

    val compactHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } < 540.dp
    // On short landscape screens a half-height sheet only fits the current song; open expanded.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = compactHeight)) {
        val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // When partially expanded, the full-size Box extends past the bottom of the dialog window;
        // shift the snackbar up by that overflow so it stays visible above the navigation bar.
        var bottomOverflowPx by remember { mutableIntStateOf(0) }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val rootHeight = coords.findRootCoordinates().size.height
                    val boxBottom = coords.positionInRoot().y + coords.size.height
                    bottomOverflowPx = (boxBottom - rootHeight).roundToInt().coerceAtLeast(0)
                },
        ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp + navBar),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.queue),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (queueSongIds.isNotEmpty() || upNext.isNotEmpty()) {
                        Box {
                            var menuOpen by remember { mutableStateOf(false) }
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(painterResource(AppIcons.MoreVert), contentDescription = stringResource(R.string.more_options))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (queueSongIds.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.save_as_playlist)) },
                                        leadingIcon = { Icon(painterResource(AppIcons.AddToPlaylist), contentDescription = null) },
                                        onClick = { menuOpen = false; savingPlaylist = true },
                                    )
                                }
                                if (upNext.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.clear_up_next)) },
                                        leadingIcon = { Icon(painterResource(AppIcons.RemoveFromQueue), contentDescription = null) },
                                        onClick = {
                                            menuOpen = false
                                            haptics.press()
                                            upNext = emptyList()
                                            vm.clearUpNext()
                                            scope.launch {
                                                snackbars.currentSnackbarData?.dismiss()
                                                snackbars.showSnackbar(resources.getString(R.string.up_next_cleared))
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            queue.current?.let { current ->
                label(R.string.now_playing)
                item(key = "current") {
                    MediaRow(
                        title = current.mediaMetadata.title?.toString().orEmpty(),
                        subtitle = current.mediaMetadata.artist?.toString(),
                        index = 0,
                        count = 1,
                        onClick = {},
                        art = current.mediaMetadata.artFile,
                        current = true,
                        playing = now.playing,
                        liked = current.mediaId.toLongOrNull()?.let { it in likedIds } == true,
                    )
                }
            }
            label(if (upNext.isEmpty()) R.string.nothing_up_next else R.string.up_next)
            itemsIndexed(upNext, key = { _, entry -> entry.key }) { i, entry ->
                ReorderableItem(reorder, key = entry.key) { dragging ->
                    val lift by animateDpAsState(if (dragging) 8.dp else 0.dp, Motion.fade(), label = "lift")
                    val dragScale by animateFloatAsState(if (dragging) 1.02f else 1f, Motion.component(), label = "drag-scale")
                    val topCorner by animateDpAsState(
                        if (dragging || i == 0) 24.dp else 6.dp,
                        Motion.component(),
                        label = "top-corner",
                    )
                    val bottomCorner by animateDpAsState(
                        if (dragging || i == upNext.lastIndex) 24.dp else 6.dp,
                        Motion.component(),
                        label = "bottom-corner",
                    )
                    val topRadius = topCorner.coerceAtLeast(0.dp)
                    val bottomRadius = bottomCorner.coerceAtLeast(0.dp)
                    val shape = RoundedCornerShape(topRadius, topRadius, bottomRadius, bottomRadius)
                    val swipe = rememberSwipeToDismissBoxState()
                    val willDismiss = swipe.targetValue != SwipeToDismissBoxValue.Settled
                    val dismissLatch = remember(haptics) { ThresholdLatch { haptics.threshold() } }
                    LaunchedEffect(willDismiss) { dismissLatch.update(willDismiss) }
                    val dismissIconScale by animateFloatAsState(
                        if (willDismiss) 1.15f else 0.82f,
                        Motion.component(),
                        label = "dismiss-icon",
                    )
                    val moveUp = stringResource(R.string.move_up)
                    val moveDown = stringResource(R.string.move_down)
                    val removeLabel = stringResource(R.string.remove_from_queue)
                    SwipeToDismissBox(
                        state = swipe,
                        onDismiss = { remove(entry) },
                        backgroundContent = {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(bottom = SegmentGap)
                                    .clip(shape)
                                    .background(MaterialTheme.colorScheme.errorContainer)
                                    .padding(horizontal = 24.dp),
                                contentAlignment = if (swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                                    Alignment.CenterEnd
                                } else {
                                    Alignment.CenterStart
                                },
                            ) {
                                Icon(
                                    painterResource(AppIcons.RemoveFromQueue),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = dismissIconScale
                                        scaleY = dismissIconScale
                                    },
                                )
                            }
                        },
                        modifier = Modifier.semantics {
                            customActions = listOfNotNull(
                                CustomAccessibilityAction(moveUp) { move(i, i - 1); true }.takeIf { i > 0 },
                                CustomAccessibilityAction(moveDown) { move(i, i + 1); true }.takeIf { i < upNext.lastIndex },
                                CustomAccessibilityAction(removeLabel) { remove(entry); true },
                            )
                        },
                    ) {
                        MediaRow(
                            title = AnnotatedString(entry.item.mediaMetadata.title?.toString().orEmpty()),
                            subtitle = entry.item.mediaMetadata.artist?.toString()?.let(::AnnotatedString),
                            index = i,
                            count = upNext.size,
                            onClick = { ifStillThere(entry) { player.seekTo(it, 0); player.play() } },
                            art = entry.item.mediaMetadata.artFile,
                            liked = entry.item.mediaId.toLongOrNull()?.let { it in likedIds } == true,
                            shape = shape,
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = dragScale
                                    scaleY = dragScale
                                }
                                .shadow(lift, shape),
                            action = {
                                Box(
                                    Modifier
                                        .size(48.dp) // the minimum touch target
                                        .draggableHandle(
                                            onDragStarted = { dragFrom = position(entry); haptics.threshold() },
                                            onDragStopped = {
                                                move(dragFrom, position(entry))
                                                dragFrom = -1
                                                haptics.release()
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(AppIcons.DragHandle),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
        SnackbarHost(
            snackbars,
            Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(0, -bottomOverflowPx) }
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        )
        }
    }
    if (savingPlaylist) {
        PlaylistNameDialog(
            title = R.string.save_as_playlist,
            confirm = R.string.save,
            onConfirm = { name ->
                vm.saveQueueAsPlaylist(name, queueSongIds) { saved ->
                    if (saved) {
                        scope.launch {
                            snackbars.currentSnackbarData?.dismiss()
                            snackbars.showSnackbar(resources.getString(R.string.saved_as_playlist, name))
                        }
                    }
                }
            },
            onDismiss = { savingPlaylist = false },
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.label(text: Int) = item(key = "label-$text") {
    Row(Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.Start) {
        Text(
            stringResource(text),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
    }
}
