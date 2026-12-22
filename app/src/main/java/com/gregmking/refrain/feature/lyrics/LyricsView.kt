package com.gregmking.refrain.feature.lyrics

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import kotlinx.coroutines.launch

/**
 * Lyrics in the cover's place on Now Playing. Synced lyrics follow the song: the line being sung
 * is bright, the rest dimmed, and the list keeps it a third of the way down. Scrolling by hand
 * pauses that for a few seconds; tapping a line jumps the song there. [clearTop] is how far down
 * buttons sit over the view: no lyrics show under them, and the top fade starts below them.
 */
@Composable
fun LyricsView(
    state: LyricsState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    clearTop: Dp = 0.dp,
) {
    when (state) {
        LyricsState.Loading -> Message(modifier, loading = true)
        LyricsState.NotFound -> Message(modifier, R.string.lyrics_not_found, R.string.lyrics_not_found_detail)
        LyricsState.Untagged -> Message(modifier, R.string.lyrics_not_found, R.string.lyrics_untagged_detail)
        LyricsState.LookupOff -> Message(modifier, R.string.lyrics_lookup_off, R.string.lyrics_lookup_off_detail)
        LyricsState.Offline -> Message(modifier, R.string.lyrics_offline, R.string.lyrics_offline_detail, onRetry)
        LyricsState.Failed -> Message(modifier, R.string.lyrics_failed, R.string.lyrics_failed_detail, onRetry)
        is LyricsState.Found -> when (val lyrics = state.lyrics) {
            is Lyrics.Synced -> SyncedLyrics(lyrics.lines, positionMs, onSeek, clearTop, modifier)
            is Lyrics.Plain -> PlainLyrics(lyrics.lines, clearTop, modifier)
            Lyrics.Instrumental -> Message(modifier, R.string.lyrics_instrumental, R.string.lyrics_instrumental_detail)
        }
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    clearTop: Dp,
    modifier: Modifier,
) {
    // Start already positioned on the current line so opening mid-song never jumps from line 0.
    val list = remember(lines) { LazyListState(firstVisibleItemIndex = Lrc.activeIndex(lines, positionMs() + LEAD_MS).coerceAtLeast(0)) }
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val active by remember(lines) { derivedStateOf { Lrc.activeIndex(lines, positionMs() + LEAD_MS) } }
    val dragged by list.interactionSource.collectIsDraggedAsState()
    var touchedAt by remember { mutableLongStateOf(0L) }
    var placed by remember(lines) { mutableStateOf(false) }
    // Held while a finger scrolls, and timed from when it lets go: not from the view opening,
    // which would hold auto-scroll back for the first few seconds every time.
    LaunchedEffect(dragged) {
        if (dragged) touchedAt = Long.MAX_VALUE
        else if (touchedAt == Long.MAX_VALUE) touchedAt = SystemClock.uptimeMillis()
    }
    LaunchedEffect(active, lines) {
        val target = active.coerceAtLeast(0)
        when {
            !placed -> { placed = true }
            touchedAt != Long.MAX_VALUE && (touchedAt == 0L || SystemClock.uptimeMillis() - touchedAt > HAND_SCROLL_PAUSE_MS) ->
                list.animateScrollToItem(target)
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(modifier) {
        LazyColumn(
            state = list,
            // The line being sung sits a third of the way down, or just below the fade under the
            // buttons when they reach further.
            contentPadding = PaddingValues(
                start = 24.dp, end = 24.dp, top = maxOf(maxHeight * 0.3f, clearTop + maxHeight * FADE), bottom = maxHeight * 0.6f,
            ),
            modifier = Modifier.fillMaxSize().fadingEdges(clearTop),
        ) {
            itemsIndexed(lines) { i, line ->
                val isCurrent = i == active
                val alpha by animateFloatAsState(
                    if (isCurrent) 1f else DIM, MaterialTheme.motionScheme.fastEffectsSpec(), label = "lyric-line",
                )
                val scale = animateFloatAsState(
                    if (isCurrent) 1f else INACTIVE_SCALE, Motion.component(), label = "lyric-scale",
                )
                // Tint the text color directly rather than setting graphicsLayer alpha inside the
                // offscreen DstIn LazyColumn (transform-only graphicsLayer avoids nested offscreen layers).
                Text(
                    line.text.ifEmpty { "♪" },
                    style = lineStyle(),
                    color = LocalContentColor.current.copy(alpha = alpha),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val s = scale.value
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                        }
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            touchedAt = 0L
                            haptics.press()
                            onSeek(line.timeMs)
                            if (i == active) scope.launch { list.animateScrollToItem(i) }
                        }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PlainLyrics(lines: List<String>, clearTop: Dp, modifier: Modifier) {
    LazyColumn(
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = clearTop + 72.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxSize().fadingEdges(clearTop),
    ) {
        item {
            Text(
                stringResource(R.string.lyrics_not_synced),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        itemsIndexed(lines) { _, line ->
            Text(line.ifEmpty { " " }, style = lineStyle().copy(fontSize = 22.sp, lineHeight = 29.sp))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Message(
    modifier: Modifier,
    @StringRes title: Int = 0,
    @StringRes detail: Int = 0,
    onRetry: (() -> Unit)? = null,
    loading: Boolean = false,
) {
    Column(
        modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (loading) {
            LoadingIndicator()
            return@Column
        }
        Icon(
            painterResource(AppIcons.Lyrics),
            contentDescription = null,
            tint = LocalContentColor.current.copy(alpha = 0.6f),
            modifier = Modifier.size(32.dp).padding(bottom = 4.dp),
        )
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
        Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onRetry != null) TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
    }
}

/**
 * Lines fade out at the top and bottom of the area instead of being cut off. Nothing shows in the
 * top [clearTop], and the top fade starts below it.
 */
private fun Modifier.fadingEdges(clearTop: Dp) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (size.height <= 0f) return@drawWithContent
        val clear = (clearTop.toPx() / size.height).coerceIn(0f, 1f - 2 * FADE)
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent, clear to Color.Transparent, clear + FADE to Color.Black,
                1f - FADE to Color.Black, 1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/** How much of the area's height each fading edge takes. */
private const val FADE = 0.14f

@Composable
private fun lineStyle() = MaterialTheme.typography.headlineSmall.copy(
    fontSize = 26.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp,
)

/** Lines light up this much before their timestamp, so they land with the singing, not after. */
private const val LEAD_MS = 150L
private const val HAND_SCROLL_PAUSE_MS = 3_000L
private const val DIM = 0.38f
private const val INACTIVE_SCALE = 0.95f
