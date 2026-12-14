@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.feature.player

import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberCurrentMediaItemState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickCount
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.AlbumTheme
import com.gregmking.refrain.core.design.SECONDARY_TEXT_RATIO
import com.gregmking.refrain.core.design.TEXT_RATIO
import com.gregmking.refrain.core.design.readableOn
import com.gregmking.refrain.core.design.rememberArtEdges
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.motion.ThresholdLatch
import com.gregmking.refrain.core.motion.rubberBand
import com.gregmking.refrain.core.ui.CoverArt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Mini player above the nav bar. Tap opens Now Playing, which grows out of it (shared
 * container and artwork). Its slot keeps its height while Now Playing is open, so the page
 * underneath never jumps. Hidden while nothing is loaded. Swiping sideways skips songs; screen
 * readers get the same as Next song and Previous song actions.
 */
@Composable
fun MiniPlayer(player: Player, seeds: Map<Long, Int>, expanded: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val item = rememberCurrentMediaItemState(player)
    // Keep showing the last song while the card leaves, so it doesn't blank on the way out.
    val lastShown = remember { LastShown(item.mediaMetadata) }
    val metadata = if (item.mediaItem != null) item.mediaMetadata else lastShown.metadata
    SideEffect { if (item.mediaItem != null) lastShown.metadata = item.mediaMetadata }
    // Measures the cover's edges ahead of time, so Now Playing opens already in its colors.
    rememberArtEdges(metadata.artFile)
    val playPause = rememberPlayPauseButtonState(player)
    val haptics = rememberHaptics()
    val swipe = rememberSkipSwipe(player, item.mediaItem?.mediaId)
    // Swipe up opens Now Playing: the card lifts a little with resistance and ticks at the point
    // where letting go will open it.
    val scope = rememberCoroutineScope()
    val lift = remember { Animatable(0f) }
    var rawLift by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val openAt = with(density) { 28.dp.toPx() }
    val openLatch = remember(haptics) { ThresholdLatch { haptics.threshold() } }
    val liftSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val liftState = rememberDraggableState { delta ->
        rawLift = (rawLift + delta).coerceAtMost(0f)
        // Snap now: a queued snap landing after release would cancel the settle (see AppShell).
        scope.launch(start = CoroutineStart.UNDISPATCHED) { lift.snapTo(rubberBand(rawLift, openAt * 1.6f)) }
        openLatch.update(-rawLift > openAt)
    }
    // The card rises in from below when playback first starts, and sinks away when it ends.
    AnimatedVisibility(
        visible = item.mediaItem != null,
        enter = expandVertically(Motion.surface(), expandFrom = Alignment.Top) + slideInVertically(Motion.surface()) { it } + fadeIn(Motion.fade()),
        exit = shrinkVertically(Motion.surface(), shrinkTowards = Alignment.Top) + slideOutVertically(Motion.surface()) { it } + fadeOut(Motion.fade()),
    ) {
    Box(
        modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp).heightIn(min = 68.dp) // grows with large text
            .draggable(
                liftState,
                Orientation.Vertical,
                enabled = !expanded,
                onDragStarted = { rawLift = 0f; openLatch.reset() },
                onDragStopped = { v ->
                    val open = -rawLift > openAt || v < -with(density) { 900.dp.toPx() }
                    rawLift = 0f
                    if (open) onOpen()
                    lift.animateTo(0f, liftSpec, initialVelocity = v)
                },
            )
            .skipSwipeInput(swipe)
            .graphicsLayer { translationY = lift.value },
    ) {
    AnimatedVisibility(visible = !expanded, enter = fadeIn(), exit = fadeOut()) {
    // Only tick progress while the mini player is visible; Now Playing has its own seek bar.
    val progress = rememberProgressStateWithTickCount(player, totalTickCount = 300)
    AlbumTheme(metadata.albumId?.let(seeds::get)) {
    val c = MaterialTheme.colorScheme
    // Album containers can be mid-tones, where the scheme's on-color reads weakly: keep its tint
    // but at Material's text contrast.
    val nextSong = stringResource(R.string.next_song)
    val previousSong = stringResource(R.string.previous_song)
    val titleColor = remember(c) { readableOn(c.primaryContainer, c.onPrimaryContainer, TEXT_RATIO) }
    val artistColor = remember(c) { readableOn(c.primaryContainer, c.onPrimaryContainer, SECONDARY_TEXT_RATIO) }
    val progressColor = remember(c) { readableOn(c.primaryContainer, c.primary, SECONDARY_TEXT_RATIO) }

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(22.dp),
        color = c.primaryContainer,
        contentColor = titleColor,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().semantics {
            customActions = listOf(
                CustomAccessibilityAction(nextSong) { player.seekToNextMediaItem(); true },
                CustomAccessibilityAction(previousSong) { player.seekToPreviousMediaItem(); true },
            )
        },
    ) {
        Box {
            Row(
                Modifier.heightIn(min = 68.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CoverArt(metadata.artFile, RoundedCornerShape(12.dp), 48.dp, Modifier.skipSwipeContent(swipe))
                Column(Modifier.weight(1f).skipSwipeContent(swipe, parallax = 0.6f)) {
                    Text(
                        metadata.title?.toString().orEmpty(),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        metadata.artist?.toString().orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = artistColor,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                // Rounded square while playing, pill while paused, tighter while pressed.
                val playSource = remember { MutableInteractionSource() }
                val down by playSource.collectIsPressedAsState()
                val corner by animateDpAsState(
                    when { down -> 10.dp; playPause.showPlay -> 24.dp; else -> 16.dp }, Motion.component(), label = "mini-play",
                )
                FilledIconButton(
                    onClick = { haptics.press(); playPause.onClick() },
                    enabled = playPause.isEnabled,
                    shape = RoundedCornerShape(corner),
                    interactionSource = playSource,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.primary, contentColor = c.onPrimary),
                    modifier = Modifier.size(52.dp, 48.dp),
                ) {
                    PlayPauseIcon(!playPause.showPlay)
                }
            }
            // Thin progress line along the bottom edge. The position is read while drawing, so
            // each tick redraws the line alone rather than recomposing the whole card.
            Box(
                Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(2.dp)).background(progressColor.copy(alpha = 0.26f))
                    .drawBehind {
                        val fraction = progress.currentPositionProgress.coerceIn(0f, 1f)
                        drawRoundRect(progressColor, size = size.copy(width = size.width * fraction), cornerRadius = CornerRadius(2.dp.toPx()))
                    },
            )
        }
    }
    }
    }
    }
    }
}

/** The song the card last showed; written after composition, read while the card leaves. */
private class LastShown(var metadata: MediaMetadata)
