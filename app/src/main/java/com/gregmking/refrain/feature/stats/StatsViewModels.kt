package com.gregmking.refrain.feature.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gregmking.refrain.library.Covers
import com.gregmking.refrain.library.LibraryRepository
import com.gregmking.refrain.library.ListeningStats
import com.gregmking.refrain.library.ListeningSummary
import com.gregmking.refrain.library.StatsPeriod
import com.gregmking.refrain.library.StatsRange
import com.gregmking.refrain.library.db.TopSong
import com.gregmking.refrain.playback.PlayContext
import com.gregmking.refrain.playback.PlayerConnection
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import java.io.File
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

/**
 * The years with a recap, newest first: every year with a listen, the current one only from
 * December, once most of it has been heard.
 */
internal fun recapYears(firstPlay: Long?, today: LocalDate, zone: ZoneId): List<Int> {
    if (firstPlay == null) return emptyList()
    val first = java.time.Instant.ofEpochMilli(firstPlay).atZone(zone).year
    val last = if (today.month == Month.DECEMBER) today.year else today.year - 1
    return (last downTo first).toList()
}

/** Plays a top song from its album, if it's still in the library. */
private fun PlayerConnection.playTop(song: TopSong) {
    val albumId = song.albumId ?: return
    play(PlayContext.Album(albumId), startSongId = song.songId)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(
    private val stats: ListeningStats,
    private val library: LibraryRepository,
    private val playback: PlayerConnection,
    private val saved: SavedStateHandle,
) : ViewModel() {
    val period: StateFlow<StatsPeriod> = saved.getStateFlow(PERIOD, StatsPeriod.Week)

    fun select(period: StatsPeriod) { saved[PERIOD] = period }

    /** The selected period's stats; keeps showing the last while the next loads. Null at first. */
    val summary: StateFlow<ListeningSummary?> = combine(period, stats.changes) { p, _ -> p }
        .mapLatest { p ->
            val zone = ZoneId.systemDefault()
            stats.summary(StatsRange.of(p, ZonedDateTime.now(zone), WeekFields.of(Locale.getDefault()).firstDayOfWeek), zone)
        }
        .state(null)

    val recapYears: StateFlow<List<Int>> = stats.firstPlay
        .map { recapYears(it, LocalDate.now(), ZoneId.systemDefault()) }
        .state(emptyList())

    fun play(song: TopSong) = playback.playTop(song)

    val covers: StateFlow<Covers> = library.covers
    fun smallArt(key: String?): File? = library.smallArt(key)

    private fun <T> Flow<T>.state(initial: T) = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private companion object {
        const val PERIOD = "period"
    }
}

/** Playlists › Your listening: minutes this week, or that the year's recap is out. */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ListeningRowViewModel @Inject constructor(stats: ListeningStats) : ViewModel() {
    sealed interface Line {
        data class Minutes(val minutes: Long) : Line
        data class RecapReady(val year: Int) : Line
        data object Nothing : Line
    }

    val line: StateFlow<Line?> = combine(stats.changes, stats.firstPlay) { _, first -> first }
        .mapLatest { first ->
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val years = recapYears(first, today, zone)
            when {
                first == null -> Line.Nothing
                // Through the first week of January, the year just ended still leads.
                years.isNotEmpty() && (today.month == Month.DECEMBER || today.dayOfYear <= 7) -> Line.RecapReady(years.first())
                else -> {
                    val range = StatsRange.of(StatsPeriod.Week, ZonedDateTime.now(zone), WeekFields.of(Locale.getDefault()).firstDayOfWeek)
                    Line.Minutes(stats.minutes(range))
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = RecapViewModel.Factory::class)
class RecapViewModel @AssistedInject constructor(
    @Assisted val year: Int,
    stats: ListeningStats,
    private val library: LibraryRepository,
    private val playback: PlayerConnection,
) : ViewModel() {
    /** The year's stats; null until loaded. */
    val summary: StateFlow<ListeningSummary?> = stats.changes
        .mapLatest {
            val zone = ZoneId.systemDefault()
            stats.summary(StatsRange.year(year, zone), zone)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun play(song: TopSong) = playback.playTop(song)

    val covers: StateFlow<Covers> = library.covers
    fun largeArt(key: String?): File? = library.largeArt(key)
    fun smallArt(key: String?): File? = library.smallArt(key)

    @AssistedFactory interface Factory { fun create(year: Int): RecapViewModel }
}
