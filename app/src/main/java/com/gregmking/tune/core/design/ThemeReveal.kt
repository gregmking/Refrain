package com.gregmking.tune.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import kotlin.math.hypot

/**
 * Where the next theme change came from, in window coordinates. The theme picker sets it on
 * tap; a change from anywhere else reveals from the middle of the screen.
 */
object ThemeRevealOrigin {
    var next: Offset? = null
}

/**
 * Re-themes the app with a circular reveal (02 §3, theme picker): the old theme stays on screen
 * as a snapshot, and the new theme grows out of the tap point as a widening circle.
 */
@Composable
fun ThemeRevealHost(theme: ThemeMode, content: @Composable (ThemeMode) -> Unit) {
    val layer = rememberGraphicsLayer()
    var applied by remember { mutableStateOf(theme) }
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    var center by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val radius = remember { Animatable(0f) }
    // A timed ease rather than a spring: a spring covers most of a screen-sized radius in its
    // first few frames, so the reveal would read as a flash instead of a wipe.
    val spec = remember { tween<Float>(REVEAL_MS, easing = FastOutSlowInEasing) }

    LaunchedEffect(theme) {
        if (theme == applied) return@LaunchedEffect
        val full = size.toSize()
        center = ThemeRevealOrigin.next ?: Offset(full.width / 2, full.height / 2)
        ThemeRevealOrigin.next = null
        snapshot = runCatching { layer.toImageBitmap() }.getOrNull()
        applied = theme
        // Far enough to clear the corner furthest from the tap.
        val reach = listOf(Offset.Zero, Offset(full.width, 0f), Offset(0f, full.height), Offset(full.width, full.height))
            .maxOf { hypot(it.x - center.x, it.y - center.y) }
        radius.snapTo(0f)
        radius.animateTo(reach, spec)
        snapshot = null
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .drawWithContent {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                snapshot?.let { old ->
                    val hole = Path().apply { addOval(Rect(center, radius.value)) }
                    clipPath(hole, ClipOp.Difference) { drawImage(old) }
                }
            },
    ) {
        content(applied)
    }
}

private const val REVEAL_MS = 600
