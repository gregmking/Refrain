package com.gregmking.refrain.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Fast scroller for long lists. A slim thumb appears while the list scrolls;
 * dragging it jumps through the list with a letter bubble and a tick each time the letter changes.
 */
@Composable
fun FastScroller(
    state: LazyGridState,
    label: (Int) -> String?,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
) {
    val total by remember(state) { derivedStateOf { state.layoutInfo.totalItemsCount } }
    if (total < 40) return
    val haptics = rememberHaptics()
    var dragging by remember(state) { mutableStateOf(false) }
    var dragFraction by remember(state) { mutableFloatStateOf(0f) }
    // Held for the whole drag: rows coming partly into view change it, and the list would jitter.
    var dragSpan by remember(state) { mutableIntStateOf(1) }
    var visible by remember { mutableStateOf(false) }

    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) visible = true else { delay(1500); visible = false }
    }
    val listFraction by remember(state) {
        derivedStateOf {
            (state.firstVisibleItemIndex.toFloat() / state.span()).coerceIn(0f, 1f)
        }
    }
    val fraction = if (dragging) dragFraction else listFraction
    // The first row to show, on the same scale as listFraction, so taking hold of the thumb leaves
    // the list where it is. The letter is for the row as far down the view as the thumb is down
    // the track, so it runs from the first letter to the last.
    val target = if (fraction >= 1f) total - 1 else (fraction * dragSpan).roundToInt()
    val currentLabel = if (dragging) label((fraction * (total - 1)).roundToInt()) else null

    LaunchedEffect(target, dragging) { if (dragging) state.scrollToItem(target) }
    LaunchedEffect(currentLabel) { if (currentLabel != null) haptics.tick() }
    // The bubble keeps its last letter while it shrinks away (a plain holder, not state, so
    // composition never writes state it reads).
    val kept = remember { arrayOf("") }
    if (currentLabel != null) kept[0] = currentLabel
    val shownLabel = kept[0]

    BoxWithConstraints(
        modifier
            .fillMaxHeight()
            .width(96.dp)
            .padding(top = topInset, bottom = bottomInset),
    ) {
        val density = LocalDensity.current
        val thumbHeight = 56.dp
        val track = maxHeight - thumbHeight
        if (track <= 0.dp) return@BoxWithConstraints // no room to scroll in
        val trackPx by rememberUpdatedState(with(density) { track.toPx() })
        val thumbY = track * fraction
        val thumbWidth by animateDpAsState(if (dragging) 10.dp else 6.dp, Motion.component(), label = "thumb")

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(Motion.fade()) + slideInHorizontally(Motion.component()) { it / 4 },
            exit = fadeOut(Motion.fade()) + slideOutHorizontally(Motion.component()) { it / 4 },
            modifier = Modifier.align(Alignment.TopEnd),
        ) {
            // If the thumb goes away mid-drag, its gesture ends without a word.
            DisposableEffect(state) { onDispose { dragging = false } }
            Box(Modifier.width(32.dp).fillMaxHeight()) {
                // Only the thumb takes touches, so the rows beside the rest of the track still do.
                Box(
                    Modifier
                        .offset(y = thumbY)
                        .size(32.dp, thumbHeight)
                        .pointerInput(state) {
                            detectVerticalDragGestures(
                                onDragStart = { dragSpan = state.span(); dragFraction = listFraction; dragging = true },
                                onDragEnd = { dragging = false },
                                onDragCancel = { dragging = false },
                            ) { _, dy -> dragFraction = (dragFraction + dy / trackPx).coerceIn(0f, 1f) }
                        },
                ) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-4).dp)
                            .size(thumbWidth, thumbHeight)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = currentLabel != null,
            enter = fadeIn(Motion.fade()) + scaleIn(Motion.component(), initialScale = 0.6f),
            exit = fadeOut(Motion.fade()) + scaleOut(Motion.component(), targetScale = 0.6f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-24).dp, y = thumbY - 4.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(32.dp, 32.dp, 4.dp, 32.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shadowElevation = 3.dp,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    val fade = Motion.fade<Float>()
                    val pop = Motion.component<Float>()
                    AnimatedContent(
                        targetState = shownLabel,
                        contentAlignment = Alignment.Center,
                        transitionSpec = {
                            (fadeIn(fade) + scaleIn(pop, initialScale = 0.78f))
                                .togetherWith(fadeOut(fade) + scaleOut(fade, targetScale = 0.78f))
                                .using(SizeTransform(clip = false))
                        },
                        label = "fast-scroll-letter",
                    ) { letter ->
                        Text(letter, style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
        }
    }
}

/** How many items the list scrolls past from its top to its end. */
private fun LazyGridState.span() = layoutInfo.let { it.totalItemsCount - it.visibleItemsInfo.size }.coerceAtLeast(1)
