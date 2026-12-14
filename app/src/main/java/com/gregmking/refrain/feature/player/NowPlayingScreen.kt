@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.feature.player

import android.app.Activity
import android.content.ContentUris
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.rememberCurrentMediaItemState
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberRepeatButtonState
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.AlbumTheme
import com.gregmking.refrain.core.design.ArtEdges
import com.gregmking.refrain.core.design.isDark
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
import kotlin.math.roundToInt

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
    onGenre: (Long) -> Unit = {},
    onFolder: (String) -> Unit = {},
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
    // The cover and everything taken from it (edges, seed, light or dark) as one loaded look: the
    // page keeps the previous one until the new one is ready, then crossfades the cover while the
    // colors blend over the same spec, so a change of album is one movement rather than several.
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val artSize = with(density) { minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp.roundToPx() }.coerceAtLeast(1)
    val look by rememberArtLook(artFile, metadata.albumId, artSize)
    val albumSpec = Motion.albumChange<Float>()
    val fade = rememberArtFade(look, albumSpec)
    val songId = item.mediaItem?.mediaId
    // The songs either side of this one, loaded ahead so skipping to them swaps in at once.
    val context = LocalContext.current
    LaunchedEffect(songId, artSize) {
        for (index in listOf(player.nextMediaItemIndex, player.previousMediaItemIndex)) {
            if (index == C.INDEX_UNSET) continue
            player.getMediaItemAt(index).mediaMetadata.artFile?.let { ArtLooks.prefetch(context, it, artSize) }
        }
    }
    val edges = look?.edges
    val appDark = MaterialTheme.colorScheme.isDark
    // Covers with no usable seed (grey, black, white) still get a light or dark neutral scheme.
    val seed = look?.albumId?.let(seeds::get) ?: edges?.bottom?.average?.toArgb()
    val pageDark = edges?.darkPage ?: appDark
    // The system bar icons can only switch, not blend: they follow whichever cover shows more,
    // so they flip halfway through a change rather than at its start.
    val barEdges by remember { derivedStateOf { fade.dominant?.edges } }
    val barsDark = barEdges?.darkPage ?: appDark
    // The status bar sits on the cover's top-edge colors: dark icons over a light top.
    // Lyrics: looked up only while the lyrics view is open, so nothing about what's playing
    // leaves the phone unless the user asks to see them.
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    val lyricsVm: LyricsViewModel = hiltViewModel()
    val lyrics by lyricsVm.state.collectAsStateWithLifecycle()
    LaunchedEffect(showLyrics, songId, metadata.title, metadata.artist) {
        val title = metadata.title?.toString()
        val artist = metadata.artist?.toString()
        if (!showLyrics) {
            lyricsVm.hide()
        } else if (songId != null && title != null && artist != null) {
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
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val lyricsShown by animateFloatAsState(
        if (showLyrics) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "lyrics",
    )

    // With lyrics showing, the whole page sits under the page-colored scrim, so the status bar
    // icons follow the page.
    val lightTop = if (showLyrics) !pageDark else edges?.top?.light ?: !pageDark
    val barsLightTop = if (showLyrics) !barsDark else barEdges?.top?.light ?: !barsDark

    // While the sheet covers the screen the status bar icons follow the cover's top edge and the
    // navigation bar's the page. Otherwise (and once the sheet is gone) they follow the app again.
    val view = LocalView.current
    DisposableEffect(view, coversSystemBars, barsLightTop, barsDark, appDark) {
        val controller = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        fun appBars() = controller?.run { isAppearanceLightStatusBars = !appDark; isAppearanceLightNavigationBars = !appDark }
        if (coversSystemBars) controller?.run { isAppearanceLightStatusBars = barsLightTop; isAppearanceLightNavigationBars = !barsDark }
        else appBars()
        onDispose { appBars() }
    }

    AlbumTheme(seed, dark = if (edges != null) pageDark else null, spec = albumSpec) {
    val c = MaterialTheme.colorScheme
    if (showQueue) QueueSheet(player, onDismiss = { showQueue = false })
    // The cover's edges, left to right; animated with the scheme when the album changes.
    val colorSpec = Motion.albumChange<Color>()
    @Composable fun animated(color: Color?) = animateColorAsState(color ?: c.surface, colorSpec, label = "edge").value
    val bottomStops = List(ArtEdges.STOPS) { animated(edges?.bottom?.stops?.getOrNull(it)) }
    val topStops = List(ArtEdges.STOPS) { animated(edges?.top?.stops?.getOrNull(it)) }
    val bottomAverage = animated(edges?.bottom?.average)
    // Protection for the status bar icons: a veil that lifts a light top or dims a dark one.
    val veil by animateColorAsState(if (lightTop) Color.White else Color.Black, colorSpec, label = "veil")
    // The cover's bounds and the page's origin, both in root coordinates: the cover can reach
    // past its own slot (see below), so its parent's bounds don't tell where it is.
    // The cover's bounds in the page's own coordinates. Measured locally rather than through
    // screen positions, which shrink when predictive back scales the page down and would leave
    // the bands short of the cover.
    val coords = remember { PageCoords() }
    var artInPage by remember { mutableStateOf(Rect.Zero) }
    val updateArt = { coords.bounds()?.let { artInPage = it } }
    var belowTop by remember { mutableFloatStateOf(0f) }

    val sourceKind = source.extras?.getString(PlaybackExtras.CONTEXT_KIND)
    val sourceId = source.extras?.getLong(PlaybackExtras.CONTEXT_ID) ?: 0
    val openSource: (() -> Unit)? = when (PlayContext.of(sourceKind, sourceId)) {
        is PlayContext.Album -> { { onAlbum(sourceId) } }
        is PlayContext.Artist -> { { onArtist(sourceId) } }
        is PlayContext.Playlist -> { { onPlaylist(sourceId) } }
        is PlayContext.Genre -> { { onGenre(sourceId) } }
        is PlayContext.Folder -> source.extras?.getString(PlaybackExtras.CONTEXT_PATH)?.let { path -> { onFolder(path) } }
        else -> null
    }

    CompositionLocalProvider(LocalContentColor provides c.onSurface) {
    BoxWithConstraints(modifier.fillMaxSize()) {
    val wide = maxWidth > maxHeight && maxWidth >= WIDE_WINDOW
    // The cover with its buttons, and lyrics over it. [underText] is how far the cover reaches
    // under the text below it, which the lyrics keep clear of.
    val artPane: @Composable (side: Dp, shape: Shape, blend: Boolean, underText: Dp, boxModifier: Modifier) -> Unit = { side, shape, blend, underText, boxModifier ->
        Box(boxModifier.size(side).clip(shape)) {
            val lyricsBlur = if (lyricsShown > 0.01f) Modifier.blur(LYRICS_BLUR * lyricsShown) else Modifier
            fade.Layers { shown, alpha ->
                Box(Modifier.matchParentSize().graphicsLayer { this.alpha = alpha() }) {
                    val image = shown.image
                    if (image != null) {
                        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().then(lyricsBlur))
                    } else if (shown.file == null) {
                        CoverArt(null, shape, side, lyricsBlur)
                    }
                    // The cover's own edges soften into the blurred reflections above and below it (see
                    // CoverReflection): only its last strips, so the rest of the cover is untouched.
                    if (blend && image != null) SoftEdges(image)
                }
            }
            if (blend) Spacer(
                Modifier.matchParentSize().drawBehind {
                    val t = ART_BLEND_TOP.toPx()
                    drawRect(
                        Brush.verticalGradient(0f to veil.copy(alpha = VEIL_EDGE), 1f to veil.copy(alpha = 0f), endY = t),
                        size = Size(size.width, t),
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
                    clearTop = BUTTONS_BOTTOM,
                )
            }
            FilledIconToggleButton(
                checked = showLyrics,
                onCheckedChange = { haptics.toggle(it); showLyrics = it },
                enabled = songId?.toLongOrNull() != null, // no lyrics lookup for a file from another app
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
            // A file opened from another app isn't in the library: nothing to like.
            if (songId?.toLongOrNull() != null) LikeButton(songId.toLongOrNull(), tint = c.onSurfaceVariant)
        }

        // The timeline and the playback buttons stay left to right in every language: they follow
        // the direction of playback, not of reading (Material's bidirectionality guidance).
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            SeekSection(player, progress, metadata.durationMs, playing = !playPause.showPlay, onScrubbing, c.onSurfaceVariant)
        }

        // Shuffle and repeat flank the transport. On narrow screens (or with large display size)
        // the skip and play buttons narrow to fit; shuffle and repeat keep their touch size.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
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
        Box(Modifier.fillMaxSize().onGloballyPositioned { coords.page = it; updateArt() }) {
        val art = artInPage
        // Where the band below the cover ends: faded into the page a little into the text.
        val belowEnd = with(LocalDensity.current) {
            maxOf(belowTop + EDGE_INTO_TEXT.toPx(), art.bottom + MIN_EDGE_FADE.toPx())
        }
        // Underneath: the cover's sampled edge colors carried up and down, which is all that shows
        // until the cover itself has loaded.
        Spacer(
            Modifier.matchParentSize().drawBehind {
                drawRect(c.surface)
                if (art.isEmpty) return@drawBehind
                val tuck = BAND_TUCK.toPx()
                if (art.top > 0f) drawRect(edgeBrush(topStops, art.left, art.right), size = Size(size.width, art.top + tuck))
                val area = Size(size.width, belowEnd - art.bottom + tuck)
                val at = Offset(0f, art.bottom - tuck)
                drawRect(edgeBrush(bottomStops, art.left, art.right), topLeft = at, size = area)
                drawRect(
                    Brush.verticalGradient(
                        0f to bottomAverage.copy(alpha = 0f),
                        0.45f to bottomAverage.copy(alpha = 0.85f),
                        0.7f to bottomAverage,
                        startY = art.bottom, endY = belowEnd,
                    ),
                    topLeft = at, size = area,
                )
            },
        )
        // Over them: the cover itself, mirrored out from its edges and blurred more the further it goes.
        if (!art.isEmpty) {
            // Each band runs a little under the cover, which is drawn over it, so no sliver of the
            // layer beneath shows where the cover's edge falls between pixels (as it does while
            // predictive back scales the page).
            val tuck = with(LocalDensity.current) { BAND_TUCK.toPx() }
            fade.Layers { shown, alpha ->
                val image = shown.image
                if (image != null) {
                    if (art.top > 0f) CoverReflection(image, art.width, above = true, Rect(art.left, 0f, art.right, art.top + tuck), alpha)
                    CoverReflection(image, art.width, above = false, Rect(art.left, art.bottom - tuck, art.right, belowEnd), alpha)
                }
            }
        }
        // On top: the status bar veil, the fade into the page under the text, and the lyrics scrim.
        Spacer(
            Modifier.matchParentSize().drawBehind {
                if (!art.isEmpty) {
                    if (art.top > 0f) drawRect(
                        Brush.verticalGradient(0f to veil.copy(alpha = VEIL_TOP), 1f to veil.copy(alpha = VEIL_EDGE), endY = art.top),
                        size = Size(size.width, art.top + BAND_TUCK.toPx()),
                    )
                    // The reflection settles into the cover's overall bottom color before the text,
                    // so the title reads on an even tone whatever detail the cover has there.
                    drawRect(
                        Brush.verticalGradient(
                            0f to bottomAverage.copy(alpha = 0f),
                            0.15f to bottomAverage.copy(alpha = 0.35f),
                            0.4f to bottomAverage.copy(alpha = 0.85f),
                            0.6f to bottomAverage,
                            startY = art.bottom, endY = belowEnd,
                        ),
                        topLeft = Offset(0f, art.bottom), size = Size(size.width, belowEnd - art.bottom),
                    )
                    drawRect(
                        Brush.verticalGradient(
                            0f to c.surface.copy(alpha = 0f),
                            0.25f to c.surface.copy(alpha = 0.08f),
                            0.55f to c.surface.copy(alpha = 0.45f),
                            0.8f to c.surface.copy(alpha = 0.85f),
                            1f to c.surface,
                            startY = art.bottom, endY = belowEnd,
                        ),
                        topLeft = Offset(0f, art.bottom), size = Size(size.width, belowEnd - art.bottom),
                    )
                    drawRect(c.surface, topLeft = Offset(0f, belowEnd), size = Size(size.width, size.height - belowEnd))
                }
                if (lyricsShown > 0f) drawRect(c.surface.copy(alpha = LYRICS_SCRIM * lyricsShown))
            },
        )
        Column(
            Modifier.fillMaxSize(),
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
                    .onGloballyPositioned { coords.art = it; updateArt() },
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
}

/** How strongly the page color covers the art while lyrics show, and how much the art blurs. */
private const val LYRICS_SCRIM = 0.84f
private val LYRICS_BLUR = 40.dp
/** Where the buttons over the cover end (12 dp in, 48 dp tall): lyrics stay clear of them. */
private val BUTTONS_BOTTOM = 60.dp

/** A horizontal gradient through an edge's colors, each at the middle of its slice. */
private fun edgeBrush(stops: List<Color>, startX: Float, endX: Float) = Brush.horizontalGradient(
    *stops.mapIndexed { i, color -> (i + 0.5f) / stops.size to color }.toTypedArray(),
    startX = startX, endX = endX,
)

/** How much of the cover's bottom softens into the reflection below it. */
private val ART_BLEND_BOTTOM = 40.dp

/** How far the cover may reach under the title before it shrinks instead: more than one extra title line. */
private val ART_OVERLAP = 48.dp
/** How much of the cover's top softens into the reflection above it. */
private val ART_BLEND_TOP = 24.dp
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

/** The page's and the cover's layout coordinates, for the cover's bounds within the page. */
private class PageCoords {
    var page: LayoutCoordinates? = null
    var art: LayoutCoordinates? = null

    fun bounds(): Rect? {
        val page = page?.takeIf { it.isAttached } ?: return null
        val art = art?.takeIf { it.isAttached } ?: return null
        return page.localBoundingBoxOf(art, clipBounds = false)
    }
}

/** How far the bands above and below the cover run underneath it. */
private val BAND_TUCK = 2.dp

/** The blur at the cover's own edge, where its soft strip meets the reflection. */
private val EDGE_BLUR = 4.dp

/** One step of a reflection's blur: its radius, and where across the band it fades in (0 is the cover's edge). */
private class BlurStep(val radius: Dp, val from: Float, val to: Float)

/** Lightly blurred at the cover's edge, heavily by the far end: each step fades in over the one before. */
private val REFLECTION_STEPS = listOf(
    BlurStep(EDGE_BLUR, 0f, 0f),
    BlurStep(12.dp, 0f, 0.1f),
    BlurStep(32.dp, 0.06f, 0.25f),
    BlurStep(64.dp, 0.2f, 0.45f),
)

/**
 * The cover mirrored out from its top edge ([above]) or bottom edge into [band], in the page's
 * pixels: the band's row next to the cover is the cover's own edge row, so the two meet without
 * a seam, and the blur grows with distance from the cover so detail dissolves into color.
 */
@Composable
private fun CoverReflection(image: ImageBitmap, side: Float, above: Boolean, band: Rect, alpha: () -> Float) {
    val density = LocalDensity.current
    val sidePx = side.roundToInt()
    Box(
        Modifier
            .offset { IntOffset(band.left.roundToInt(), band.top.roundToInt()) }
            .size(with(density) { band.width.toDp() }, with(density) { band.height.toDp() })
            .graphicsLayer { this.alpha = alpha() }
            .clipToBounds(),
    ) {
        for (step in REFLECTION_STEPS) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (step.to > 0f) {
                            val mask = if (above) {
                                Brush.verticalGradient(0f to Color.Black, 1f - step.to to Color.Black, 1f - step.from to Color.Transparent, 1f to Color.Transparent)
                            } else {
                                Brush.verticalGradient(0f to Color.Transparent, step.from to Color.Transparent, step.to to Color.Black, 1f to Color.Black)
                            }
                            drawRect(mask, blendMode = BlendMode.DstIn)
                        }
                    },
            ) {
                Image(
                    image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(Constraints.fixed(sidePx, sidePx))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                placeable.place(0, if (above) constraints.maxHeight - sidePx else 0)
                            }
                        }
                        .graphicsLayer {
                            scaleY = -1f
                            val r = step.radius.toPx()
                            renderEffect = BlurEffect(r, r, TileMode.Clamp)
                        },
                )
            }
        }
    }
}

/**
 * The cover's top and bottom strips, softened by a lightly blurred copy of the cover that fades
 * in toward each edge, so the sharp cover runs into the blurred reflection without a step.
 */
@Composable
private fun SoftEdges(image: ImageBitmap) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val h = size.height
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black,
                        ART_BLEND_TOP.toPx() / h to Color.Transparent,
                        1f - ART_BLEND_BOTTOM.toPx() / h to Color.Transparent,
                        1f to Color.Black,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        Image(
            image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                val r = EDGE_BLUR.toPx()
                renderEffect = BlurEffect(r, r, TileMode.Clamp)
            },
        )
    }
}

/**
 * The seek bar and its times. Its own composable, so the position, which changes ten times a
 * second, recomposes only this and not the whole set of controls.
 */
@Composable
private fun SeekSection(
    player: Player,
    progress: ProgressStateWithTickInterval,
    metadataDurationMs: Long?,
    playing: Boolean,
    onScrubbing: (Boolean) -> Unit,
    timeColor: Color,
) {
    val duration = progress.durationMs.takeIf { it > 0 } ?: metadataDurationMs ?: 0L
    var scrub by remember { mutableStateOf<Float?>(null) }
    val position = scrub?.let { (it * duration).toLong() } ?: progress.currentPositionMs
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
        WavySeekBar(
            progress = if (duration > 0) progress.currentPositionMs.toFloat() / duration else 0f,
            playing = playing,
            onSeek = { player.seekTo((it * duration).toLong()) },
            onScrub = { scrub = it },
            onTouch = onScrubbing,
            valueText = stringResource(R.string.position_of_duration, trackLength(position), trackLength(duration)),
        )
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(trackLength(position), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = timeColor)
            Text(trackLength(duration), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = timeColor)
        }
    }
}
