@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.gregmking.refrain.playback.loudness.LoudnessAnalyzer
import com.gregmking.refrain.playback.loudness.LoudnessStore
import com.gregmking.refrain.playback.loudness.ReplayGainReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * With normalization on, reads ReplayGain tags for songs not yet looked at, and measures
 * the ones without tags: the current one first, then the next [MEASURE_AHEAD] in the order
 * they'll play (PlaybackService runs it again at every song change, so that's always enough).
 * Each takes about a second and is remembered, so a library is measured once, a little at a
 * time, as it's listened to. Songs already known cost nothing: their size comes with the queue.
 */
internal class UpcomingMeasurer(
    private val scope: CoroutineScope,
    private val loudness: LoudnessStore,
    private val analyzer: LoudnessAnalyzer,
    private val replayGain: ReplayGainReader,
) {
    /** One song at a time, in the background. */
    private var measuring: Job? = null
    private val dispatcher = Dispatchers.IO.limitedParallelism(1)

    /**
     * Files whose tags couldn't be read this session, by id and size. Not tried again until the
     * app restarts, rather than at every song change. (Songs that couldn't be measured are kept
     * by [LoudnessStore], which leaves them out of an album's loudness.)
     */
    private val unreadable = ConcurrentHashMap.newKeySet<String>()

    /** Starts over from [player]'s current song, dropping whatever was being measured. */
    fun measure(player: Player) {
        measuring?.cancel()
        if (!loudness.enabled || player.currentTimeline.isEmpty) return
        val timeline = player.currentTimeline
        val window = Timeline.Window()
        val order = ArrayList<MediaItem>()
        var index = player.currentMediaItemIndex
        while (index != C.INDEX_UNSET && order.size < minOf(timeline.windowCount, MEASURE_AHEAD + 1)) {
            order += timeline.getWindow(index, window).mediaItem
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        }
        // Album gain needs every song of the album, wherever playing it started.
        loudness.albumInOrder?.let { album ->
            val queued = order.mapTo(HashSet()) { it.mediaId }
            for (i in 0 until timeline.windowCount) {
                val item = timeline.getWindow(i, window).mediaItem
                if (item.mediaMetadata.extras?.getLong(PlaybackExtras.ALBUM_ID) == album && queued.add(item.mediaId)) order += item
            }
        }
        measuring = scope.launch(dispatcher) { order.forEach { measureOne(it) } }
    }

    private suspend fun measureOne(item: MediaItem) {
        val uri = item.localConfiguration?.uri ?: return
        // The same size the player looks gains up by (see NormalizationProcessor).
        val size = item.mediaMetadata.extras?.getLong(PlaybackExtras.FILE_SIZE)?.takeIf { it > 0 }
            ?: analyzer.fileSize(uri) ?: return
        val key = "${item.mediaId}@$size"
        if (loudness.needsTags(item.mediaId, size) && key !in unreadable) {
            val rg = replayGain.read(uri)
            if (rg == null) {
                unreadable += key
            } else {
                loudness.putTags(item.mediaId, size, rg)
                if (!rg.isEmpty) Log.i(TAG, "Song ${item.mediaId}: ReplayGain $rg")
            }
        }
        if (loudness.hasTagGain(item.mediaId, size) || !loudness.needs(item.mediaId, size)) return
        val started = SystemClock.elapsedRealtime()
        val measured = analyzer.measure(uri)
        if (measured == null) {
            // Silent or very short, unreadable, or a decoder that stalled.
            loudness.putUnmeasurable(item.mediaId, size)
            return
        }
        loudness.put(item.mediaId, size, measured)
        Log.i(
            TAG,
            "Song ${item.mediaId}: %.1f LUFS, peak %.1f dBFS, gain %+.1f dB (%d ms)".format(
                measured.lufs, measured.peakDb, measured.gainDb, SystemClock.elapsedRealtime() - started,
            ),
        )
    }

    private companion object {
        const val MEASURE_AHEAD = 25
        const val TAG = "Loudness"
    }
}
