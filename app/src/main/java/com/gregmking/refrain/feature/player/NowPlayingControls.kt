@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.feature.player

import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import com.gregmking.refrain.R
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.trackLength

internal val MODE_BUTTON = 48.dp

/**
 * Shuffle or repeat: a plain icon when off, and on, Material's selected-state pair
 * (secondaryContainer / onSecondaryContainer) from the album's scheme, as a navigation bar's active tab.
 */
@Composable
internal fun ModeButton(icon: Int, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val corner by animateDpAsState(
        when {
            pressed -> 12.dp
            on -> 16.dp
            else -> 24.dp
        },
        Motion.component(),
        label = "mode-corner",
    )
    val containerColor by animateColorAsState(if (on) c.secondaryContainer else Color.Transparent, Motion.fade(), label = "mode-bg")
    val contentColor by animateColorAsState(if (on) c.onSecondaryContainer else c.onSurfaceVariant, Motion.fade(), label = "mode-fg")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = containerColor,
        contentColor = contentColor,
        interactionSource = source,
        modifier = Modifier.size(MODE_BUTTON),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

/**
 * Previous / next transport button: a filled tonal button (secondaryContainer / onSecondaryContainer
 * from the album's scheme), Material's default for a medium-emphasis action.
 */
@Composable
internal fun SkipButton(
    icon: Int,
    label: String,
    enabled: Boolean,
    width: Dp,
    pressed: Boolean,
    source: MutableInteractionSource,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (pressed) 16.dp else 26.dp, Motion.component(), label = "skip-corner")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = c.secondaryContainer,
        contentColor = c.onSecondaryContainer,
        interactionSource = source,
        modifier = Modifier.size(width, 76.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(32.dp))
        }
    }
}

/**
 * The seek bar and its times. The position changes ten times a second: the bar reads it while
 * drawing, and the elapsed time only recomposes this when the second it shows changes.
 */
@Composable
internal fun SeekSection(
    player: Player,
    progress: ProgressStateWithTickInterval,
    metadataDurationMs: Long?,
    playing: Boolean,
    onScrubbing: (Boolean) -> Unit,
    timeColor: Color,
) {
    val duration = progress.durationMs.takeIf { it > 0 } ?: metadataDurationMs ?: 0L
    var scrub by remember { mutableStateOf<Float?>(null) }
    val currentDuration by rememberUpdatedState(duration)
    val elapsed by remember(progress) {
        derivedStateOf { trackLength(scrub?.let { (it * currentDuration).toLong() } ?: progress.currentPositionMs) }
    }
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
        WavySeekBar(
            progress = { if (duration > 0) progress.currentPositionMs.toFloat() / duration else 0f },
            playing = playing,
            onSeek = { player.seekTo((it * duration).toLong()) },
            onScrub = { scrub = it },
            onTouch = onScrubbing,
            valueText = stringResource(R.string.position_of_duration, elapsed, trackLength(duration)),
        )
        val elapsedColor by animateColorAsState(
            if (scrub != null) MaterialTheme.colorScheme.primary else timeColor,
            Motion.fade(),
            label = "elapsed-color",
        )
        val timeStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, fontFeatureSettings = "tnum")
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(elapsed, style = timeStyle, color = elapsedColor)
            Text(trackLength(duration), style = timeStyle, color = timeColor)
        }
    }
}
