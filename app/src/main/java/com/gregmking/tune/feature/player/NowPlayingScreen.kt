package com.gregmking.tune.feature.player

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.gregmking.tune.core.motion.sharedElement
import com.gregmking.tune.core.motion.sharedContainer
import com.gregmking.tune.core.motion.SharedKeys
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.ui.compose.state.rememberCurrentMediaItemState
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import com.gregmking.tune.core.design.AlbumTheme
import com.gregmking.tune.core.haptics.rememberHaptics
import com.gregmking.tune.core.motion.Motion
import com.gregmking.tune.core.ui.AppIcons
import com.gregmking.tune.core.ui.CoverArt
import com.gregmking.tune.core.ui.trackLength
import com.gregmking.tune.playback.PlayContext
import com.gregmking.tune.playback.PlaybackExtras

/**
 * Now Playing (mockup: NowPlaying): source label, big art, title and artist with the shuffle
 * toggle, wavy seek bar, previous / play-pause / next, and the audio output chip.
 */
@Composable
fun NowPlayingScreen(
    player: Player,
    seeds: Map<Long, Int>,
    visibility: AnimatedVisibilityScope,
    onCollapse: () -> Unit,
    onAlbum: (Long) -> Unit,
    onArtist: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val item = rememberCurrentMediaItemState(player)
    val metadata = item.mediaMetadata
    val source = rememberPlaylistMetadata(player)
    val playPause = rememberPlayPauseButtonState(player)
    val previous = rememberPreviousButtonState(player)
    val next = rememberNextButtonState(player)
    val shuffle = rememberShuffleButtonState(player)
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = 100)
    val haptics = rememberHaptics()
    val swipe = rememberSkipSwipe(player, item.mediaItem?.mediaId)
    AlbumTheme(metadata.albumId?.let(seeds::get)) {
    val c = MaterialTheme.colorScheme

    val sourceKind = source.extras?.getString(PlaybackExtras.CONTEXT_KIND)
    val sourceId = source.extras?.getLong(PlaybackExtras.CONTEXT_ID) ?: 0
    val openSource: (() -> Unit)? = when (PlayContext.of(sourceKind, sourceId)) {
        is PlayContext.Album -> { { onAlbum(sourceId) } }
        is PlayContext.Artist -> { { onArtist(sourceId) } }
        else -> null
    }

    Column(
        modifier
            .sharedContainer(SharedKeys.PLAYER, RoundedCornerShape(22.dp), visibility, scaleContent = true)
            .fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCollapse) {
                Icon(painterResource(AppIcons.KeyboardArrowDown), contentDescription = "Collapse", modifier = Modifier.size(28.dp))
            }
            Column(
                Modifier.weight(1f).then(
                    if (openSource != null) Modifier.clickable(role = Role.Button, onClick = openSource) else Modifier,
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    source.subtitle?.toString().orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    color = c.onSurfaceVariant,
                )
                Text(
                    source.title?.toString().orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(48.dp))
        }

        // Art takes what's left so the controls always fit; square when there's room.
        // Swipe the art to skip; the whole art row takes the gesture, edge to edge.
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().skipSwipeInput(swipe).padding(start = 24.dp, end = 24.dp, top = 28.dp), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight)
            CoverArt(
                metadata.artFile,
                RoundedCornerShape(32.dp),
                side,
                Modifier.skipSwipeContent(swipe).sharedElement(SharedKeys.PLAYER_ART, visibility).shadow(16.dp, RoundedCornerShape(32.dp), ambientColor = c.scrim, spotColor = c.scrim),
            )
        }

        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).skipSwipeContent(swipe, parallax = 0.35f)) {
                Text(
                    metadata.title?.toString().orEmpty(),
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val artistId = metadata.artistId
                Text(
                    metadata.artist?.toString().orEmpty(),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                    color = c.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (artistId != null) Modifier.clickable(role = Role.Button) { onArtist(artistId) } else Modifier,
                )
            }
            val on = shuffle.shuffleOn
            val corner by animateDpAsState(if (on) 18.dp else 26.dp, Motion.component(), label = "shuffle-corner")
            Surface(
                onClick = { haptics.toggle(!on); shuffle.onClick() },
                enabled = shuffle.isEnabled,
                shape = RoundedCornerShape(corner),
                color = if (on) c.secondaryContainer else c.surface,
                contentColor = if (on) c.onSecondaryContainer else c.onSurfaceVariant,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(AppIcons.Shuffle), contentDescription = if (on) "Shuffle on" else "Shuffle off")
                }
            }
        }

        val duration = progress.durationMs.takeIf { it > 0 } ?: metadata.durationMs ?: 0L
        var scrub by remember { mutableStateOf<Float?>(null) }
        val position = scrub?.let { (it * duration).toLong() } ?: progress.currentPositionMs
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
            WavySeekBar(
                progress = if (duration > 0) progress.currentPositionMs.toFloat() / duration else 0f,
                playing = !playPause.showPlay,
                onSeek = { player.seekTo((it * duration).toLong()) },
                durationMs = duration,
                onScrub = { scrub = it },
                valueText = "${trackLength(position)} of ${trackLength(duration)}",
            )
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(trackLength(position), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.onSurfaceVariant)
                Text(trackLength(duration), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.onSurfaceVariant)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A connected group (M3E ButtonGroup feel): the pressed button widens and its
            // neighbours give way, and its corners tighten; everything springs back on release.
            val prevSource = remember { MutableInteractionSource() }
            val playSource = remember { MutableInteractionSource() }
            val nextSource = remember { MutableInteractionSource() }
            val prevDown by prevSource.collectIsPressedAsState()
            val playDown by playSource.collectIsPressedAsState()
            val nextDown by nextSource.collectIsPressedAsState()
            val prevWidth by animateDpAsState(76.dp + when { prevDown -> SQUISH; playDown -> -SQUISH / 2; else -> 0.dp }, Motion.component(), label = "prev-width")
            val nextWidth by animateDpAsState(76.dp + when { nextDown -> SQUISH; playDown -> -SQUISH / 2; else -> 0.dp }, Motion.component(), label = "next-width")
            SkipButton(AppIcons.SkipPreviousFilled, "Previous", previous.isEnabled, prevWidth, prevDown, prevSource) {
                haptics.lightTick(); swipe.announce(next = false); previous.onClick()
            }
            val playing = !playPause.showPlay
            val width by animateDpAsState(
                (if (playing) 128.dp else 112.dp) + when { playDown -> SQUISH; prevDown || nextDown -> -SQUISH; else -> 0.dp },
                Motion.component(), label = "play-width",
            )
            val radius by animateDpAsState(
                when { playDown -> 20.dp; playing -> 28.dp; else -> 44.dp }, Motion.component(), label = "play-radius",
            )
            Surface(
                onClick = { haptics.click(); playPause.onClick() },
                enabled = playPause.isEnabled,
                shape = RoundedCornerShape(radius),
                color = c.primary,
                contentColor = c.onPrimary,
                interactionSource = playSource,
                modifier = Modifier.size(width, 88.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    PlayPauseIcon(playing, Modifier.size(40.dp))
                }
            }
            SkipButton(AppIcons.SkipNextFilled, "Next", next.isEnabled, nextWidth, nextDown, nextSource) {
                haptics.lightTick(); swipe.announce(next = true); next.onClick()
            }
        }

        Box(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 20.dp), contentAlignment = Alignment.Center) {
            OutputChip()
        }
    }
    }
}

private val SQUISH = 12.dp

@Composable
private fun SkipButton(
    icon: Int,
    label: String,
    enabled: Boolean,
    width: Dp,
    pressed: Boolean,
    source: MutableInteractionSource,
    onClick: () -> Unit,
) {
    val corner by animateDpAsState(if (pressed) 16.dp else 26.dp, Motion.component(), label = "skip-corner")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        interactionSource = source,
        modifier = Modifier.size(width, 76.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(32.dp))
        }
    }
}
