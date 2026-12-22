@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.gregmking.refrain.feature.stats

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.design.AlbumTheme
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.CoverArt
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.ListeningSummary
import com.gregmking.refrain.library.db.TopSong
import com.gregmking.refrain.library.playedMinutes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The cards of a recap, in order; a card with nothing to show is left out. */
private enum class RecapCard { Intro, Minutes, TopArtist, TopArtists, TopSong, TopSongs, TopAlbum, Clock, Months, Summary }

private fun cardsFor(s: ListeningSummary): List<RecapCard> = buildList {
    add(RecapCard.Intro)
    add(RecapCard.Minutes)
    if (s.topArtists.isNotEmpty()) add(RecapCard.TopArtist)
    if (s.topArtists.size > 1) add(RecapCard.TopArtists)
    if (s.topSongs.isNotEmpty()) add(RecapCard.TopSong)
    if (s.topSongs.size > 1) add(RecapCard.TopSongs)
    if (s.topAlbums.isNotEmpty()) add(RecapCard.TopAlbum)
    if (s.patterns.peakHour != null) add(RecapCard.Clock)
    if (s.patterns.peakMonth != null) add(RecapCard.Months)
    add(RecapCard.Summary)
}

/**
 * A year in music, as full-screen cards: a swipe or a tap on the right goes on, a tap on the left
 * goes back, as in a story. In the colors of the year's top album; the last card can be shared as
 * an image.
 */
@Composable
fun RecapScreen(
    year: Int,
    onClose: () -> Unit,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    vm: RecapViewModel = hiltViewModel<RecapViewModel, RecapViewModel.Factory>(key = "recap-$year") { it.create(year) },
) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    val s = summary
    AlbumTheme(seed = s?.topAlbums?.firstOrNull()?.seedColor) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            when {
                s == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                s.isEmpty -> Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    CloseButton(onClose, Modifier.align(Alignment.TopEnd))
                    Text(
                        stringResource(R.string.recap_empty, year),
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    )
                }
                else -> {
                    val covers by vm.covers.collectAsStateWithLifecycle()
                    RecapPager(year, s, RecapArt(covers, vm::largeArt), vm::play, onClose, onArtist, onAlbum)
                }
            }
        }
    }
}

/** Where the recap's pictures come from: small album covers by album id, and large art by key. */
internal class RecapArt(val covers: Covers, val large: (String?) -> File?)

@Composable
internal fun RecapPager(
    year: Int,
    s: ListeningSummary,
    art: RecapArt,
    onPlay: (TopSong) -> Unit,
    onClose: () -> Unit,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    initialPage: Int = 0,
) {
    val cards = remember(s) { cardsFor(s) }
    val pager = rememberPagerState(initialPage) { cards.size }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val turn = Motion.surface<Float>()
    fun go(by: Int) {
        val target = pager.currentPage + by
        if (target in cards.indices) {
            haptics.tick()
            scope.launch { pager.animateScrollToPage(target, animationSpec = turn) }
        }
    }
    BackHandler(enabled = pager.currentPage > 0) { go(-1) }
    val next = stringResource(R.string.recap_next)
    val previous = stringResource(R.string.recap_previous)
    val position = stringResource(R.string.recap_card_position, pager.currentPage + 1, cards.size)

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Progress(pager.currentPage, cards.size, Modifier.weight(1f).semantics { stateDescription = position })
            CloseButton(onClose)
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // Taps step through, as in a story: the near third goes back, the rest goes on.
                .pointerInput(cards.size, rtl) {
                    detectTapGestures { offset ->
                        val back = if (rtl) offset.x > size.width * 2 / 3f else offset.x < size.width / 3f
                        go(if (back) -1 else 1)
                    }
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(next) { go(1); true },
                        CustomAccessibilityAction(previous) { go(-1); true },
                    )
                },
        ) { page ->
            CardFrame { room ->
                when (cards[page]) {
                    RecapCard.Intro -> IntroCard(room, year)
                    RecapCard.Minutes -> MinutesCard(room, s)
                    RecapCard.TopArtist -> TopArtistCard(room, s, art, onArtist)
                    RecapCard.TopArtists -> RankedCard(
                        room,
                        stringResource(R.string.top_artists),
                        s.topArtists.map { it.name to pluralStringResource(R.plurals.recap_minutes_short, minutes(it.ms), formatNumber(minutes(it.ms))) },
                    )
                    RecapCard.TopSong -> TopSongCard(room, s, art, onPlay)
                    RecapCard.TopSongs -> RankedCard(
                        room,
                        stringResource(R.string.top_songs),
                        s.topSongs.map { it.title to listOfNotNull(it.artist, pluralStringResource(R.plurals.play_count, it.plays, formatNumber(it.plays))).joinToString(" · ") },
                    )
                    RecapCard.TopAlbum -> TopAlbumCard(room, s, art, onAlbum)
                    RecapCard.Clock -> ClockCard(room, s)
                    RecapCard.Months -> MonthsCard(room, s)
                    RecapCard.Summary -> SummaryCard(year, s)
                }
            }
        }
    }
}

/** The space a card has. [short] is a phone on its side: too low to stack a card, and wide enough not to. */
private class Room(val width: Dp, val height: Dp) {
    val short = height < SHORT_CARD && width >= WIDE_CARD
}

/** Centers a card in its page, and lets it scroll when it's taller, as with large text. */
@Composable
private fun CardFrame(card: @Composable (Room) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        val room = Room(maxWidth, maxHeight)
        Box(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            contentAlignment = Alignment.Center,
        ) { card(room) }
    }
}

/**
 * A card around one [picture], up to [size]: the heading above it and the words below, or where
 * the page is [Room.short], both beside it, so nothing falls off the bottom. There, a heading that
 * the picture finishes ("You listened for" 300 minutes) comes before it with [headingFirst].
 */
@Composable
private fun PictureCard(
    room: Room,
    heading: String?,
    size: Dp,
    spacing: Dp,
    picture: @Composable (Dp) -> Unit,
    headingFirst: Boolean = false,
    words: @Composable ColumnScope.() -> Unit,
) {
    if (room.short) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            if (headingFirst && heading != null) Box(Modifier.weight(1f, fill = false)) { Eyebrow(heading) }
            picture(minOf(size, room.height, room.width * 0.4f))
            Column(
                Modifier.weight(1f, fill = false),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing),
            ) {
                if (!headingFirst && heading != null) Eyebrow(heading)
                words()
            }
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing)) {
            heading?.let { Eyebrow(it) }
            // Smaller on a low page, such as half of a split screen, to leave the words some of it.
            picture(minOf(size, room.height * 0.6f))
            words()
        }
    }
}

/** One segment per card, filled up to the one showing. */
@Composable
private fun Progress(current: Int, count: Int, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            val fill by animateFloatAsState(if (i <= current) 1f else 0f, Motion.fade(), label = "recap-progress-$i")
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = fill
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        }
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
private fun CloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClose, shapes = IconButtonDefaults.shapes(), modifier = modifier) {
        Icon(painterResource(AppIcons.Close), contentDescription = stringResource(R.string.recap_close))
    }
}

/** A slowly turning expressive shape behind a card's centerpiece. */
@Composable
private fun BoxScope.TurningShape(shape: Shape, size: Dp) {
    val turn = rememberInfiniteTransition(label = "recap-turn")
    val angle by turn.animateFloat(0f, 360f, infiniteRepeatable(tween(40_000, easing = LinearEasing)), label = "recap-angle")
    Box(
        Modifier
            .align(Alignment.Center)
            .size(size)
            .graphicsLayer { rotationZ = angle }
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer),
    )
}

/** A card's small heading above its big content. */
@Composable
private fun Eyebrow(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun IntroCard(room: Room, year: Int) {
    Box(contentAlignment = Alignment.Center) {
        TurningShape(MaterialShapes.Cookie12Sided.toShape(), minOf(300.dp, room.height))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                year.toString(),
                style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 1.6f),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.recap_intro),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun MinutesCard(room: Room, s: ListeningSummary) {
    val minutes = minutes(s.totals.ms)
    PictureCard(
        room,
        heading = stringResource(R.string.recap_you_listened_for),
        size = 300.dp,
        spacing = 16.dp,
        picture = { size ->
            Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                TurningShape(MaterialShapes.Flower.toShape(), size)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatNumber(minutes),
                        style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        pluralStringResource(R.plurals.recap_minutes, minutes),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        },
        headingFirst = true,
    ) {
        val days = minutes / (24 * 60)
        val hours = minutes / 60
        val equivalent = when {
            days >= 1 -> pluralStringResource(R.plurals.recap_days_equivalent, days, formatNumber(days))
            hours >= 1 -> pluralStringResource(R.plurals.recap_hours_equivalent, hours, formatNumber(hours))
            else -> null
        }
        if (equivalent != null) {
            Text(equivalent, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/** A cover on a [PictureCard], with a little more room around it when it's in the column. */
@Composable
private fun CardCover(room: Room, file: File?, shape: Shape, size: Dp, onClick: (() -> Unit)? = null) {
    CoverArt(
        file,
        shape,
        size,
        modifier = Modifier
            .padding(vertical = if (room.short) 0.dp else 12.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

@Composable
private fun TopArtistCard(room: Room, s: ListeningSummary, art: RecapArt, onArtist: (Long) -> Unit) {
    val top = s.topArtists.first()
    PictureCard(
        room,
        heading = stringResource(R.string.recap_top_artist),
        size = 240.dp,
        spacing = 12.dp,
        picture = { size ->
            CardCover(room, art.large(top.artKey), MaterialShapes.Cookie9Sided.toShape(), size, top.artistId?.let { id -> { onArtist(id) } })
        },
    ) {
        BigName(top.name)
        Text(
            listOf(
                pluralStringResource(R.plurals.recap_minutes_short, minutes(top.ms), formatNumber(minutes(top.ms))),
                pluralStringResource(R.plurals.play_count, top.plays, formatNumber(top.plays)),
            ).joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopSongCard(room: Room, s: ListeningSummary, art: RecapArt, onPlay: (TopSong) -> Unit) {
    val top = s.topSongs.first()
    PictureCard(
        room,
        heading = stringResource(R.string.recap_top_song),
        size = 240.dp,
        spacing = 12.dp,
        picture = { size -> CardCover(room, art.covers[top.albumId], RoundedCornerShape(28.dp), size) },
    ) {
        BigName(top.title)
        top.artist?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Text(
            pluralStringResource(R.plurals.play_count, top.plays, formatNumber(top.plays)),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (top.albumId != null) {
            Button(onClick = { onPlay(top) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
                Icon(painterResource(AppIcons.PlayArrowFilled), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.play))
            }
        }
    }
}

@Composable
private fun TopAlbumCard(room: Room, s: ListeningSummary, art: RecapArt, onAlbum: (Long) -> Unit) {
    val top = s.topAlbums.first()
    PictureCard(
        room,
        heading = stringResource(R.string.recap_top_album),
        size = 280.dp,
        spacing = 12.dp,
        picture = { size ->
            CardCover(room, art.large(top.artKey), RoundedCornerShape(28.dp), size, top.albumId?.let { id -> { onAlbum(id) } })
        },
    ) {
        BigName(top.title)
        top.artist?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A top-five list, big. Where the page is [Room.short] the heading goes beside it, so all five fit. */
@Composable
private fun RankedCard(room: Room, title: String, rows: List<Pair<String, String>>) {
    if (room.short) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            Eyebrow(title)
            RankedRows(rows, small = true, modifier = Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Eyebrow(title)
            RankedRows(rows, small = false)
        }
    }
}

@Composable
private fun RankedRows(rows: List<Pair<String, String>>, small: Boolean, modifier: Modifier = Modifier) {
    val type = MaterialTheme.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (small) 4.dp else 20.dp)) {
        rows.forEachIndexed { i, (name, detail) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatNumber(i + 1),
                    style = if (small) type.headlineMedium else type.displaySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.widthIn(min = 48.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(name, style = if (small) type.titleMedium else type.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(detail, style = if (small) type.bodySmall else type.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ClockCard(room: Room, s: ListeningSummary) {
    val context = LocalContext.current
    val peak = s.patterns.peakHour ?: return
    val persona = when (peak) {
        in 5..11 -> R.string.recap_clock_early
        in 12..17 -> R.string.recap_clock_afternoon
        in 18..22 -> R.string.recap_clock_evening
        else -> R.string.recap_clock_night
    }
    PictureCard(
        room,
        heading = null,
        size = 160.dp,
        spacing = 16.dp,
        picture = { size ->
            Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                TurningShape(MaterialShapes.Sunny.toShape(), size)
                Icon(painterResource(AppIcons.Headphones), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(56.dp))
            }
        },
    ) {
        BigName(stringResource(persona))
        val locale = LocalLocale.current.platformLocale
        val peakText = stringResource(R.string.stats_peak_hour, hourLabel(context, peak, locale))
        Text(peakText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ListenBars(
            values = s.patterns.byHour,
            highlight = peak,
            labels = remember(context, locale) { hourAxis(context, locale) },
            description = peakText,
            height = 120.dp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun MonthsCard(room: Room, s: ListeningSummary) {
    val p = s.patterns
    val peak = p.peakMonth ?: return
    Column(Modifier.fillMaxWidth().widthIn(max = 480.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val locale = LocalLocale.current.platformLocale
        val heading = stringResource(R.string.recap_biggest_month, monthName(peak, locale))
        BigName(heading)
        ListenBars(
            values = p.byMonth,
            highlight = peak - 1,
            labels = remember(locale) { monthAxis(locale) },
            description = heading,
            height = if (room.short) 96.dp else 160.dp,
        )
        if (p.longestStreak > 1) {
            Text(
                pluralStringResource(R.plurals.stats_longest_streak, p.longestStreak, formatNumber(p.longestStreak)),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (s.newArtists > 0) {
            Text(pluralStringResource(R.plurals.new_artist_count, s.newArtists, formatNumber(s.newArtists)), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** The year on one card, made to be shared: minutes and the top five artists and songs. */
@Composable
private fun SummaryCard(year: Int, s: ListeningSummary) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val title = stringResource(R.string.recap_share_title, year)
    var sharing by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                // 4:5, or taller when large text needs it, so nothing is cut off here or in the image.
                .layout { measurable, constraints ->
                    val width = constraints.maxWidth
                    val placeable = measurable.measure(Constraints(minWidth = width, maxWidth = width, minHeight = width * 5 / 4))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                // Recorded as it's drawn, so Share sends exactly what's on screen.
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                },
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                val minutes = minutes(s.totals.ms)
                Column {
                    Text(formatNumber(minutes), style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"))
                    Text(pluralStringResource(R.plurals.minutes_listened, minutes), style = MaterialTheme.typography.titleSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    SummaryList(stringResource(R.string.top_artists), s.topArtists.map { it.name }, Modifier.weight(1f))
                    SummaryList(stringResource(R.string.top_songs), s.topSongs.map { it.title }, Modifier.weight(1f))
                }
                Spacer(Modifier.weight(1f))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.labelLarge)
            }
        }
        FilledTonalButton(
            onClick = {
                if (sharing) return@FilledTonalButton
                sharing = true
                scope.launch {
                    try {
                        shareImage(context, layer, "recap-$year.png", title)
                    } finally {
                        sharing = false
                    }
                }
            },
            enabled = !sharing,
            shapes = ButtonDefaults.shapes(),
        ) {
            Icon(painterResource(AppIcons.Share), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.recap_share))
        }
    }
}

@Composable
private fun SummaryList(title: String, names: List<String>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        names.forEachIndexed { i, name ->
            Text(
                "${formatNumber(i + 1)}  $name",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A name or headline, as big as fits. */
@Composable
private fun BigName(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.headlineLarge,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

private fun minutes(ms: Long): Int = playedMinutes(ms).toInt()

private const val RECAP_TAG = "Recap"

/** The narrowest page where a card's words have room beside its picture without cutting off a headline. */
private val WIDE_CARD = 560.dp
/**
 * Below this height, on a page at least [WIDE_CARD] across, a card puts its words beside its picture: the
 * tallest card, the top song with a two-line title, needs this much to stack them.
 */
private val SHORT_CARD = 540.dp

/** Saves what [layer] last drew as a PNG in the shared cache folder and opens the share sheet with it. */
private suspend fun shareImage(context: Context, layer: GraphicsLayer, name: String, title: String) {
    try {
        val bitmap = layer.toImageBitmap().asAndroidBitmap()
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val target = File(dir, name)
            val temp = File.createTempFile("recap-", ".tmp", dir)
            try {
                temp.outputStream().use {
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                        throw IOException("Couldn't encode recap PNG")
                    }
                }
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                }
            } finally {
                temp.delete()
            }
            target
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The clip lets the share sheet show the image as its preview.
        send.clipData = ClipData.newUri(context.contentResolver, title, uri)
        val chooser = Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { context.startActivity(chooser) } catch (_: ActivityNotFoundException) {}
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(RECAP_TAG, "Couldn't share recap image", e)
    }
}
