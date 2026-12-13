package com.gregmking.tune.feature.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import com.gregmking.tune.core.design.rememberArtEdges
import com.gregmking.tune.core.design.isDark
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.animation.animateColorAsState
import android.app.Activity
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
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
 * Now Playing, edge to edge: the cover runs the full width from the top of the screen, never
 * cropped, and the page below starts at the cover's bottom-edge color and fades into the album
 * scheme, light or dark to match that edge (the rest of the app keeps the phone's setting).
 * Below: source label, title and artist with the shuffle toggle, wavy seek bar,
 * previous / play-pause / next, and the audio output chip.
 */
@Composable
fun NowPlayingScreen(
    player: Player,
    seeds: Map<Long, Int>,
    coversSystemBars: Boolean,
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
    val artFile = metadata.artFile
    val edges by rememberArtEdges(artFile)
    val appDark = MaterialTheme.colorScheme.isDark
    // Covers with no usable seed (grey, black, white) still get a light or dark neutral scheme.
    val seed = metadata.albumId?.let(seeds::get) ?: edges?.bottom?.toArgb()
    val pageDark = edges?.darkPage ?: appDark

    // While the sheet covers the screen the status bar sits on the cover, behind a light scrim, so
    // its icons are always light; the navigation bar follows the page. Otherwise (and once the
    // sheet is gone) both follow the app's theme again.
    val view = LocalView.current
    DisposableEffect(view, coversSystemBars, pageDark, appDark) {
        val controller = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        fun appBars() = controller?.run { isAppearanceLightStatusBars = !appDark; isAppearanceLightNavigationBars = !appDark }
        if (coversSystemBars) controller?.run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = !pageDark }
        else appBars()
        onDispose { appBars() }
    }

    AlbumTheme(seed, dark = if (edges != null) pageDark else null) {
    val c = MaterialTheme.colorScheme
    val edge by animateColorAsState(edges?.bottom ?: c.secondaryContainer, Motion.color(), label = "art-edge")
    var artBottom by remember { mutableFloatStateOf(0f) }
    val fade = with(LocalDensity.current) { EDGE_FADE.toPx() }

    val sourceKind = source.extras?.getString(PlaybackExtras.CONTEXT_KIND)
    val sourceId = source.extras?.getLong(PlaybackExtras.CONTEXT_ID) ?: 0
    val openSource: (() -> Unit)? = when (PlayContext.of(sourceKind, sourceId)) {
        is PlayContext.Album -> { { onAlbum(sourceId) } }
        is PlayContext.Artist -> { { onArtist(sourceId) } }
        else -> null
    }

    CompositionLocalProvider(LocalContentColor provides c.onSurface) {
    Column(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(c.surface)
                drawRect(
                    Brush.verticalGradient(listOf(edge, c.surface), startY = artBottom, endY = artBottom + fade),
                    topLeft = Offset(0f, artBottom),
                )
            },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Full width and square from the very top, under the status bar. On a screen too short for
        // that plus the controls, the square shrinks to fit rather than cropping the cover.
        BoxWithConstraints(
            Modifier
                .weight(1f, fill = false)
                .align(Alignment.CenterHorizontally)
                .aspectRatio(1f)
                .onSizeChanged { artBottom = it.height.toFloat() },
        ) {
            CoverArt(artFile, RectangleShape, maxWidth)
            // Protection for the status bar: any cover, light or busy, keeps light icons readable.
            val protection = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() * 2
            Box(
                Modifier.fillMaxWidth().height(protection)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent))),
            )
            FilledIconButton(
                onClick = onCollapse,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.32f),
                    contentColor = Color.White,
                ),
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(start = 12.dp, top = 8.dp),
            ) {
                Icon(painterResource(AppIcons.KeyboardArrowDown), contentDescription = "Collapse", modifier = Modifier.size(28.dp))
            }
        }

        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
        val label = listOfNotNull(
            source.subtitle?.toString()?.takeIf { it.isNotBlank() },
            source.title?.toString()?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (label.isNotEmpty()) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                color = c.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp)
                    .then(if (openSource != null) Modifier.clickable(role = Role.Button, onClick = openSource) else Modifier),
            )
        }

        Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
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
                color = if (on) c.secondaryContainer else Color.Transparent,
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
                haptics.press(); previous.onClick()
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
                onClick = { haptics.press(); playPause.onClick() },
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
                haptics.press(); next.onClick()
            }
        }

        Box(Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 20.dp), contentAlignment = Alignment.Center) {
            OutputChip()
        }
        }
    }
    }
    }
}

/** How far below the cover its bottom-edge color takes to become the page color. */
private val EDGE_FADE = 160.dp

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
