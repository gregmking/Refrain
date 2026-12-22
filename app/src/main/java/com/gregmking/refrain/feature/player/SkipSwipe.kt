package com.gregmking.refrain.feature.player

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.gregmking.refrain.core.haptics.Haptics
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.ThresholdLatch
import com.gregmking.refrain.core.motion.rubberBand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Swipe-to-skip on the mini player. The content follows the finger;
 * past [THRESHOLD] of its width (or on a fling) it leaves and the next or previous song slides
 * in from the other side. With nowhere to go it resists, springs back and buzzes a reject.
 * Song changes from buttons or the queue running on also cross-slide, in the matching direction.
 */
@Stable
class SkipSwipe internal constructor(
    private val player: Player,
    private val scope: CoroutineScope,
    private val haptics: Haptics,
    private val settle: AnimationSpec<Float>,
    private val flingPx: Float,
) {
    val offset = Animatable(0f)
    internal var width by mutableFloatStateOf(1f)
    private var raw = 0f
    /** Where the next song's content enters from, in widths (+ is the right). */
    private var incoming = 0f
    private var incomingAt = 0L
    private val latch = ThresholdLatch { haptics.threshold() }

    /** How far the content has moved, as a fraction of its width (−1..1). */
    val fraction: Float get() = (offset.value / width).coerceIn(-1f, 1f)

    /** Buttons call this before skipping, so the new song slides in from the matching side. */
    fun announce(next: Boolean) = expect(if (next) BUTTON_ENTRY else -BUTTON_ENTRY)

    private fun expect(from: Float) { incoming = from; incomingAt = SystemClock.uptimeMillis() }

    internal fun mediaChanged() {
        val fresh = SystemClock.uptimeMillis() - incomingAt < 1_500
        val from = if (fresh && incoming != 0f) incoming else BUTTON_ENTRY
        incoming = 0f
        scope.launch {
            offset.snapTo(from * width)
            offset.animateTo(0f, settle)
        }
    }

    private fun canGo(d: Float) = when {
        d < 0f -> player.hasNextMediaItem()
        d > 0f -> player.hasPreviousMediaItem()
        else -> true
    }

    internal val drag = DraggableState { delta ->
        raw += delta
        val allowed = canGo(raw)
        val shown = if (allowed) raw else rubberBand(raw, width * 0.08f)
        // Snap now (see the sheet drag in AppShell): a queued snap would cancel the settle.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { offset.snapTo(shown) }
        latch.update(allowed && abs(raw) > width * THRESHOLD)
    }

    internal suspend fun dragStarted() {
        offset.stop()
        raw = offset.value
        latch.reset()
    }

    internal suspend fun dragStopped(velocity: Float) {
        val dir = sign(raw)
        val flung = abs(velocity) > flingPx && sign(velocity) == dir
        val past = dir != 0f && (abs(raw) > width * THRESHOLD || flung)
        val allowed = canGo(raw)
        raw = 0f
        latch.reset()
        if (past && allowed) {
            // Leave in the swipe direction, then skip; the new song enters from the other side.
            offset.animateTo(dir * width, tween(EXIT_MS))
            expect(-dir)
            val left = player.currentMediaItem?.mediaId
            if (dir < 0f) player.seekToNextMediaItem() else player.seekToPreviousMediaItem()
            // The same song again (queued twice in a row, or alone on repeat): its id doesn't
            // change, so nothing else would bring it in.
            if (player.currentMediaItem?.mediaId == left) mediaChanged()
            // If the song somehow doesn't change, bring the old one back rather than leave a gap.
            scope.launch {
                delay(1_000)
                if (incoming != 0f) { incoming = 0f; offset.animateTo(0f, settle) }
            }
        } else {
            if (past) haptics.reject()
            offset.animateTo(0f, settle, initialVelocity = velocity)
        }
    }

    private companion object {
        const val THRESHOLD = 0.3f
        const val BUTTON_ENTRY = 0.35f
        const val EXIT_MS = 140
    }
}

@Composable
fun rememberSkipSwipe(player: Player, mediaId: String?): SkipSwipe {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val settle = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val fling = with(LocalDensity.current) { 900.dp.toPx() }
    val swipe = remember(player) { SkipSwipe(player, scope, haptics, settle, fling) }
    var last by remember { mutableStateOf(mediaId) }
    LaunchedEffect(mediaId) {
        if (mediaId != last) {
            if (last != null && mediaId != null) swipe.mediaChanged()
            last = mediaId
        }
    }
    return swipe
}

/** Makes this the area that takes the horizontal swipe. */
fun Modifier.skipSwipeInput(swipe: SkipSwipe): Modifier = this
    .onSizeChanged { swipe.width = it.width.toFloat().coerceAtLeast(1f) }
    .draggable(
        swipe.drag,
        Orientation.Horizontal,
        onDragStarted = { swipe.dragStarted() },
        onDragStopped = { swipe.dragStopped(it) },
    )

/** Moves this content with the swipe; [parallax] < 1 lags it behind, for text under the art. */
fun Modifier.skipSwipeContent(swipe: SkipSwipe, parallax: Float = 1f): Modifier = graphicsLayer {
    translationX = swipe.offset.value * parallax
    alpha = 1f - abs(swipe.fraction) * 0.75f
}
