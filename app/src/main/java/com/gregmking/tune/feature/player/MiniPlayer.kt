package com.gregmking.tune.feature.player

import com.gregmking.tune.core.motion.sharedElement
import com.gregmking.tune.core.motion.sharedContainer
import com.gregmking.tune.core.motion.SharedKeys
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.ui.compose.state.rememberCurrentMediaItemState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickCount
import com.gregmking.tune.core.design.AlbumTheme
import com.gregmking.tune.core.haptics.rememberHaptics
import com.gregmking.tune.core.ui.AppIcons
import com.gregmking.tune.core.ui.CoverArt

/**
 * Mini player above the nav bar (mockup: Main). Tap opens Now Playing, which grows out of it
 * (shared container and artwork). Its slot keeps its height while Now Playing is open, so the
 * page underneath never jumps. Hidden while nothing is loaded.
 */
@Composable
fun MiniPlayer(player: Player, seeds: Map<Long, Int>, expanded: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val item = rememberCurrentMediaItemState(player)
    val metadata = item.mediaMetadata
    if (item.mediaItem == null) return
    val playPause = rememberPlayPauseButtonState(player)
    val progress = rememberProgressStateWithTickCount(player, totalTickCount = 300)
    val haptics = rememberHaptics()
    Box(modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp).height(68.dp)) {
    AnimatedVisibility(visible = !expanded, enter = fadeIn(), exit = fadeOut()) {
    val visibility = this
    AlbumTheme(metadata.albumId?.let(seeds::get)) {
    val c = MaterialTheme.colorScheme

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(22.dp),
        color = c.primaryContainer,
        contentColor = c.onPrimaryContainer,
        shadowElevation = 2.dp,
        modifier = Modifier.sharedContainer(SharedKeys.PLAYER, RoundedCornerShape(22.dp), visibility).fillMaxSize(),
    ) {
        Box {
            Row(
                Modifier.fillMaxHeight().padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CoverArt(metadata.artFile, RoundedCornerShape(12.dp), 48.dp, Modifier.sharedElement(SharedKeys.PLAYER_ART, visibility))
                Column(Modifier.weight(1f)) {
                    Text(
                        metadata.title?.toString().orEmpty(),
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        metadata.artist?.toString().orEmpty(),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = c.onPrimaryContainer.copy(alpha = 0.78f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledIconButton(
                    onClick = { haptics.tick(); playPause.onClick() },
                    enabled = playPause.isEnabled,
                    shape = RoundedCornerShape(16.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = c.primary, contentColor = c.onPrimary),
                    modifier = Modifier.size(52.dp, 48.dp),
                ) {
                    Icon(
                        painterResource(if (playPause.showPlay) AppIcons.PlayArrowFilled else AppIcons.PauseFilled),
                        contentDescription = if (playPause.showPlay) "Play" else "Pause",
                    )
                }
            }
            // Thin progress line along the bottom edge.
            val fraction = progress.currentPositionProgress.coerceIn(0f, 1f)
            Box(
                Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).fillMaxWidth().height(3.dp)
                    .clip(RoundedCornerShape(2.dp)).background(c.primary.copy(alpha = 0.22f)),
            ) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c.primary))
            }
        }
    }
    }
    }
    }
}
