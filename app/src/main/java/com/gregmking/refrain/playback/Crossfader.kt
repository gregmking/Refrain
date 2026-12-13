@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crossfades between songs. A player can only play one song at a time, so near the end of a
 * song a second, short-lived player starts the next one quietly underneath, and the two are
 * faded against each other (equal power, so the overall level holds steady). When the first song
 * ends, the main player jumps to where the second has got to, and after a brief overlap to hide
 * the join, the second player is let go. The main player stays the one the app, the
 * notification and Auto see throughout.
 *
 * Only a song ending by itself crossfades. Pausing, seeking, skipping or changing the queue
 * during a fade calls it off, and the main player carries on alone at full volume.
 */
class Crossfader(
    private val main: ExoPlayer,
    private val scope: CoroutineScope,
    /** A quiet player for the incoming song: no audio focus, same normalization. */
    private val newPlayer: () -> ExoPlayer,
    /** False while crossfading would be wrong: an album in order, or a sleep timer due at song end. */
    private val allowed: () -> Boolean,
) {
    private enum class State { Idle, Ready, Fading, HandingOver }

    /** Length of the fade; 0 turns crossfading off. */
    var fadeMs = 0L
        set(value) {
            field = value
            if (value == 0L) cancel()
        }

    private var state = State.Idle
    private var helper: ExoPlayer? = null
    private var nextIndex = C.INDEX_UNSET
    private var nextId: String? = null
    private var fadeStart = 0L
    private var fadeLength = 0L
    private var seekAt = 0L
    private var resynced = false
    private var joinStart = 0L
    private var loop: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            when {
                state == State.Fading && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    main.currentMediaItemIndex == nextIndex -> handOver()
                state != State.Idle -> cancel()
            }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK && (state == State.Ready || state == State.Fading)) cancel()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) cancel()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if ((state == State.Ready || state == State.Fading) && !nextIsUnchanged()) cancel()
        }
    }

    fun start() {
        main.addListener(listener)
        loop = scope.launch {
            while (isActive) {
                delay(if (state == State.Fading || state == State.HandingOver) FRAME_MS else TICK_MS)
                tick()
            }
        }
    }

    fun release() {
        cancel()
        loop?.cancel()
        main.removeListener(listener)
    }

    /** Stops any fade and puts the main player back at full volume. */
    fun cancel() {
        helper?.release()
        helper = null
        state = State.Idle
        nextIndex = C.INDEX_UNSET
        nextId = null
        main.volume = 1f
    }

    private fun tick() {
        when (state) {
            State.Idle -> if (canFade() && remaining() <= fadeMs + PREPARE_AHEAD_MS) prepare()
            State.Ready -> when {
                !canFade() || !nextIsUnchanged() -> cancel()
                remaining() <= fadeMs -> startFade()
            }
            State.Fading -> fade()
            State.HandingOver -> join()
        }
    }

    private fun canFade(): Boolean {
        if (fadeMs <= 0 || !main.isPlaying || !allowed()) return false
        if (main.repeatMode == Player.REPEAT_MODE_ONE || main.nextMediaItemIndex == C.INDEX_UNSET) return false
        val duration = main.duration
        // A song much shorter than the fade would be mostly fade.
        return duration != C.TIME_UNSET && duration >= fadeMs * 3
    }

    private fun remaining() = main.duration - main.currentPosition

    private fun nextIsUnchanged(): Boolean {
        val index = main.nextMediaItemIndex
        return index == nextIndex && index != C.INDEX_UNSET && main.getMediaItemAt(index).mediaId == nextId
    }

    /** Loads the next song a few seconds early, paused and silent, so it starts on time. */
    private fun prepare() {
        val index = main.nextMediaItemIndex
        val item = main.getMediaItemAt(index)
        val player = newPlayer()
        if (main.audioSessionId != C.AUDIO_SESSION_ID_UNSET) player.setAudioSessionId(main.audioSessionId) // keeps the equalizer on it
        player.volume = 0f
        player.setMediaItem(item)
        player.prepare()
        helper = player
        nextIndex = index
        nextId = item.mediaId
        state = State.Ready
    }

    private fun startFade() {
        fadeStart = SystemClock.elapsedRealtime()
        fadeLength = remaining().coerceAtLeast(MIN_FADE_MS)
        helper?.play()
        state = State.Fading
    }

    private fun fade() {
        val t = ((SystemClock.elapsedRealtime() - fadeStart).toFloat() / fadeLength).coerceIn(0f, 1f)
        main.volume = cos(t * PI / 2).toFloat()
        helper?.volume = sin(t * PI / 2).toFloat()
    }

    /** The first song has ended: send the main player to where the second has got to. */
    private fun handOver() {
        val player = helper ?: return cancel()
        main.volume = 0f
        player.volume = 1f
        state = State.HandingOver
        seekAt = SystemClock.elapsedRealtime()
        resynced = false
        joinStart = 0L
        main.seekTo(player.currentPosition + SEEK_LEAD_MS)
    }

    /**
     * Once the main player is playing again, line it up with the second (one more seek if the
     * first landed off), then overlap the two for a moment and let the second go.
     */
    private fun join() {
        val player = helper ?: return cancel()
        val now = SystemClock.elapsedRealtime()
        if (now - seekAt > HANDOVER_TIMEOUT_MS) return cancel()
        if (joinStart == 0L) {
            if (!main.isPlaying || main.playbackState != Player.STATE_READY) return
            val drift = player.currentPosition - main.currentPosition
            if (abs(drift) > MAX_DRIFT_MS && !resynced) {
                resynced = true
                val took = now - seekAt
                seekAt = now
                main.seekTo(player.currentPosition + took)
                return
            }
            joinStart = now
        }
        val t = ((now - joinStart).toFloat() / JOIN_MS).coerceIn(0f, 1f)
        main.volume = sin(t * PI / 2).toFloat()
        player.volume = cos(t * PI / 2).toFloat()
        if (t >= 1f) cancel()
    }

    private companion object {
        const val TICK_MS = 200L
        const val FRAME_MS = 20L
        const val PREPARE_AHEAD_MS = 3_000L
        const val MIN_FADE_MS = 500L
        /** Rough time a seek in a local file takes, so the main player lands level with the second. */
        const val SEEK_LEAD_MS = 60L
        const val MAX_DRIFT_MS = 40L
        const val JOIN_MS = 80L
        const val HANDOVER_TIMEOUT_MS = 2_000L
    }
}
