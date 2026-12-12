package com.gregmking.tune.feature.player

import com.gregmking.tune.core.motion.Motion
import com.gregmking.tune.core.haptics.rememberHaptics
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Seek bar (mockup: Now Playing): a wavy played part that flattens when paused, a tall thin
 * handle, then a flat track. Drag or tap to seek; [onSeek] fires once, on release.
 */
@Composable
fun WavySeekBar(
    progress: Float,
    playing: Boolean,
    onSeek: (Float) -> Unit,
    valueText: String,
    modifier: Modifier = Modifier,
    durationMs: Long = 0L,
    onScrub: (Float?) -> Unit = {},
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val haptics = rememberHaptics()
    // A light tick for every 10 seconds scrubbed past (02 §3), and a soft end on release.
    val bucket = dragging?.let { if (durationMs > 0) (it * durationMs / 10_000).toLong() else null }
    val lastBucket = remember { longArrayOf(-1) }
    LaunchedEffect(bucket) {
        if (bucket == null) { lastBucket[0] = -1; return@LaunchedEffect }
        if (lastBucket[0] >= 0 && bucket != lastBucket[0]) haptics.scrubTick()
        lastBucket[0] = bucket
    }
    // The handle widens while held.
    val handleWidth by animateDpAsState(if (dragging != null) 8.dp else 4.dp, Motion.component(), label = "handle")
    val shown = (dragging ?: progress).coerceIn(0f, 1f)
    val amplitude by animateFloatAsState(if (playing && dragging == null) 1f else 0f, tween(400), label = "amplitude")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "phase",
    )
    val seek by rememberUpdatedState(onSeek)
    val scrub by rememberUpdatedState(onScrub)
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.secondaryContainer

    Canvas(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                contentDescription = "Seek"
                stateDescription = valueText
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { seek(it.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) {
                detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = (it.x / size.width).coerceIn(0f, 1f); scrub(dragging) },
                    onDragEnd = { dragging?.let(seek); dragging = null; scrub(null); haptics.gestureEnd() },
                    onDragCancel = { dragging = null; scrub(null) },
                    onHorizontalDrag = { change, _ ->
                        dragging = (change.position.x / size.width).coerceIn(0f, 1f); scrub(dragging)
                    },
                )
            },
    ) {
        val stroke = 4.dp.toPx()
        val gap = 6.dp.toPx()
        val handleW = handleWidth.toPx()
        val cy = size.height / 2
        val x = shown * size.width

        // Played part: a sine wave travelling right while playing.
        val end = x - gap - handleW / 2
        if (end > stroke / 2) {
            val wavelength = 24.dp.toPx()
            val amp = 3.dp.toPx() * amplitude
            val path = Path()
            var px = stroke / 2
            path.moveTo(px, cy)
            while (px < end) {
                px = (px + 2f).coerceAtMost(end)
                val y = cy + amp * sin(2 * PI * (px / wavelength - phase)).toFloat()
                path.lineTo(px, y)
            }
            drawPath(path, active, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        // Handle.
        val handleH = 28.dp.toPx()
        drawRoundRect(
            active,
            topLeft = Offset(x - handleW / 2, cy - handleH / 2),
            size = Size(handleW, handleH),
            cornerRadius = CornerRadius(handleW / 2),
        )
        // Remaining part.
        val start = x + handleW / 2 + gap
        if (start < size.width - stroke / 2) {
            drawLine(inactive, Offset(start, cy), Offset(size.width - stroke / 2, cy), stroke, StrokeCap.Round)
        }
    }
}
