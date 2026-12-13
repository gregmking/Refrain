@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.feature.player

import android.app.Activity
import android.content.ContentUris
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberCurrentMediaItemState
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberRepeatButtonState
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.AlbumTheme
import com.gregmking.refrain.core.design.ArtEdges
import com.gregmking.refrain.core.design.isDark
import com.gregmking.refrain.core.design.rememberArtEdges
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.trackLength
import com.gregmking.refrain.feature.actions.ActionTarget
import com.gregmking.refrain.feature.lyrics.LyricsRequest
import com.gregmking.refrain.feature.lyrics.LyricsView
import com.gregmking.refrain.feature.lyrics.LyricsViewModel
import com.gregmking.refrain.navigation.WIDE_WINDOW
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlaybackExtras

/**
 * Now Playing, edge to edge: the cover runs the full width from the top of the screen, never
 * cropped, and the page below starts at the cover's bottom-edge color and fades into the album
 * scheme, light or dark to match that edge (the rest of the app keeps the phone's setting).
 * Below: source label, title and artist, wavy seek bar, shuffle / previous / play-pause /
 * next / repeat, and the volume slider with the audio output chip.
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
    onPlaylist: (Long) -> Unit = {},
    /** A finger is on the seek bar: the page must not move until it lifts. */
    onScrubbing: (Boolean) -> Unit = {},
) {
    val item = rememberCurrentMediaItemState(player)
    val metadata = item.mediaMetadata
    val source = rememberPlaylistMetadata(player)
    val playPause = rememberPlayPauseButtonState(player)
    val previous = rememberPreviousButtonState(player)
    val next = rememberNextButtonState(player)
    val shuffle = rememberShuffleButtonState(player)
    // Off, then all, then one: the order the system media controls use too.
    val repeat = rememberRepeatButtonState(player, listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL, Player.REPEAT_MODE_ONE))
    val progress = rememberProgressStateWithTickInterval(player, tickIntervalMs = 100)
    val haptics = rememberHaptics()
    val artFile = metadata.artFile
    val edges by rememberArtEdges(artFile)
    val appDark = MaterialTheme.colorScheme.isDark
    // Covers with no usable seed (grey, black, white) still get a light or dark neutral scheme.
    val seed = metadata.albumId?.let(seeds::get) ?: edges?.bottom?.average?.toArgb()
    val pageDark = edges?.darkPage ?: appDark
    // The status bar sits on the cover's top-edge colors: dark icons over a light top.
    // Lyrics: looked up as soon as the song changes, so they're ready when the view opens.
    val lyricsVm: LyricsViewModel = hiltViewModel()
    val lyrics by lyricsVm.state.collectAsStateWithLifecycle()
    val songId = item.mediaItem?.mediaId
    LaunchedEffect(songId, metadata.title, metadata.artist) {
        val title = metadata.title?.toString()
        val artist = metadata.artist?.toString()
        if (songId != null && title != null && artist != null) {
            lyricsVm.show(
                LyricsRequest(
                    uri = songId.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) },
                    title = title,
                    artist = artist,
                    album = metadata.albumTitle?.toString(),
                    durationMs = metadata.durationMs ?: player.duration.coerceAtLeast(0),
                ),
            )
        }
    }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val lyricsShown by animateFloatAsState(
        if (showLyrics) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "lyrics",
    )

    // With lyrics showing, the whole page sits under the page-colored scrim, so the status bar
    // icons follow the page.
    val lightTop = if (showLyrics) !pageDark else edges?.top?.light ?: !pageDark

    // While the sheet covers the screen the status bar icons follow the cover's top edge and the
    // navigation bar's the page. Otherwise (and once the sheet is gone) they follow the app again.
    val view = LocalView.current
    DisposableEffect(view, coversSystemBars, lightTop, pageDark, appDark) {
        val controller = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        fun appBars() = controller?.run { isAppearanceLightStatusBars = !appDark; isAppearanceLightNavigationBars = !appDark }
        if (coversSystemBars) controller?.run { isAppearanceLightStatusBars = lightTop; isAppearanceLightNavigationBars = !pageDark }
        else appBars()
        onDispose { appBars() }
    }

    AlbumTheme(seed, dark = if (edges != null) pageDark else null) {
    val c = MaterialTheme.colorScheme
    if (showQueue) QueueSheet(player, onDismiss = { showQueue = false })
    // The cover's edges, left to right; animated with the scheme when the album changes.
    @Composable fun animated(color: Color?) = animateColorAsState(color ?: c.surface, Motion.color(), label = "edge").value
    val bottomStops = List(ArtEdges.STOPS) { animated(edges?.bottom?.stops?.getOrNull(it)) }
    val topStops = List(ArtEdges.STOPS) { animated(edges?.top?.stops?.getOrNull(it)) }
    val bottomAverage = animated(edges?.bottom?.average)
    // Protection for the status bar icons: a veil that lifts a light top or dims a dark one.
    val veil by animateColorAsState(if (lightTop) Color.White else Color.Black, Motion.color(), label = "veil")
    // The cover's bounds and the page's origin, both in root coordinates: the cover can reach
    // past its own slot (see below), so its parent's bounds don't tell where it is.
    var artInRoot by remember { mutableStateOf(Rect.Zero) }
    var pageInRoot by remember { mutableStateOf(Offset.Zero) }
    var belowTop by remember { mutableFloatStateOf(0f) }

    val sourceKind = source.extras?.getString(PlaybackExtras.CONTEXT_KIND)
    val sourceId = source.extras?.getLong(PlaybackExtras.CONTEXT_ID) ?: 0
    val openSource: (() -> Unit)? = when (PlayContext.of(sourceKind, sourceId)) {
        is PlayContext.Album -> { { onAlbum(sourceId) } }
        is PlayContext.Artist -> { { onArtist(sourceId) } }
        is PlayContext.Playlist -> { { onPlaylist(sourceId) } }
        else -> null
    }

    CompositionLocalProvider(LocalContentColor provides c.onSurface) {
    BoxWithConstraints(modifier.fillMaxSize()) {
    val wide = maxWidth > maxHeight && maxWidth >= WIDE_WINDOW
    // The cover with its buttons, and lyrics over it. [underText] is how far the cover reaches
    // under the text below it, which the lyrics keep clear of.
    val artPane: @Composable (side: Dp, shape: Shape, blend: Boolean, underText: Dp, boxModifier: Modifier) -> Unit = { side, shape, blend, underText, boxModifier ->
        Box(boxModifier.size(side).clip(shape)) {
            CoverArt(
                artFile,
                shape,
                side,
                if (lyricsShown > 0.01f) Modifier.blur(LYRICS_BLUR * lyricsShown) else Modifier,
            )
            // The cover's own edges ease into the colors above and below it: its last strip
            // takes on the sampled bottom colors, its first strip the top colors and the veil.
            // The rest of the cover is untouched.
            if (blend) Spacer(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawBehind {
                        val w = size.width
                        val h = size.height
                        val b = ART_BLEND_BOTTOM.toPx()
                        drawRect(edgeBrush(bottomStops, 0f, w), topLeft = Offset(0f, h - b), size = Size(w, b))
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.5f to Color.Black.copy(alpha = 0.3f),
                                1f to Color.Black.copy(alpha = 0.9f),
                                startY = h - b, endY = h,
                            ),
                            topLeft = Offset(0f, h - b), size = Size(w, b), blendMode = BlendMode.DstIn,
                        )
                        val t = ART_BLEND_TOP.toPx()
                        drawRect(edgeBrush(topStops, 0f, w), size = Size(w, t))
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.85f),
                                1f to Color.Transparent,
                                endY = t,
                            ),
                            size = Size(w, t), blendMode = BlendMode.DstIn,
                        )
                        drawRect(
                            Brush.verticalGradient(0f to veil.copy(alpha = VEIL_EDGE), 1f to veil.copy(alpha = 0f), endY = t),
                            size = Size(w, t),
                        )
                    },
            )
            if (lyricsShown > 0f) {
                Box(Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown }.background(c.surface.copy(alpha = LYRICS_SCRIM)))
                LyricsView(
                    state = lyrics,
                    positionMs = { progress.currentPositionMs },
                    onSeek = { player.seekTo(it) },
                    onRetry = lyricsVm::retry,
                    modifier = Modifier.matchParentSize().padding(bottom = underText).graphicsLayer { alpha = lyricsShown },
                )
            }
            FilledIconToggleButton(
                checked = showLyrics,
                onCheckedChange = { haptics.toggle(it); showLyrics = it },
                colors = IconButtonDefaults.filledIconToggleButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.32f),
                    contentColor = Color.White,
                    checkedContainerColor = c.primary,
                    checkedContentColor = c.onPrimary,
                ),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 68.dp, top = 12.dp),
            ) {
                Icon(painterResource(AppIcons.Lyrics), contentDescription = stringResource(R.string.lyrics))
            }
            FilledIconButton(
                onClick = { showQueue = true },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.32f),
                    contentColor = Color.White,
                ),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 124.dp, top = 12.dp),
            ) {
                Icon(painterResource(AppIcons.Queue), contentDescription = stringResource(R.string.queue))
            }
            NowPlayingMenu(
                song = remember(songId, metadata) {
                    songId?.toLongOrNull()?.let { id ->
                        ActionTarget.Song(
                            id, metadata.albumId ?: 0, metadata.artistId ?: 0,
                            metadata.title?.toString().orEmpty(), metadata.artist?.toString(), metadata.artFile,
                        )
                    }
                },
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.32f),
                    contentColor = Color.White,
                ),
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 12.dp),
            )
            FilledIconButton(
                onClick = onCollapse,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.32f),
                    contentColor = Color.White,
                ),
                modifier = Modifier.padding(start = 12.dp, top = 12.dp),
            ) {
                Icon(painterResource(AppIcons.KeyboardArrowDown), contentDescription = stringResource(R.string.collapse), modifier = Modifier.size(28.dp))
            }
        }
    }
    val controls: @Composable ColumnScope.() -> Unit = {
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
            LikeButton(songId?.toLongOrNull(), tint = c.onSurfaceVariant)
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
                onTouch = onScrubbing,
                valueText = stringResource(R.string.position_of_duration, trackLength(position), trackLength(duration)),
            )
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(trackLength(position), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.onSurfaceVariant)
                Text(trackLength(duration), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = c.onSurfaceVariant)
            }
        }

        // Shuffle and repeat flank the transport. On narrow screens (or with large display size)
        // the skip and play buttons narrow to fit; shuffle and repeat keep their touch size.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
        val fit = ((maxWidth - MODE_BUTTON * 2 - 16.dp) / TRANSPORT_WIDTH).coerceAtMost(1f)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val shuffleOn = shuffle.shuffleOn
            ModeButton(
                AppIcons.Shuffle,
                stringResource(if (shuffleOn) R.string.shuffle_on else R.string.shuffle_off),
                on = shuffleOn, enabled = shuffle.isEnabled,
            ) { haptics.toggle(!shuffleOn); shuffle.onClick() }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp * fit),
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
            val prevWidth by animateDpAsState(SKIP_WIDTH * fit + when { prevDown -> SQUISH; playDown -> -SQUISH / 2; else -> 0.dp }, Motion.component(), label = "prev-width")
            val nextWidth by animateDpAsState(SKIP_WIDTH * fit + when { nextDown -> SQUISH; playDown -> -SQUISH / 2; else -> 0.dp }, Motion.component(), label = "next-width")
            SkipButton(AppIcons.SkipPreviousFilled, stringResource(R.string.previous), previous.isEnabled, prevWidth, prevDown, prevSource) {
                haptics.press(); previous.onClick()
            }
            val playing = !playPause.showPlay
            val width by animateDpAsState(
                (if (playing) PLAY_WIDTH else PLAY_WIDTH_PAUSED) * fit + when { playDown -> SQUISH; prevDown || nextDown -> -SQUISH; else -> 0.dp },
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
            SkipButton(AppIcons.SkipNextFilled, stringResource(R.string.next), next.isEnabled, nextWidth, nextDown, nextSource) {
                haptics.press(); next.onClick()
            }
        }
            val mode = repeat.repeatModeState
            ModeButton(
                if (mode == Player.REPEAT_MODE_ONE) AppIcons.RepeatOne else AppIcons.Repeat,
                stringResource(
                    when (mode) {
                        Player.REPEAT_MODE_ALL -> R.string.repeat_all
                        Player.REPEAT_MODE_ONE -> R.string.repeat_one
                        else -> R.string.repeat_off
                    },
                ),
                on = mode != Player.REPEAT_MODE_OFF, enabled = repeat.isEnabled,
            ) { haptics.toggle(mode == Player.REPEAT_MODE_OFF); repeat.onClick() }
        }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        ) {
            VolumeSlider(Modifier.weight(1f))
            OutputChip()
        }
    }
    if (wide) {
        // Landscape on a wide window: the cover on the left, the controls beside it. The cover's
        // colors don't bleed into the page here; that's made for a cover across the full width.
        Row(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(c.surface)
                    if (lyricsShown > 0f) drawRect(c.surface.copy(alpha = LYRICS_SCRIM * lyricsShown))
                }
                .windowInsetsPadding(WindowInsets.safeDrawing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().padding(24.dp), contentAlignment = Alignment.Center) {
                artPane(minOf(maxWidth, maxHeight), RoundedCornerShape(28.dp), false, 0.dp, Modifier)
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Column(Modifier.verticalScroll(rememberScrollState())) { controls() }
            }
        }
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { pageInRoot = it.positionInRoot() }
                .drawBehind {
                    drawRect(c.surface)
                    val art = artInRoot.translate(-pageInRoot)
                    if (art.isEmpty) return@drawBehind
                    // Above the cover: its top edge carried up under the status bar, behind the veil.
                    if (art.top > 0f) {
                        val area = Size(size.width, art.top)
                        drawRect(edgeBrush(topStops, art.left, art.right), size = area)
                        drawRect(
                            Brush.verticalGradient(
                                0f to veil.copy(alpha = VEIL_TOP), 1f to veil.copy(alpha = VEIL_EDGE),
                                endY = art.top,
                            ),
                            size = area,
                        )
                    }
                    // Below the cover: its bottom edge carried straight down. The slices first settle
                    // into the edge's overall color, so no single detail streaks the page, then that
                    // fades into the page by the time it reaches the title.
                    val top = art.bottom
                    val bottom = maxOf(belowTop + EDGE_INTO_TEXT.toPx(), top + MIN_EDGE_FADE.toPx())
                    val area = Size(size.width, bottom - top)
                    val at = Offset(0f, top)
                    drawRect(edgeBrush(bottomStops, art.left, art.right), topLeft = at, size = area)
                    drawRect(
                        Brush.verticalGradient(
                            0f to bottomAverage.copy(alpha = 0f),
                            0.45f to bottomAverage.copy(alpha = 0.85f),
                            0.7f to bottomAverage,
                            startY = top, endY = bottom,
                        ),
                        topLeft = at, size = area,
                    )
                    drawRect(
                        Brush.verticalGradient(
                            0f to c.surface.copy(alpha = 0f),
                            0.25f to c.surface.copy(alpha = 0.08f),
                            0.55f to c.surface.copy(alpha = 0.45f),
                            0.8f to c.surface.copy(alpha = 0.85f),
                            1f to c.surface,
                            startY = top, endY = bottom,
                        ),
                        topLeft = at, size = area,
                    )
                    // Lyrics: everything behind the controls goes under one page-colored scrim.
                    if (lyricsShown > 0f) drawRect(c.surface.copy(alpha = LYRICS_SCRIM * lyricsShown))
                },
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // The cover starts below the status bar, full width and square, never cropped or altered.
            // When the controls need more room (a title on two lines), the cover keeps its size and
            // reaches up to ART_OVERLAP under the text, into its own faded bottom edge, rather than
            // shrinking and leaving bars at its sides. Only on a screen too short even for that does
            // it shrink to fit.
            Column(Modifier.weight(1f, fill = false).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                val side = minOf(maxWidth, maxHeight + ART_OVERLAP)
                val underText = (side - maxHeight).coerceAtLeast(0.dp)
                artPane(
                side, RectangleShape, true, underText,
                Modifier
                    .wrapContentHeight(Alignment.Top, unbounded = true)
                    .onGloballyPositioned { artInRoot = Rect(it.positionInRoot(), it.size.toSize()) },
            )
                }
            }

            Column(
                Modifier
                    .onGloballyPositioned { belowTop = it.positionInParent().y }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
            ) {
            controls()
            }
        }
    }
    }
    }
    }
}

/** How strongly the page color covers the art while lyrics show, and how much the art blurs. */
private const val LYRICS_SCRIM = 0.84f
private val LYRICS_BLUR = 40.dp

/** A horizontal gradient through an edge's colors, each at the middle of its slice. */
private fun edgeBrush(stops: List<Color>, startX: Float, endX: Float) = Brush.horizontalGradient(
    *stops.mapIndexed { i, color -> (i + 0.5f) / stops.size to color }.toTypedArray(),
    startX = startX, endX = endX,
)

/** How much of the cover's bottom eases into the colors below it. */
private val ART_BLEND_BOTTOM = 72.dp

/** How far the cover may reach under the title before it shrinks instead: more than one extra title line. */
private val ART_OVERLAP = 48.dp
/** How much of the cover's top eases into the status bar's colors. */
private val ART_BLEND_TOP = 32.dp
/** The status bar veil's strength at the screen's top edge and where it meets the cover. */
private const val VEIL_TOP = 0.5f
private const val VEIL_EDGE = 0.28f

/** The cover's edge colors reach the page color this far into the text below. */
private val EDGE_INTO_TEXT = 72.dp
/** The shortest fade from the cover's edge colors into the page. */
private val MIN_EDGE_FADE = 200.dp

private val SQUISH = 12.dp

/** The skip and play buttons' full widths; with the gaps between them, [TRANSPORT_WIDTH]. */
private val SKIP_WIDTH = 72.dp
private val PLAY_WIDTH = 120.dp
private val PLAY_WIDTH_PAUSED = 104.dp
private val TRANSPORT_WIDTH = SKIP_WIDTH * 2 + PLAY_WIDTH + 16.dp
private val MODE_BUTTON = 48.dp

/** Shuffle or repeat: a plain icon when off, a tonal rounded square when on. */
@Composable
private fun ModeButton(icon: Int, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (on) 16.dp else 24.dp, Motion.component(), label = "mode-corner")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = if (on) c.secondaryContainer else Color.Transparent,
        contentColor = if (on) c.onSecondaryContainer else c.onSurfaceVariant,
        modifier = Modifier.size(MODE_BUTTON),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label)
        }
    }
}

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
