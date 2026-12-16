package com.gregmking.refrain.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion

/**
 * Connected button pair. Outer corners are fully round, the inner ones small; pressing a button
 * tightens its corners and widens it slightly while its neighbour yields, matching M3E ButtonGroup.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayShuffleButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    val pressed = RoundedCornerShape(16.dp)
    val haptics = rememberHaptics()
    val playSource = remember { MutableInteractionSource() }
    val shuffleSource = remember { MutableInteractionSource() }
    val playDown by playSource.collectIsPressedAsState()
    val shuffleDown by shuffleSource.collectIsPressedAsState()
    val playWeight by animateFloatAsState(
        1f + when { playDown -> 0.06f; shuffleDown -> -0.06f; else -> 0f },
        Motion.component(),
        label = "play-weight",
    )
    val shuffleWeight by animateFloatAsState(
        1f + when { shuffleDown -> 0.06f; playDown -> -0.06f; else -> 0f },
        Motion.component(),
        label = "shuffle-weight",
    )
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button(
            onClick = { haptics.press(); onPlay() },
            shapes = ButtonShapes(RoundedCornerShape(28.dp, 8.dp, 8.dp, 28.dp), pressed),
            interactionSource = playSource,
            modifier = Modifier.weight(playWeight).height(56.dp),
        ) {
            Icon(painterResource(AppIcons.PlayArrowFilled), contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            FitText(stringResource(R.string.play), style = MaterialTheme.typography.titleMedium, minSize = 13.sp)
        }
        FilledTonalButton(
            onClick = { haptics.press(); onShuffle() },
            shapes = ButtonShapes(RoundedCornerShape(8.dp, 28.dp, 28.dp, 8.dp), pressed),
            interactionSource = shuffleSource,
            modifier = Modifier.weight(shuffleWeight).height(56.dp),
        ) {
            Icon(painterResource(AppIcons.Shuffle), contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            FitText(stringResource(R.string.shuffle), style = MaterialTheme.typography.titleMedium, minSize = 13.sp)
        }
    }
}
