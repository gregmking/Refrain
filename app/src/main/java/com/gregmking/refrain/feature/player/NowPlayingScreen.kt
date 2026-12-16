@file:OptIn(UnstableApi::class, ExperimentalMaterial3ExpressiveApi::class)

package com.gregmking.refrain.feature.player

import android.app.Activity
import android.content.ContentUris
import android.provider.MediaStore
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.state.ProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberCurrentMediaItemState
import androidx.media3.ui.compose.state.rememberNextButtonState
import androidx.media3.ui.compose.state.rememberPlayPauseButtonState
import androidx.media3.ui.compose.state.rememberPreviousButtonState
import androidx.media3.ui.compose.state.rememberProgressStateWithTickInterval
import androidx.media3.ui.compose.state.rememberRepeatButtonState
import androidx.media3.ui.compose.state.rememberShuffleButtonState
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.AlbumTheme
import com.gregmking.refrain.core.design.ArtColor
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
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Now Playing: the whole, uncropped album cover framed as a crisp rounded card over a slowly
 * drifting ambient blur of itself, toned toward the album's dim surface for reliable text and
 * control contrast across light, white, colorful, and dark covers. Below: source label, single-line
 * marquee title and artist, wavy seek bar, shuffle / previous / play-pause / next / repeat, and
 * the volume slider with the audio output chip.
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
    matchCoverBrightness: Boolean = false,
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
    // The cover and its measured colors as one loaded look: the page holds the previous one until
    // the new one is ready, then crossfades the cover while the colors blend over the same spec.
    val artSize = rememberArtSize()
    val look by rememberArtLook(artFile, metadata.albumId, artSize)
    val albumSpec = Motion.albumChange<Float>()
    val fade = rememberArtFade(look, albumSpec)
    val songId = item.mediaItem?.mediaId
    PrefetchNeighbours(player, artSize)
    val edges = look?.edges
    val appDark = MaterialTheme.colorScheme.isDark
    // Covers with no usable seed (grey, black, white) still get a light or dark neutral scheme.
    val seed = look?.albumId?.let(seeds::get) ?: edges?.average?.toArgb()
    val pageDark = if (matchCoverBrightness) (edges?.darkPage ?: appDark) else appDark
    // The system bar icons can only switch, not blend: they follow whichever cover shows more,
    // so they flip halfway through a change rather than at its start.
    val barEdges by remember { derivedStateOf { fade.dominant?.edges } }
    val barsDark = if (matchCoverBrightness) (barEdges?.darkPage ?: appDark) else appDark
    // Lyrics: looked up only while the lyrics view is open, so nothing about what's playing
    // leaves the phone unless the user asks to see them.
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    // 1 with the lyrics showing, 0 with the cover, and between while one gives way to the other.
    val lyricsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val lyricsAnim = remember { Animatable(if (showLyrics) 1f else 0f) }
    LaunchedEffect(showLyrics) { lyricsAnim.animateTo(if (showLyrics) 1f else 0f, lyricsSpec) }
    val lyricsShown by lyricsAnim.asState()
    val lyricsScope = rememberCoroutineScope()
    // Back leaves the lyrics for the cover first, rather than closing Now Playing. A back swipe
    // plays that change as it goes, so the cover shows where it leads, and a cancelled swipe
    // brings the lyrics back.
    PredictiveBackHandler(enabled = showLyrics) { events ->
        // From where the lyrics are, should the swipe start while they're still coming in.
        val from = lyricsAnim.value
        try {
            events.collect { lyricsAnim.snapTo(from * (1f - Motion.PredictiveBack.transform(it.progress))) }
            showLyrics = false
        } catch (e: CancellationException) {
            lyricsScope.launch { lyricsAnim.animateTo(1f, lyricsSpec) }
            throw e
        }
    }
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
    // Subtle cover breathing: resting slightly smaller and closer to the backdrop while paused,
    // springing back to full presence when playback resumes.
    val isPlaying = !playPause.showPlay
    val coverScale by animateFloatAsState(if (isPlaying) 1f else 0.94f, Motion.surface(), label = "cover-scale")
    val coverShadow by animateFloatAsState(if (isPlaying) 1f else 0.45f, Motion.fade(), label = "cover-shadow")

    // With lyrics showing, the whole page sits under the page-colored scrim, so the status bar
    // icons follow the page.
    val lightTop = if (showLyrics) !pageDark else edges?.lightTop(pageDark) ?: !pageDark
    val barsLightTop = if (showLyrics) !barsDark else barEdges?.lightTop(barsDark) ?: !barsDark

    // While the sheet covers the screen the status bar icons follow the top of the page and the
    // navigation bar's the page. Otherwise (and once the sheet is gone) they follow the app again.
    val view = LocalView.current
    DisposableEffect(view, coversSystemBars, barsLightTop, barsDark, appDark) {
        val controller = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        fun appBars() = controller?.run { isAppearanceLightStatusBars = !appDark; isAppearanceLightNavigationBars = !appDark }
        if (coversSystemBars) controller?.run { isAppearanceLightStatusBars = barsLightTop; isAppearanceLightNavigationBars = !barsDark }
        else appBars()
        onDispose { appBars() }
    }

    AlbumTheme(seed, dark = pageDark, spec = albumSpec) {
    val c = MaterialTheme.colorScheme
    // Light pages tone toward surfaceDim (tone 87, soft tinted mist) instead of near-pure white
    // (tone 98), keeping white album cards and translucent controls clearly separated.
    val backdropTone = c.surfaceDim
    if (showQueue) QueueSheet(player, onDismiss = { showQueue = false })
    // Gentle status bar protection tinted toward the cover's top color so mid-tones stay clean.
    val veilTarget = run {
        val base = if (lightTop) Color.White else Color.Black
        val topColor = edges?.cardTop
        if (topColor != null) ArtColor.mix(base, topColor, VEIL_TINT) else base
    }
    val veil by animateColorAsState(veilTarget, Motion.albumChange(), label = "veil")
    // A card's shadow in its own darkened color: grey looks dirty on a colored page.
    val shadowTint by animateColorAsState(
        edges?.let { ArtColor.mix(it.average, Color.Black, SHADOW_DARKEN) } ?: Color.Black, Motion.albumChange(), label = "shadow",
    )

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
    val compact = !wide && maxHeight < COMPACT_HEIGHT
    // Top bar icon tint follows what sits behind the top bar (which can be lighter or darker than
    // the overall cover). Animated smoothly with the album crossfade.
    val plainButtonsTarget = when {
        lightTop == !pageDark -> c.onSurface
        lightTop -> Color.Black.copy(alpha = 0.87f)
        else -> Color.White
    }
    val plainButtons by animateColorAsState(plainButtonsTarget, Motion.albumChange(), label = "plain-buttons")
    val topButtons: @Composable BoxScope.(pill: Boolean) -> Unit = { pill ->
        val container = if (pill) Color.Black.copy(alpha = 0.32f) else Color.Transparent
        val content = if (pill) Color.White else plainButtons
        FilledIconToggleButton(
            checked = showLyrics,
            onCheckedChange = { haptics.toggle(it); showLyrics = it },
            enabled = songId?.toLongOrNull() != null, // no lyrics lookup for a file from another app
            shapes = IconButtonDefaults.toggleableShapes(),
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
            shapes = IconButtonDefaults.shapes(),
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
            onAlbum = onAlbum,
            onArtist = onArtist,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 12.dp),
        )
        FilledIconButton(
            onClick = onCollapse,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = content),
            modifier = Modifier.padding(start = 12.dp, top = 12.dp),
        ) {
            Icon(painterResource(AppIcons.KeyboardArrowDown), contentDescription = stringResource(R.string.collapse), modifier = Modifier.size(28.dp))
        }
    }
    // The rounded cover card. In portrait mode, buttons and full-width lyrics live outside this
    // pane; in wide (landscape) mode, they overlay the cover on the left half of the screen.
    val artPane: @Composable (side: Dp, shape: Shape, elevation: Dp, overlayChrome: Boolean, boxModifier: Modifier) -> Unit = { side, shape, elevation, overlayChrome, boxModifier ->
        Box(boxModifier.size(side).shadow(elevation, shape, clip = false, ambientColor = shadowTint, spotColor = shadowTint).clip(shape)) {
            val lyricsBlur = if (overlayChrome && lyricsShown > 0.01f) Modifier.blur(LYRICS_BLUR * lyricsShown) else Modifier
            fade.Layers { shown, alpha ->
                Box(Modifier.matchParentSize().graphicsLayer { this.alpha = alpha() }.then(lyricsBlur)) {
                    val image = shown.image
                    if (image != null) {
                        Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else if (shown.file == null) {
                        CoverArt(null, shape, side)
                    }
                }
            }
            if (overlayChrome && lyricsShown > 0f) {
                Box(Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown }.background(backdropTone.copy(alpha = LYRICS_SCRIM)))
                LyricsView(
                    state = lyrics,
                    positionMs = { progress.currentPositionMs },
                    onSeek = { player.seekTo(it) },
                    onRetry = lyricsVm::retry,
                    modifier = Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown },
                    clearTop = BUTTONS_BOTTOM,
                )
            }
            // Subtle outline so white-bordered or pure-white covers always keep a crisp gallery edge.
            if (!overlayChrome && lyricsShown < 1f) Spacer(
                Modifier.matchParentSize().border(Dp.Hairline, c.onSurface.copy(alpha = CARD_OUTLINE * (1f - lyricsShown)), shape),
            )
            if (overlayChrome) topButtons(true)
        }
    }
    val sourceLabel = listOfNotNull(
        source.subtitle?.toString()?.takeIf { it.isNotBlank() },
        source.title?.toString()?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    val controls: @Composable ColumnScope.() -> Unit = {
        val topGap = if (compact) 6.dp else CONTROLS_TOP
        if (sourceLabel.isNotEmpty()) {
            Text(
                sourceLabel,
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp),
                color = c.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(start = 24.dp, end = 24.dp, top = topGap)
                    .then(if (openSource != null) Modifier.clickable(role = Role.Button, onClick = openSource) else Modifier),
            )
        }

        Row(
            Modifier.padding(start = 24.dp, end = 24.dp, top = if (sourceLabel.isNotEmpty()) 8.dp else topGap),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Single-line marquee keeps the controls height constant across every song, so the
            // cover never resizes or jumps when moving between short and long titles. AnimatedContent
            // keyed on songId both resets marquee and syncs typography smoothly with the cover fade.
            val titleFade = Motion.fade<Float>()
            val titleSlide = Motion.color<IntOffset>()
            val heading = TrackHeading(
                songId = songId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                artistId = metadata.artistId,
                album = metadata.albumTitle?.toString().orEmpty(),
                albumId = metadata.albumId,
            )
            val openArtist by rememberUpdatedState(onArtist)
            val openAlbum by rememberUpdatedState(onAlbum)
            val goToArtist = stringResource(R.string.go_to_artist)
            val goToAlbum = stringResource(R.string.go_to_album)
            AnimatedContent(
                targetState = heading,
                contentKey = { it.songId },
                transitionSpec = {
                    (fadeIn(titleFade) + slideInVertically(titleSlide) { it / 8 })
                        .togetherWith(fadeOut(titleFade))
                        .using(SizeTransform(clip = false))
                },
                label = "track-heading",
                modifier = Modifier.weight(1f),
            ) { shown ->
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        shown.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val fadePx = MARQUEE_FADE.toPx().coerceAtMost(size.width)
                                if (fadePx > 0f) {
                                    val rtl = layoutDirection == LayoutDirection.Rtl
                                    drawRect(
                                        Brush.horizontalGradient(
                                            0f to if (rtl) Color.Transparent else Color.Black,
                                            1f to if (rtl) Color.Black else Color.Transparent,
                                            startX = if (rtl) 0f else size.width - fadePx,
                                            endX = if (rtl) fadePx else size.width,
                                        ),
                                        topLeft = Offset(if (rtl) 0f else size.width - fadePx, 0f),
                                        size = Size(fadePx, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                }
                            }
                            .basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = MARQUEE_DELAY_MS,
                                repeatDelayMillis = MARQUEE_DELAY_MS,
                            ),
                    )
                    val separator = c.onSurfaceVariant
                    val pressed = c.primary.copy(alpha = 0.12f)
                    Text(
                        remember(shown, separator, pressed) {
                            byline(shown, separator, pressed, onArtist = { openArtist(it) }, onAlbum = { openAlbum(it) })
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 24.sp),
                        color = c.primary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        // TalkBack reads the line as one, with its links in the links menu. A
                        // double-tap opens the artist (the album, with no artist), and the other
                        // is an action, so neither takes a trip through that menu.
                        modifier = Modifier.semantics {
                            val actions = listOfNotNull(
                                shown.artistId?.let { id -> CustomAccessibilityAction(goToArtist) { openArtist(id); true } },
                                shown.albumId?.let { id -> CustomAccessibilityAction(goToAlbum) { openAlbum(id); true } },
                            )
                            actions.firstOrNull()?.let { onClick(it.label, it.action) }
                            if (actions.size > 1) customActions = actions.drop(1)
                        },
                    )
                }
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
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = if (compact) 12.dp else 24.dp)) {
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
            ) {
                when (mode) {
                    Player.REPEAT_MODE_OFF -> haptics.toggle(true)
                    Player.REPEAT_MODE_ALL -> haptics.tick()
                    else -> haptics.toggle(false)
                }
                repeat.onClick()
            }
        }
        }
        }

        Row(
            Modifier.fillMaxWidth().padding(
                start = 24.dp,
                end = 24.dp,
                top = if (compact) 8.dp else 20.dp,
                bottom = if (compact) 8.dp else 16.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        ) {
            VolumeSlider(Modifier.weight(1f))
            OutputChip()
        }
    }

    if (wide) {
        // Landscape on a wide window: the cover on the left, the controls beside it.
        Row(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    drawRect(backdropTone)
                    if (lyricsShown > 0f) drawRect(backdropTone.copy(alpha = LYRICS_SCRIM * lyricsShown))
                }
                .windowInsetsPadding(WindowInsets.safeDrawing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().padding(24.dp), contentAlignment = Alignment.Center) {
                artPane(
                    minOf(maxWidth, maxHeight),
                    RoundedCornerShape(28.dp),
                    0.dp,
                    true,
                    Modifier.graphicsLayer {
                        val s = 1f - (1f - coverScale) * (1f - lyricsShown)
                        scaleX = s
                        scaleY = s
                    },
                )
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                val wideScroll = rememberScrollState()
                Column(Modifier.verticalScroll(wideScroll, enabled = wideScroll.maxValue > 0)) { controls() }
            }
        }
    } else {
        val drift = !playPause.showPlay && !showLyrics && !showQueue && coversSystemBars
        Box(Modifier.fillMaxSize()) {
            // Underneath: the cover blurred into a slowly drifting chromatic field, crossfaded in
            // step with the cover itself.
            Spacer(Modifier.matchParentSize().drawBehind { drawRect(backdropTone) })
            fade.Layers { shown, alpha -> CardBackdrop(shown, { backdropTone }, pageDark, drift, alpha) }
            // Soft status-bar veil at the top edge when lyrics aren't covering the page.
            Spacer(
                Modifier.matchParentSize().drawBehind {
                    if (lyricsShown < 1f) {
                        val h = VEIL_HEIGHT.toPx().coerceAtMost(size.height)
                        drawRect(
                            Brush.verticalGradient(
                                0f to veil.copy(alpha = CARD_VEIL_TOP * (1f - lyricsShown)),
                                1f to veil.copy(alpha = 0f),
                                endY = h,
                            ),
                            size = Size(size.width, h),
                        )
                    }
                },
            )

            Column(Modifier.fillMaxSize()) {
                // Top bar: Collapse, Queue, Lyrics, More. Placed first in the column so TalkBack
                // naturally reads these actions first, and kept completely off the artwork.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .drawBehind { if (lyricsShown > 0f) drawRect(backdropTone.copy(alpha = LYRICS_SCRIM * lyricsShown)) }
                        .windowInsetsPadding(WindowInsets.statusBars),
                ) {
                    topButtons(false)
                }

                // On compact portrait windows (e.g. 50/50 split-screen) the cover has no room, so
                // crossfade full-height controls and lyrics in the same slot rather than squeezing both.
                if (compact) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .drawBehind { if (lyricsShown > 0f) drawRect(backdropTone.copy(alpha = LYRICS_SCRIM * lyricsShown)) }
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
                    ) {
                        if (lyricsShown < 1f) {
                            val compactScroll = rememberScrollState()
                            Column(
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(compactScroll, enabled = compactScroll.maxValue > 0)
                                    .graphicsLayer { alpha = 1f - lyricsShown },
                                verticalArrangement = Arrangement.Center,
                            ) {
                                controls()
                            }
                        }
                        if (lyricsShown > 0f) {
                            LyricsView(
                                state = lyrics,
                                positionMs = { progress.currentPositionMs },
                                onSeek = { player.seekTo(it) },
                                onRetry = lyricsVm::retry,
                                modifier = Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown },
                                clearTop = 8.dp,
                            )
                        }
                    }
                } else {
                    // Middle stage: centered rounded cover card + seamless full-width lyrics overlay.
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        BoxWithConstraints(
                            Modifier
                                .fillMaxSize()
                                .padding(top = if (sourceLabel.isNotEmpty()) 6.dp else 0.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val targetSide = minOf(maxWidth - CARD_INSET * 2, maxHeight - CARD_GAP * 2).coerceAtLeast(0.dp)
                            val side by animateDpAsState(targetSide, Motion.albumChange(), label = "card-side")
                            artPane(
                                side,
                                RoundedCornerShape(CARD_CORNER),
                                CARD_ELEVATION * (1f - lyricsShown) * coverShadow,
                                false,
                                Modifier.graphicsLayer {
                                    alpha = 1f - lyricsShown
                                    scaleX = coverScale
                                    scaleY = coverScale
                                },
                            )
                        }
                        if (lyricsShown > 0f) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .graphicsLayer { alpha = lyricsShown }
                                    .background(backdropTone.copy(alpha = LYRICS_SCRIM)),
                            )
                            LyricsView(
                                state = lyrics,
                                positionMs = { progress.currentPositionMs },
                                onSeek = { player.seekTo(it) },
                                onRetry = lyricsVm::retry,
                                modifier = Modifier.matchParentSize().graphicsLayer { alpha = lyricsShown },
                                clearTop = 8.dp,
                            )
                        }
                    }

                    // Bottom controls: fixed-height title/seek/transport/volume block.
                    Column(
                        Modifier
                            .drawBehind { if (lyricsShown > 0f) drawRect(backdropTone.copy(alpha = LYRICS_SCRIM * lyricsShown)) }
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
}

/** Snapshot of the title, artist and album block so AnimatedContent crossfades cleanly on track changes. */
internal data class TrackHeading(
    val songId: String?,
    val title: String,
    val artist: String,
    val artistId: Long?,
    val album: String,
    val albumId: Long?,
)

/**
 * "Artist · Album" under the title, each a link to its page when it's in the library. One line
 * that's cut short at its end, so a long line loses the album's name before the artist's.
 */
internal fun byline(
    heading: TrackHeading,
    separator: Color,
    pressed: Color,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
): AnnotatedString = buildAnnotatedString {
    val styles = TextLinkStyles(pressedStyle = SpanStyle(background = pressed))
    fun part(text: String, id: Long?, open: (Long) -> Unit) {
        if (id == null) append(text) else withLink(LinkAnnotation.Clickable(text, styles) { open(id) }) { append(text) }
    }
    if (heading.artist.isNotEmpty()) part(heading.artist, heading.artistId, onArtist)
    if (heading.artist.isNotEmpty() && heading.album.isNotEmpty()) withStyle(SpanStyle(color = separator)) { append(" · ") }
    if (heading.album.isNotEmpty()) part(heading.album, heading.albumId, onAlbum)
}

/** How strongly the page color covers the backdrop while lyrics show, and blur in wide mode. */
private const val LYRICS_SCRIM = 0.84f
private val LYRICS_BLUR = 40.dp
/** Where the buttons over the cover end in wide mode (12 dp in, 48 dp tall). */
private val BUTTONS_BOTTOM = 60.dp
/** Below this portrait height (e.g. phone split-screen), hide the cover art so controls never clip. */
private val COMPACT_HEIGHT = 540.dp

private const val MARQUEE_DELAY_MS = 2000
private val MARQUEE_FADE = 18.dp
private val CONTROLS_TOP = 16.dp

private val SQUISH = 12.dp
private val SKIP_WIDTH = 72.dp
private val PLAY_WIDTH = 120.dp
private val PLAY_WIDTH_PAUSED = 104.dp
private val TRANSPORT_WIDTH = SKIP_WIDTH * 2 + PLAY_WIDTH + 16.dp
private val MODE_BUTTON = 48.dp

/** Card geometry, outline, shadow, and ambient backdrop constants. */
private val CARD_INSET = 24.dp
private val CARD_GAP = 6.dp
private val CARD_CORNER = 22.dp
private val CARD_ELEVATION = 20.dp
private const val CARD_OUTLINE = 0.14f
private const val SHADOW_DARKEN = 0.45f
private const val CARD_VEIL_TOP = 0.24f
private val VEIL_HEIGHT = 120.dp
private const val VEIL_TINT = 0.25f
private val CARD_BLUR = 90.dp
private const val DRIFT_MS = 22_000

private val CARD_SATURATION = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(ArtEdges.CARD_SATURATION_FACTOR) })

/**
 * Shuffle or repeat: a plain icon when off, a translucent accent-tinted rounded square when on
 * so it stays clearly distinct over light, white, colorful, and dark ambient backdrops alike.
 */
@Composable
private fun ModeButton(icon: Int, label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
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
    val onContainer = c.primary.copy(alpha = if (c.isDark) 0.24f else 0.18f)
    val onContent = if (c.isDark) c.primary else c.onSurface
    val containerColor by animateColorAsState(if (on) onContainer else Color.Transparent, Motion.fade(), label = "mode-bg")
    val contentColor by animateColorAsState(if (on) onContent else c.onSurfaceVariant, Motion.fade(), label = "mode-fg")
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
 * Previous / next transport button: uses a translucent onSurface pill so it subtly absorbs the
 * album blur underneath while always contrasting cleanly on both pure-white and dark covers.
 */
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
    val c = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (pressed) 16.dp else 26.dp, Motion.component(), label = "skip-corner")
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(corner),
        color = c.onSurface.copy(alpha = if (c.isDark) 0.13f else 0.11f),
        contentColor = c.onSurface,
        interactionSource = source,
        modifier = Modifier.size(width, 76.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = label, modifier = Modifier.size(32.dp))
        }
    }
}

private fun GraphicsLayerScope.blurBy(radius: Dp) {
    val r = radius.toPx()
    renderEffect = BlurEffect(r, r, TileMode.Clamp)
}

/**
 * Full-screen ambient backdrop for [look]: the cover blurred into a saturated chromatic field,
 * toned toward [surface] as far as the controls' text needs (see ArtEdges.cardToning), and
 * drifting slowly while [drift] is true (unless system animations are off).
 */
@Composable
private fun CardBackdrop(look: ArtLook, surface: () -> Color, dark: Boolean, drift: Boolean, alpha: () -> Float) {
    val image = look.image ?: return
    val edges = look.edges ?: return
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
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha() }) {
        // The blur sits in its own static composable under the moving layer, clipped to page bounds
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
        val toning = edges.cardToning(dark)
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val s = surface()
                drawRect(s.copy(alpha = toning))
                val mid = size.height / 2
                val rampEnd = mid + (size.height - mid) * 0.45f
                drawRect(
                    Brush.verticalGradient(0f to s.copy(alpha = 0f), 1f to s.copy(alpha = 0.34f), startY = mid, endY = rampEnd),
                    topLeft = Offset(0f, mid), size = Size(size.width, (rampEnd - mid).coerceAtLeast(0f)),
                )
                val rest = (size.height - rampEnd).coerceAtLeast(0f)
                if (rest > 0f) drawRect(s.copy(alpha = 0.34f), topLeft = Offset(0f, rampEnd), size = Size(size.width, rest))
            },
        )
    }
}

/** Isolated so [CardBackdrop]'s animating [surface] and drift never recompose or re-blur the cover. */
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
 * The seek bar and its times. The position changes ten times a second: the bar reads it while
 * drawing, and the elapsed time only recomposes this when the second it shows changes.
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
