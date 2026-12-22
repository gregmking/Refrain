@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.gregmking.refrain.feature.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gregmking.refrain.R
import com.gregmking.refrain.core.haptics.rememberHaptics
import com.gregmking.refrain.core.motion.Motion
import com.gregmking.refrain.core.ui.AppIcons
import com.gregmking.refrain.core.ui.MediaRow
import com.gregmking.refrain.core.ui.count
import com.gregmking.refrain.core.ui.formatNumber
import com.gregmking.refrain.core.ui.runningTime
import com.gregmking.refrain.feature.detail.DetailScaffold
import com.gregmking.refrain.feature.detail.loadingItem
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.ListenPatterns
import com.gregmking.refrain.library.ListeningSummary
import com.gregmking.refrain.library.StatsPeriod
import com.gregmking.refrain.library.playedMinutes
import com.gregmking.refrain.library.db.TopSong
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields

/**
 * Your listening: minutes, top artists, songs and albums, and when you listen, for this week,
 * month or year or all time; and the yearly recaps.
 */
@Composable
fun StatsScreen(
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    onRecap: (Int) -> Unit,
    vm: StatsViewModel = hiltViewModel(),
) {
    val period by vm.period.collectAsStateWithLifecycle()
    val summary by vm.summary.collectAsStateWithLifecycle()
    val years by vm.recapYears.collectAsStateWithLifecycle()
    val covers by vm.covers.collectAsStateWithLifecycle()
    StatsContent(
        period, summary, years, covers, vm::smallArt, contentPadding,
        onSelect = vm::select, onPlay = vm::play, onBack = onBack, onArtist = onArtist, onAlbum = onAlbum, onRecap = onRecap,
    )
}

/** The stats page for [summary]; null while it loads. */
@Composable
internal fun StatsContent(
    period: StatsPeriod,
    summary: ListeningSummary?,
    years: List<Int>,
    covers: Covers,
    smallArt: (String?) -> File?,
    contentPadding: PaddingValues,
    onSelect: (StatsPeriod) -> Unit,
    onPlay: (TopSong) -> Unit,
    onBack: () -> Unit,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
    onRecap: (Int) -> Unit,
) {
    val haptics = rememberHaptics()

    DetailScaffold(onBack, contentPadding) {
        item(contentType = "header") {
            Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
                Text(
                    stringResource(R.string.your_listening),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.semantics { heading() },
                )
                // A single-select connected button group, as on an artist's album grid.
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                ) {
                    val options = listOf(
                        StatsPeriod.Week to R.string.stats_week,
                        StatsPeriod.Month to R.string.stats_month,
                        StatsPeriod.Year to R.string.stats_year,
                        StatsPeriod.AllTime to R.string.stats_all_time,
                    )
                    options.forEachIndexed { i, (p, label) ->
                        ToggleButton(
                            checked = period == p,
                            onCheckedChange = { if (period != p) { haptics.tick(); onSelect(p) } },
                            shapes = when (i) {
                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            },
                            interactionSource = remember { MutableInteractionSource() },
                            modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                        ) {
                            // Shrinks just enough to stay on one line at large text sizes, as in Settings.
                            Text(
                                stringResource(label),
                                maxLines = 1,
                                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = LocalTextStyle.current.fontSize),
                            )
                        }
                    }
                }
            }
        }
        years.forEach { year ->
            item(key = "recap-$year", contentType = "recap") { RecapCard(year) { onRecap(year) } }
        }
        val s = summary
        loadingItem(s == null)
        if (s == null) return@DetailScaffold
        item(key = "hero", contentType = "hero") {
            val fade = Motion.fade<Float>()
            AnimatedContent(s, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "stats-hero") { shown ->
                Hero(shown, showNewArtists = period != StatsPeriod.AllTime)
            }
        }
        if (s.isEmpty) return@DetailScaffold

        if (s.topArtists.isNotEmpty()) {
            item(key = "artists-title", contentType = "title") { StatsSectionTitle(stringResource(R.string.top_artists)) }
            itemsIndexed(s.topArtists, key = { _, a -> "artist-${a.name}" }, contentType = { _, _ -> "row" }) { i, a ->
                MediaRow(
                    title = a.name,
                    subtitle = count(R.plurals.play_count, a.plays),
                    index = i,
                    count = s.topArtists.size,
                    onClick = { a.artistId?.let(onArtist) },
                    art = smallArt(a.artKey),
                    circleArt = true,
                    artSize = 44.dp,
                    leading = { Rank(i) },
                    trailing = runningTime(a.ms),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        if (s.topSongs.isNotEmpty()) {
            item(key = "songs-title", contentType = "title") { StatsSectionTitle(stringResource(R.string.top_songs)) }
            itemsIndexed(s.topSongs, key = { _, t -> "song-${t.songId}" }, contentType = { _, _ -> "row" }) { i, t ->
                MediaRow(
                    title = t.title,
                    subtitle = listOfNotNull(t.artist, count(R.plurals.play_count, t.plays)).joinToString(" · "),
                    index = i,
                    count = s.topSongs.size,
                    onClick = { onPlay(t) },
                    art = covers[t.albumId],
                    artSize = 44.dp,
                    leading = { Rank(i) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        if (s.topAlbums.isNotEmpty()) {
            item(key = "albums-title", contentType = "title") { StatsSectionTitle(stringResource(R.string.top_albums)) }
            itemsIndexed(s.topAlbums, key = { i, a -> "album-$i-${a.albumId}" }, contentType = { _, _ -> "row" }) { i, a ->
                MediaRow(
                    title = a.title,
                    subtitle = listOfNotNull(a.artist, count(R.plurals.play_count, a.plays)).joinToString(" · "),
                    index = i,
                    count = s.topAlbums.size,
                    onClick = { a.albumId?.let(onAlbum) },
                    art = smallArt(a.artKey),
                    artSize = 44.dp,
                    leading = { Rank(i) },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        item(key = "when-title", contentType = "title") { StatsSectionTitle(stringResource(R.string.when_you_listen)) }
        item(key = "when", contentType = "patterns") { Patterns(s.patterns) }
    }
}

/** The headline: minutes listened, big, with plays, songs and artists under it. */
@Composable
private fun Hero(s: ListeningSummary, showNewArtists: Boolean) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(24.dp)) {
            if (s.isEmpty) {
                Text(stringResource(R.string.stats_empty), style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            val minutes = playedMinutes(s.totals.ms).toInt()
            Text(
                formatNumber(minutes),
                style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
            )
            Text(
                pluralStringResource(R.plurals.minutes_listened, minutes),
                style = MaterialTheme.typography.titleMedium,
            )
            FlowRow(
                Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Fact(count(R.plurals.play_count, s.totals.plays))
                Fact(count(R.plurals.song_count, s.totals.songs))
                Fact(count(R.plurals.artist_count, s.totals.artists))
                if (showNewArtists && s.newArtists > 0) Fact(count(R.plurals.new_artist_count, s.newArtists))
            }
            if (s.totals.estimated) {
                Text(
                    stringResource(R.string.stats_estimated),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/** One fact in the headline card, on a pill a step lighter than the card. */
@Composable
private fun Fact(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.6f), shape = RoundedCornerShape(50)) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** A year's recap, as a card that opens it. */
@Composable
private fun RecapCard(year: Int, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(MaterialShapes.Sunny.toShape())
                    .background(MaterialTheme.colorScheme.tertiary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(AppIcons.Recap), contentDescription = null, tint = MaterialTheme.colorScheme.onTertiary)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(stringResource(R.string.recap_title, year), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.recap_card_summary), style = MaterialTheme.typography.bodyMedium)
            }
            Icon(painterResource(AppIcons.ChevronRight), contentDescription = null)
        }
    }
}

/** When listening happens: by hour, by weekday, and the longest streak and busiest day. */
@Composable
private fun Patterns(p: ListenPatterns) {
    val context = LocalContext.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val peak = p.peakHour
            val locale = LocalLocale.current.platformLocale
            val peakText = peak?.let { stringResource(R.string.stats_peak_hour, hourLabel(context, it, locale)) }
            if (peakText != null) Text(peakText, style = MaterialTheme.typography.titleMedium)
            ListenBars(
                values = p.byHour,
                highlight = peak,
                labels = remember(context, locale) { hourAxis(context, locale) },
                description = peakText.orEmpty(),
            )
            Text(
                stringResource(R.string.stats_by_weekday),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            // In the order this phone's weeks run.
            val firstDay = WeekFields.of(locale).firstDayOfWeek
            val days = remember(firstDay) { List(7) { firstDay.plus(it.toLong()) } }
            val values = days.map { p.byWeekday[it.value - 1] }
            val axis = remember(locale) { weekdayAxis(locale) }
            ListenBars(
                values = values,
                highlight = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0 },
                labels = days.map { axis[it.value - 1] },
                description = stringResource(R.string.stats_by_weekday),
                height = 72.dp,
            )
            Row(Modifier.padding(top = 12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (p.longestStreak > 0) {
                        Text(
                            pluralStringResource(R.plurals.stats_longest_streak, p.longestStreak, formatNumber(p.longestStreak)),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    val busiest = p.busiestDay
                    if (busiest != null) {
                        val day = remember(busiest) {
                            busiest.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
                        }
                        Text(
                            stringResource(R.string.stats_busiest_day, day, runningTime(p.busiestDayMs)),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
    }
}

/** A ranked row's place, in a fixed-width column so titles line up. */
@Composable
internal fun Rank(index: Int) {
    Text(
        formatNumber(index + 1),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(20.dp),
    )
}

@Composable
private fun StatsSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 12.dp).semantics { heading() },
    )
}
