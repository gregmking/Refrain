@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.feature.player

import android.app.Activity
import android.content.ContentUris
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.gregmking.refrain.core.design.ArtColor
import com.gregmking.refrain.core.design.ArtEdges
import com.gregmking.refrain.core.design.ArtStyle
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
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Now Playing: the cover, never cropped, on a page made from it in one of three styles chosen by
 * what lies along its bottom edge (see [ArtStyle]): full width with its edge colors carried on
 * below, full width dissolving into a blur of itself, or a card over a drifting blur. The page is
 * light or dark to match (the rest of the app keeps the phone's setting). Below: source label,
 * title and artist, wavy seek bar, shuffle / previous / play-pause / next / repeat, and the volume
 * slider with the audio output chip.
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
    val artSize = rememberArtSize()
    val look by rememberArtLook(artFile, metadata.albumId, artSize)
    val albumSpec = Motion.albumChange<Float>()
    val fade = rememberArtFade(look, albumSpec)
    val songId = item.mediaItem?.mediaId
    PrefetchNeighbours(player, artSize)
    val edges = look?.edges
    val appDark = MaterialTheme.colorScheme.isDark
    // Covers with no usable seed (grey, black, white) still get a light or dark neutral scheme.
    // A card's page is a blur of the whole cover, so it's seeded from the whole cover.
    val seed = look?.albumId?.let(seeds::get)
        ?: edges?.let { if (it.style == ArtStyle.Card) it.average else it.bottom.average }?.toArgb()
    val pageDark = edges?.darkPage ?: appDark
    // The system bar icons can only switch, not blend: they follow whichever cover shows more,
    // so they flip halfway through a change rather than at its start.
    val barEdges by remember { derivedStateOf { fade.dominant?.edges } }
    val barsDark = barEdges?.darkPage ?: appDark
    // The status bar sits on the cover's top-edge colors: dark icons over a light top.
    // Lyrics: looked up only while the lyrics view is open, so nothing about what's playing
    // leaves the phone unless the user asks to see them.
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    // Back leaves the lyrics for the cover first, rather than closing Now Playing.
    BackHandler(enabled = showLyrics) { showLyrics = false }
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
    val lightTop = if (showLyrics) !pageDark else edges?.lightTop ?: !pageDark
    val barsLightTop = if (showLyrics) !barsDark else barEdges?.lightTop ?: !barsDark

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
    // Protection for the status bar icons: a veil tinted toward the cover's top color so mid-tones
    // stay clean while lifting a light top or dimming a dark one.
    val veilTarget = run {
        val base = if (lightTop) Color.White else Color.Black
        val topColor = edges?.let { if (it.style == ArtStyle.Card) it.cardTop else it.top.average }
        if (topColor != null) ArtColor.mix(base, topColor, VEIL_TINT) else base
    }
    val veil by animateColorAsState(veilTarget, Motion.albumChange(), label = "veil")
    // A card's shadow in its own darkened color: grey looks dirty on a colored page.
    val shadowTint by animateColorAsState(
        edges?.let { ArtColor.mix(it.average, Color.Black, SHADOW_DARKEN) } ?: Color.Black, Motion.albumChange(), label = "shadow",
    )
    // How far the page has gone from a full-width cover to a card (see ArtStyle), in step with the
    // crossfade, so the cover reshapes as one album gives way to the next.
    val cardness by remember { derivedStateOf { fade.cardness() } }
    // The cover's bounds and the page's origin, both in root coordinates: the cover can reach
    // past its own slot (see below), so its parent's bounds don't tell where it is.
    // The cover's bounds in the page's own coordinates. Measured locally rather than through
    // screen positions, which shrink when predictive back scales the page down and would leave
    // the bands short of the cover.
    val coords = remember { PageCoords() }
    var artInPage by remember { mutableStateOf(Rect.Zero) }
    // Where the cover would be at full width: the page a full-width style makes is laid out
    // around that, also while the cover is shrinking to a card or growing from one.
    var fullArtInPage by remember { mutableStateOf(Rect.Zero) }
    val updateArt = { coords.bounds()?.let { artInPage = it; fullArtInPage = coords.fullWidth(it) } }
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
    // The collapse, queue, lyrics and menu buttons: on dark pills over the cover ([pill] 1), or
    // plain on the page above a card ([pill] 0), dark or light as what's under them is, like the
    // status bar icons: a card's page can be lighter or darker at its top than overall.
    val plainButtonsTarget = when {
        lightTop == !pageDark -> c.onSurface
        lightTop -> Color.Black.copy(alpha = 0.87f)
        else -> Color.White
    }
    val plainButtons by animateColorAsState(plainButtonsTarget, Motion.albumChange(), label = "plain-buttons")
    val topButtons: @Composable BoxScope.(pill: Float) -> Unit = { pill ->
        val container = Color.Black.copy(alpha = 0.32f * pill)
        val content = lerp(plainButtons, Color.White, pill)
        FilledIconToggleButton(
            checked = showLyrics,
            onCheckedChange = { haptics.toggle(it); showLyrics = it },
            enabled = songId?.toLongOrNull() != null, // no lyrics lookup for a file from another app
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = container,
                contentColor = content,
                checkedContainerColor = c.primary,
                checkedContentColor = c.onPrimary,
            ),
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 68.dp, top = 12.dp),
        ) {
            Icon(painterResource(AppIcons.Lyrics), contentDescription = stringResource(R.string.lyrics))
        }
        FilledIconButton(
            onClick = { showQueue = true },
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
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
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 12.dp),
        )
        FilledIconButton(
            onClick = onCollapse,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
            modifier = Modifier.padding(start = 12.dp, top = 12.dp),
        ) {
            Icon(painterResource(AppIcons.KeyboardArrowDown), contentDescription = stringResource(R.string.collapse), modifier = Modifier.size(28.dp))
        }
    }
    // The cover, and in wide mode its buttons and lyrics. [blend]: the portrait layout, where the
    // cover eases into the page its style makes (see Backdrop) while buttons and full-width lyrics
    // sit over the page rather than clipped inside the cover.
    val artPane: @Composable (side: Dp, shape: Shape, elevation: Dp, blend: Boolean, boxModifier: Modifier) -> Unit = { side, shape, elevation, blend, boxModifier ->
        Box(boxModifier.size(side).shadow(elevation, shape, clip = false, ambientColor = shadowTint, spotColor = shadowTint).clip(shape)) {
            val lyricsBlur = if (lyricsShown > 0.01f) Modifier.blur(LYRICS_BLUR * lyricsShown) else Modifier
            fade.Layers { shown, alpha ->
                Box(Modifier.matchParentSize().graphicsLayer { this.alpha = alpha() }.then(lyricsBlur)) {
                    val image = shown.image
                    if (image != null) {
                        val style = if (blend) shown.edges?.style ?: ArtStyle.Matched else ArtStyle.Card
                        // Dissolve: a softened copy under the cover, so its last stretch melts
                        // into the field rather than only turning transparent.
                        if (style == ArtStyle.Dissolve && lyricsShown < 0.99f) Image(
                            image, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().softBand().graphicsLayer { blurBy(DISSOLVE_SOFT_BLUR) },
                        )
                        Image(
                            image, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().coverFade(style),
                        )
                    } else if (shown.file == null) {
                        CoverArt(null, shape, side)
                    }
                }
            }
            if (blend && cardness < 1f) Spacer(
                Modifier.matchParentSize().drawBehind {
                    val t = ART_BLEND_TOP.toPx()
                    val full = 1f - cardness
                    drawRect(
                        Brush.verticalGradient(0f to veil.copy(alpha = VEIL_EDGE * full), 1f to veil.copy(alpha = 0f), endY = t),
                        size = Size(size.width, t),
                    )
                },
            )
            if (!blend && lyricsShown > 0f) {
                Box(Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown }.background(c.surface.copy(alpha = LYRICS_SCRIM)))
                LyricsView(
                    state = lyrics,
                    positionMs = { progress.currentPositionMs },
                    onSeek = { player.seekTo(it) },
                    onRetry = lyricsVm::retry,
                    modifier = Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown },
                    clearTop = BUTTONS_BOTTOM,
                )
            }
            // A card's outline: a white-bordered cover on a light page still has an edge.
            if (blend && cardness > 0f && lyricsShown < 1f) Spacer(
                Modifier.matchParentSize().border(Dp.Hairline, c.onSurface.copy(alpha = CARD_OUTLINE * cardness * (1f - lyricsShown)), shape),
            )
            if (!blend) topButtons(1f)
        }
    }
    val sourceLabel = listOfNotNull(
        source.subtitle?.toString()?.takeIf { it.isNotBlank() },
        source.title?.toString()?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    val controls: @Composable ColumnScope.() -> Unit = {
        if (sourceLabel.isNotEmpty()) {
            Text(
                sourceLabel,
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
                artPane(minOf(maxWidth, maxHeight), RoundedCornerShape(28.dp), 0.dp, false, Modifier)
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Column(Modifier.verticalScroll(rememberScrollState())) { controls() }
            }
        }
    } else {
        Box(Modifier.fillMaxSize().onGloballyPositioned { coords.page = it; updateArt() }) {
        val art = artInPage
        val fullArt = fullArtInPage
        // Where the page has settled into its own color below the cover: a little into the text.
        val belowEnd = with(LocalDensity.current) {
            maxOf(belowTop + EDGE_INTO_TEXT.toPx(), fullArt.bottom + MIN_EDGE_FADE.toPx())
        }
        val drift = !playPause.showPlay && !showLyrics && !showQueue && coversSystemBars
        // Underneath: the page each cover makes in its style (see Backdrop), crossfaded with the
        // cover itself, so a change of album changes both in one movement.
        Spacer(Modifier.matchParentSize().drawBehind { drawRect(c.surface) })
        if (!art.isEmpty) fade.Layers { shown, alpha -> Backdrop(shown, fullArt, belowEnd, { c.surface }, { cardness }, drift, alpha) }
        // Over it: the status bar veil, which over a card fades out by the card's top.
        Spacer(
            Modifier.matchParentSize().drawBehind {
                val full = 1f - cardness
                if (!art.isEmpty && art.top > 0f && lyricsShown < 1f) drawRect(
                    Brush.verticalGradient(
                        0f to veil.copy(alpha = lerp(VEIL_TOP, CARD_VEIL_TOP, cardness) * (1f - lyricsShown)),
                        1f to veil.copy(alpha = VEIL_EDGE * full * (1f - lyricsShown)),
                        endY = art.top,
                    ),
                    size = Size(size.width, art.top),
                )
            },
        )
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Full width, the cover starts below the status bar, square and never cropped. When the
            // controls need more room (a title on two lines), it keeps its size and reaches up to
            // ART_OVERLAP under the text, into its own faded bottom edge, rather than shrinking and
            // leaving bars at its sides; only on a screen too short even for that does it shrink.
            // As a card it sits inset, as large as fits, centered between the buttons and the text.
            // Full-width lyrics sit over this entire top region (never clipped inside a Card).
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val full = minOf(maxWidth, maxHeight + ART_OVERLAP)
                        val card = minOf(maxWidth - CARD_INSET * 2, maxHeight - CARD_MIN_TOP - CARD_GAP).coerceAtLeast(0.dp)
                        // The text's first line sits CONTROLS_TOP (or 8 dp without source label) into controls.
                        val controlsTop = if (sourceLabel.isNotEmpty()) CONTROLS_TOP else CONTROLS_TOP_NO_LABEL
                        val cardTop = ((maxHeight - card + BUTTONS_BOTTOM + controlsTop) / 2)
                            .coerceIn(CARD_MIN_TOP, (maxHeight - card).coerceAtLeast(CARD_MIN_TOP))
                        val side = lerp(full, card, cardness)
                        val top = cardTop * cardness
                        val density = LocalDensity.current
                        val fullPx = with(density) { full.toPx() }
                        val topPx = with(density) { top.toPx() }
                        artPane(
                            side, RoundedCornerShape(CARD_CORNER * cardness), CARD_ELEVATION * cardness * (1f - lyricsShown), true,
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = top)
                                .wrapContentHeight(Alignment.Top, unbounded = true)
                                .graphicsLayer { alpha = 1f - lyricsShown * cardness }
                                .onGloballyPositioned { coords.art = it; coords.fullSide = fullPx; coords.offset = topPx; updateArt() },
                        )
                    }
                }
                if (lyricsShown > 0f) {
                    Box(Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown }.background(c.surface.copy(alpha = LYRICS_SCRIM)))
                    LyricsView(
                        state = lyrics,
                        positionMs = { progress.currentPositionMs },
                        onSeek = { player.seekTo(it) },
                        onRetry = lyricsVm::retry,
                        modifier = Modifier
                            .matchParentSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .graphicsLayer { alpha = lyricsShown },
                        clearTop = BUTTONS_BOTTOM,
                    )
                }
            }

            Column(
                Modifier
                    .onGloballyPositioned { belowTop = it.positionInParent().y }
                    .drawBehind { if (lyricsShown > 0f) drawRect(c.surface.copy(alpha = LYRICS_SCRIM * lyricsShown)) }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
            ) {
            controls()
            }
        }
        // On top of everything: the buttons, over the cover or above the card. Drawn last, but
        // read first by TalkBack, as they come first on the page.
        Box(
            Modifier
                .fillMaxWidth()
                .semantics { isTraversalGroup = true; traversalIndex = -1f }
                .windowInsetsPadding(WindowInsets.statusBars),
        ) { topButtons((1f - cardness) * (1f - lyricsShown)) }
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

/** How far the cover may reach under the title before it shrinks instead: more than one extra title line. */
private val ART_OVERLAP = 48.dp
/** How far the status bar veil reaches down into the cover. */
private val ART_BLEND_TOP = 24.dp
/** The status bar veil's strength at the screen's top edge and where it meets the cover. */
private const val VEIL_TOP = 0.5f
private const val VEIL_EDGE = 0.28f

/** Matched: the cover's edge colors reach the page color this far into the text below. */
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

    /** The full-width cover's side, and how far below it the cover is now (see [fullWidth]), in px. */
    var fullSide = 0f
    var offset = 0f

    fun bounds(): Rect? {
        val page = page?.takeIf { it.isAttached } ?: return null
        val art = art?.takeIf { it.isAttached } ?: return null
        return page.localBoundingBoxOf(art, clipBounds = false)
    }

    /** Where the cover at [art] would be at full width: the same center line, [offset] higher. */
    fun fullWidth(art: Rect): Rect {
        val side = fullSide.takeIf { it > 0f } ?: return art
        val top = art.top - offset
        return Rect(art.center.x - side / 2, top, art.center.x + side / 2, top + side)
    }
}

/** How much of the cover's top eases into the band of top-edge colors above it. */
private val TOP_FADE = 10.dp
/** Matched: how much of the cover's bottom eases into the bottom-edge colors below it. */
private val MATCHED_FADE = 40.dp
/**
 * Dissolve: where down the cover it starts to fade into its blurred field (just above where the
 * text starts over it), and how heavy that blur is. Under the fade a softened copy rises in from
 * [DISSOLVE_SOFT_FROM], fully there by [DISSOLVE_SOFT_FULL], so the cover blurs as it fades.
 */
private const val DISSOLVE_FROM = 0.84f
private val DISSOLVE_BLUR = 110.dp
private const val DISSOLVE_SOFT_FROM = 0.78f
private const val DISSOLVE_SOFT_FULL = 0.9f
private val DISSOLVE_SOFT_BLUR = 22.dp
/** Dissolve: how far above the cover's bottom the page starts settling toward its own color. */
private val DISSOLVE_SETTLE = 30.dp
/** Card: its inset from the sides, its least top (below the buttons) and room above the text, its corners and shadow. */
private val CARD_INSET = 24.dp
private val CARD_MIN_TOP = 68.dp
private val CARD_GAP = 12.dp
private val CARD_CORNER = 22.dp
private val CARD_ELEVATION = 20.dp
/** How far into the controls their first line of text starts: source label (20 dp) or title (8 dp). */
private val CONTROLS_TOP = 20.dp
private val CONTROLS_TOP_NO_LABEL = 8.dp
/** How far the status bar veil tints toward the cover's top color so mid-tones stay clean. */
private const val VEIL_TINT = 0.25f
/** Card: its outline's strength, the status bar veil's at the top of its page, and how much darker its shadow is than the cover. */
private const val CARD_OUTLINE = 0.12f
private const val CARD_VEIL_TOP = 0.32f
private const val SHADOW_DARKEN = 0.45f
/** Matched, while the cover shrinks to a card or grows from one: how softly its bands end beside it. */
private val BAND_SOFT_TOP = 24.dp
private val BAND_SOFT_BOTTOM = 56.dp
/** Matched: how far below the cover the bottom edge's colors reach where they're heading (see ArtEdges.trend). */
private val TREND_REACH = 48.dp
/** Card: the blur of the page behind it, and one sweep of its slow drift (while music plays). */
private val CARD_BLUR = 90.dp
private const val DRIFT_MS = 22_000
/** Steps in an eased fade's gradient: enough that no band shows. */
private const val EASE_STEPS = 8

private val DISSOLVE_SATURATION = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(ArtEdges.DISSOLVE_SATURATION_FACTOR) })
private val CARD_SATURATION = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(ArtEdges.CARD_SATURATION_FACTOR) })

/** 1 for a look shown as a card, else 0. */
private fun ArtLook?.cardness() = if (this?.image != null && edges?.style == ArtStyle.Card) 1f else 0f

/** How far the page is from full width to a card, moved in step with the crossfade between looks. */
private fun ArtFade.cardness(): Float {
    val to = to.cardness()
    val from = from ?: return to
    return lerp(from.cardness(), to, progress.value)
}

private fun GraphicsLayerScope.blurBy(radius: Dp) {
    val r = radius.toPx()
    renderEffect = BlurEffect(r, r, TileMode.Clamp)
}

/**
 * The cover eased into the page around it: its top into the band above it, its bottom over
 * [MATCHED_FADE] into the edge colors (Matched) or from [DISSOLVE_FROM] into its softened copy
 * and blurred field (Dissolve). A card is shown whole.
 */
private fun Modifier.coverFade(style: ArtStyle): Modifier = if (style == ArtStyle.Card) this else this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val h = size.height
        if (h <= 0f) return@drawWithContent
        val topStop = (TOP_FADE.toPx() / h).coerceIn(0f, 0.5f)
        val from = (if (style == ArtStyle.Dissolve) DISSOLVE_FROM else 1f - MATCHED_FADE.toPx() / h).coerceIn(topStop, 1f)
        val stops = buildList {
            add(0f to Color.Transparent)
            add(topStop to Color.Black)
            for (i in 0..EASE_STEPS) {
                val t = i.toFloat() / EASE_STEPS
                add(from + (1f - from) * t to Color.Black.copy(alpha = 1f - t * t * (3 - 2 * t)))
            }
        }
        drawRect(Brush.verticalGradient(*stops.toTypedArray()), blendMode = BlendMode.DstIn)
    }

/** Dissolve's softened copy: there only from [DISSOLVE_SOFT_FROM] down, gone again by the bottom. */
private fun Modifier.softBand(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                DISSOLVE_SOFT_FROM to Color.Transparent,
                DISSOLVE_SOFT_FULL to Color.Black,
                (DISSOLVE_SOFT_FULL + 1f) / 2 to Color.Black.copy(alpha = 0.6f),
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * The page behind the cover, made from [look] in its [ArtStyle]: the cover's edge colors carried on
 * (Matched), a heavy blur of the cover with its edge rows stretched out to the page's ends
 * (Dissolve), or a slowly drifting blur of the whole cover (Card). [art] is where the cover is at
 * full width (the page is laid out around that even while the cover shrinks to a card),
 * [cardness] how far it has; [belowEnd] where the page has settled into [surface]. A card's
 * page drifts only while [drift] is true.
 */
@Composable
private fun Backdrop(
    look: ArtLook,
    art: Rect,
    belowEnd: Float,
    surface: () -> Color,
    cardness: () -> Float,
    drift: Boolean,
    alpha: () -> Float,
) {
    val image = look.image
    val edges = look.edges
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        when {
            image == null || edges == null || edges.style == ArtStyle.Matched -> Spacer(
                Modifier
                    .fillMaxSize()
                    // Its own layer only while it needs masking (see softBandEnds).
                    .graphicsLayer { compositingStrategy = if (cardness() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
                    .drawWithContent {
                        matchedPage(edges, art, belowEnd, surface())
                        softBandEnds(art, cardness())
                    },
            )
            edges.style == ArtStyle.Dissolve -> {
                StaticDissolveBlur(image, art)
                // It settles toward the page's own color by belowEnd (just into the controls' text),
                // holding the WCAG-AA toning across every control down to the bottom of the screen.
                val settle = edges.dissolveToning
                Spacer(
                    Modifier.fillMaxSize().drawBehind {
                        val s = surface()
                        val from = art.bottom - DISSOLVE_SETTLE.toPx()
                        val end = maxOf(belowEnd, from + 1f)
                        drawRect(
                            Brush.verticalGradient(
                                0f to s.copy(alpha = 0f),
                                0.35f to s.copy(alpha = settle * 0.55f),
                                0.7f to s.copy(alpha = settle * 0.9f),
                                1f to s.copy(alpha = settle),
                                startY = from, endY = end,
                            ),
                            topLeft = Offset(0f, from), size = Size(size.width, (end - from).coerceAtLeast(0f)),
                        )
                        val rest = (size.height - end).coerceAtLeast(0f)
                        if (rest > 0f) drawRect(s.copy(alpha = settle), topLeft = Offset(0f, end), size = Size(size.width, rest))
                    },
                )
            }
            else -> CardPage(image, edges, surface, drift)
        }
    }
}

/** Isolated so animating [surface] during an album crossfade does not recompose the blurred layer. */
@Composable
private fun StaticDissolveBlur(image: ImageBitmap, art: Rect) {
    Spacer(Modifier.fillMaxSize().graphicsLayer { blurBy(DISSOLVE_BLUR) }.drawBehind { drawClamped(image, art) })
}

/**
 * Matched, while the cover is narrower than the page (shrinking to a card or growing from one):
 * the bands above and below it end softly beside it rather than in a hard line. Nothing changes
 * at full width, where the cover covers both ends.
 */
private fun DrawScope.softBandEnds(art: Rect, cardness: Float) {
    val h = size.height
    if (cardness <= 0f || h <= 0f) return
    val topEnd = art.top + TOP_FADE.toPx()
    val bottomStart = art.bottom - MATCHED_FADE.toPx()
    fun at(y: Float) = (y / h).coerceIn(0f, 1f)
    val gone = Color.Black.copy(alpha = 1f - cardness)
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black,
            at(topEnd - BAND_SOFT_TOP.toPx() * cardness) to Color.Black,
            at(topEnd) to gone,
            at(bottomStart) to gone,
            at(bottomStart + BAND_SOFT_BOTTOM.toPx() * cardness) to Color.Black,
            1f to Color.Black,
        ),
        blendMode = BlendMode.DstIn,
    )
}

/** The band above the cover: its top edge's colors, never a copy of the cover itself. */
private fun DrawScope.topBand(edges: ArtEdges, art: Rect) =
    drawRect(edgeBrush(edges.top.stops, art.left, art.right), size = Size(size.width, art.top + TOP_FADE.toPx()))

/**
 * Matched: the edge colors carried on above and below the cover, settling into [surface]. Below
 * it they first keep heading where the cover's bottom was going (a darkening sky darkens a
 * little further), so the join doesn't read as a crease where a gradient stops.
 */
private fun DrawScope.matchedPage(edges: ArtEdges?, art: Rect, belowEnd: Float, surface: Color) {
    drawRect(surface)
    if (edges == null) return
    topBand(edges, art)
    // From under the cover's fade, so the page never shows through it.
    val from = art.bottom - MATCHED_FADE.toPx()
    val bandHeight = (belowEnd - from).coerceAtLeast(0f)
    if (bandHeight > 0f) {
        drawRect(edgeBrush(edges.bottom.stops, art.left, art.right), topLeft = Offset(0f, from), size = Size(size.width, bandHeight))
    }
    // The trend, eased in over TREND_REACH across exact non-overlapping bands so no alpha seam shows.
    val trend = edgeBrush(edges.trend, art.left, art.right)
    val reach = minOf(TREND_REACH.toPx(), belowEnd - art.bottom).coerceAtLeast(0f)
    if (reach > 0f) for (i in 0 until EASE_STEPS) {
        val t = (i + 0.5f) / EASE_STEPS
        val y0 = (art.bottom + reach * i / EASE_STEPS).roundToInt().toFloat()
        val y1 = (art.bottom + reach * (i + 1) / EASE_STEPS).roundToInt().toFloat()
        val stripH = (y1 - y0).coerceAtLeast(0f)
        if (stripH > 0f) drawRect(trend, topLeft = Offset(0f, y0), size = Size(size.width, stripH), alpha = t * t * (3 - 2 * t))
    }
    val afterTrend = art.bottom + reach
    val afterHeight = (belowEnd - afterTrend).coerceAtLeast(0f)
    if (afterHeight > 0f) drawRect(trend, topLeft = Offset(0f, afterTrend), size = Size(size.width, afterHeight))
    val average = edges.bottom.average
    val belowHeight = (belowEnd - art.bottom).coerceAtLeast(0f)
    if (belowHeight > 0f) {
        val below = Size(size.width, belowHeight)
        val at = Offset(0f, art.bottom)
        // It settles into the edge's overall color before the text, so the title reads on an even
        // tone, then into the page.
        drawRect(
            Brush.verticalGradient(
                0f to average.copy(alpha = 0f),
                0.15f to average.copy(alpha = 0.35f),
                0.4f to average.copy(alpha = 0.85f),
                0.6f to average,
                startY = art.bottom, endY = belowEnd,
            ),
            topLeft = at, size = below,
        )
        drawRect(
            Brush.verticalGradient(
                0f to surface.copy(alpha = 0f),
                0.25f to surface.copy(alpha = 0.08f),
                0.55f to surface.copy(alpha = 0.45f),
                0.8f to surface.copy(alpha = 0.85f),
                1f to surface,
                startY = art.bottom, endY = belowEnd,
            ),
            topLeft = at, size = below,
        )
    }
    val restHeight = (size.height - belowEnd).coerceAtLeast(0f)
    if (restHeight > 0f) drawRect(surface, topLeft = Offset(0f, belowEnd), size = Size(size.width, restHeight))
}

/**
 * Dissolve's field before its blur: the cover in [art] (center square, as it's shown), its top and
 * bottom rows stretched to the page's ends and its side columns to the page's sides, so the blur
 * carries only the cover's own edge colors outward, never its shapes.
 */
private fun DrawScope.drawClamped(image: ImageBitmap, art: Rect) {
    val s = minOf(image.width, image.height)
    val sx = (image.width - s) / 2
    val sy = (image.height - s) / 2
    val left = art.left.roundToInt()
    val right = art.right.roundToInt()
    val top = art.top.roundToInt()
    val bottom = art.bottom.roundToInt()
    val width = size.width.roundToInt()
    val height = size.height.roundToInt()
    val f = DISSOLVE_SATURATION
    if (top > 0) drawImage(image, IntOffset(sx, sy), IntSize(s, 1), IntOffset(left, 0), IntSize(right - left, top), colorFilter = f)
    drawImage(image, IntOffset(sx, sy), IntSize(s, s), IntOffset(left, top), IntSize(right - left, bottom - top), colorFilter = f)
    if (height > bottom) drawImage(image, IntOffset(sx, sy + s - 1), IntSize(s, 1), IntOffset(left, bottom), IntSize(right - left, height - bottom), colorFilter = f)
    if (left > 0) drawImage(image, IntOffset(sx, sy), IntSize(1, s), IntOffset(0, top), IntSize(left, bottom - top), colorFilter = f)
    if (width > right) drawImage(image, IntOffset(sx + s - 1, sy), IntSize(1, s), IntOffset(right, top), IntSize(width - right, bottom - top), colorFilter = f)
}

/**
 * Card: the whole cover, as tall as the page and blurred into a field of its colors, toned toward
 * [surface] as far as the controls' text needs (see ArtEdges.cardToning), and drifting slowly
 * while [drift] is true, unless the system's animations are off.
 */
@Composable
private fun CardPage(image: ImageBitmap, edges: ArtEdges, surface: () -> Color, drift: Boolean) {
    // 0 to 2 and round again: out over one sweep, back over the next. Held where it is while paused.
    val phase = remember { Animatable(0f) }
    LaunchedEffect(drift) {
        val motionScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (!drift || motionScale == 0f) return@LaunchedEffect
        while (true) {
            if (phase.value >= 2f) phase.snapTo(phase.value - 2f)
            val end = floor(phase.value) + 1f
            phase.animateTo(end, tween(((end - phase.value) * DRIFT_MS).roundToInt().coerceAtLeast(1), easing = LinearEasing))
        }
    }
    // The blur sits in its own static composable under the moving layer, clipped to the page bounds
    // so the scaled/rotated layer never overdraws outside the viewport or re-blurs on crossfades.
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val p = phase.value
                val sweep = if (p <= 1f) p else 2f - p
                val k = sweep * sweep * (3 - 2 * sweep)
                val scale = 1.08f + 0.14f * k
                scaleX = scale
                scaleY = scale
                rotationZ = 3f * k
                translationX = -10.dp.toPx() * k
                translationY = 14.dp.toPx() * k
                transformOrigin = TransformOrigin(0.5f, 0.4f)
            },
        ) {
            StaticCardBlur(image)
        }
    }
    val toning = edges.cardToning
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val s = surface()
            drawRect(s.copy(alpha = toning))
            val mid = size.height / 2
            val rampEnd = mid + (size.height - mid) * 0.45f
            drawRect(
                Brush.verticalGradient(0f to s.copy(alpha = 0f), 1f to s.copy(alpha = 0.38f), startY = mid, endY = rampEnd),
                topLeft = Offset(0f, mid), size = Size(size.width, (rampEnd - mid).coerceAtLeast(0f)),
            )
            val rest = (size.height - rampEnd).coerceAtLeast(0f)
            if (rest > 0f) drawRect(s.copy(alpha = 0.38f), topLeft = Offset(0f, rampEnd), size = Size(size.width, rest))
        },
    )
}

/** Isolated so [CardPage]'s animating [surface] and drift never recompose or re-blur the cover. */
@Composable
private fun StaticCardBlur(image: ImageBitmap) {
    Spacer(
        Modifier.fillMaxSize().graphicsLayer { blurBy(CARD_BLUR) }.drawBehind {
            val s = minOf(image.width, image.height)
            val side = size.height.roundToInt()
            drawImage(
                image, IntOffset((image.width - s) / 2, (image.height - s) / 2), IntSize(s, s),
                IntOffset(((size.width - side) / 2).roundToInt(), 0), IntSize(side, side),
                colorFilter = CARD_SATURATION,
            )
        },
    )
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
