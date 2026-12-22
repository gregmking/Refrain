@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Crossfades between songs. A player can only play one song at a time, so a few seconds before
 * a song ends a second player loads the next one, paused and silent. When the fade begins that
 * second player is given the rest of the queue around its song and *becomes* the main player:
 * the session, the notification, Auto and the app all move to it, and it plays the incoming song
 * from the start, getting louder. The old player is left to finish its song alone, getting
 * quieter (equal power, so the overall level holds steady), and is let go when the fade ends.
 *
 * Nothing is ever seeked or lined up between the two players, so there is no join to hear: each
 * song is played start to finish by one player.
 *
 * Only a song ending by itself crossfades. Pausing, seeking or skipping during a fade calls it
 * off: the outgoing song stops and the new one carries on alone at full volume.
 */
class Crossfader(
    initial: ExoPlayer,
    private val scope: CoroutineScope,
    /** A quiet player for the incoming song: no audio focus, same normalization. */
    private val newPlayer: () -> ExoPlayer,
    /** False while crossfading would be wrong: an album in order, or a sleep timer due at song end. */
    private val allowed: () -> Boolean,
    /**
     * Called as a fade begins, once [incoming] holds the whole queue: point the session, the
     * service's listeners and audio focus at it. [outgoing] plays out its last seconds, then is released.
     */
    private val handOver: (incoming: ExoPlayer, outgoing: ExoPlayer) -> Unit,
    /** Milliseconds since boot; tests pass their own clock. */
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    internal enum class State { Idle, Ready, Fading }

    /** The player the session uses: the incoming one from the moment a fade begins. */
    var main: ExoPlayer = initial
        private set

    /** Length of the fade; 0 turns crossfading off. */
    var fadeMs = 0L
        set(value) {
            field = value
            skippedShort = null
            if (value == 0L) cancel()
            rewait()
        }

    internal var state = State.Idle
        private set

    /** Ready: the incoming song, loaded and paused. Fading: the outgoing song, playing out. */
    private var other: ExoPlayer? = null
    private var nextIndex = C.INDEX_UNSET
    private var nextId: String? = null
    /** A next (index, mediaId) already found too short for the current [fadeMs], so we don't re-prepare it every tick. */
    private var skippedShort: Pair<Int, String>? = null
    private var fadeStart = 0L
    private var fadeLength = 0L
    private var loop: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            skippedShort = null
            if (state != State.Idle) cancel()
            rewait()
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK && state != State.Idle) cancel()
            rewait()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) cancel()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = updateLoop()

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) skippedShort = null
            // Once fading, the incoming song is already the current one: queue edits don't touch it.
            if (state == State.Ready && !nextIsUnchanged()) cancel()
            rewait() // the song's length may have become known, or changed
        }
    }

    private var released = false

    fun start() {
        main.addListener(listener)
        updateLoop()
    }

    fun release() {
        released = true
        skippedShort = null
        cancel()
        loop?.cancel()
        main.removeListener(listener)
    }

    /**
     * Watches the clock only while there's something to watch for: music playing with crossfade
     * on, or a fade under way. Paused or with crossfade off it costs nothing.
     */
    private fun updateLoop() {
        val wanted = !released && fadeMs > 0 && (main.isPlaying || state != State.Idle)
        if (!wanted) {
            loop?.cancel()
            loop = null
        } else if (loop?.isActive != true) {
            loop = scope.launch {
                while (isActive) {
                    delay(nextTickMs())
                    tick()
                }
            }
        }
    }

    /**
     * Every frame while fading, and every [TICK_MS] near the end of a song. Earlier in the song
     * there's nothing to do until the next one needs loading, so the loop sleeps until shortly
     * before then (a seek, a new song, a new length or a new fade length works the wait out again:
     * see [rewait]).
     */
    @VisibleForTesting
    internal fun nextTickMs(): Long = when (state) {
        State.Fading -> FRAME_MS
        State.Ready -> TICK_MS
        // A length not known yet (TIME_UNSET) would overflow the subtraction: keep checking until it is.
        State.Idle -> if (main.duration == C.TIME_UNSET) TICK_MS
            else (remaining() - fadeMs - PREPARE_AHEAD_MS).coerceIn(TICK_MS, MAX_WAIT_MS)
    }

    /**
     * The position, the song's length or the fade length changed: a wait under way may now end
     * too late, so start it again.
     */
    private fun rewait() {
        if (state != State.Idle) return updateLoop()
        loop?.cancel()
        loop = null
        updateLoop()
    }

    /**
     * Stops any fade, dropping the outgoing song. A fade under way also puts the main player back
     * at full volume; otherwise its volume is left alone (the sleep timer may be fading it).
     */
    fun cancel() {
        val wasFading = state == State.Fading
        other?.release()
        other = null
        state = State.Idle
        nextIndex = C.INDEX_UNSET
        nextId = null
        if (wasFading) main.volume = 1f
        updateLoop()
    }

    /** One step of the clock loop; tests call it directly. */
    @VisibleForTesting
    internal fun tick() {
        when (state) {
            State.Idle -> if (canFade() && remaining() <= fadeMs + PREPARE_AHEAD_MS) prepare()
            State.Ready -> when {
                !canFade() || !nextIsUnchanged() -> cancel()
                remaining() <= fadeMs -> startFade()
            }
            State.Fading -> fade()
        }
    }

    private fun canFade(): Boolean {
        if (fadeMs <= 0 || !main.isPlaying || !allowed()) return false
        val idx = main.nextMediaItemIndex
        if (main.repeatMode == Player.REPEAT_MODE_ONE || idx == C.INDEX_UNSET) return false
        val next = main.getMediaItemAt(idx)
        if (skippedShort == (idx to next.mediaId)) return false
        val nextDuration = next.mediaMetadata.durationMs
        if (nextDuration != null && nextDuration > 0 && nextDuration < fadeMs * 3) return false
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
        other = player
        nextIndex = index
        nextId = item.mediaId
        state = State.Ready
    }

    /**
     * Gives the incoming player the whole queue, in the same order and modes, with its song as
     * the current one, and makes it the main player. Adding songs around the one it holds
     * doesn't interrupt it, so it starts from the very beginning.
     */
    private fun startFade() {
        val incoming = other ?: return cancel()
        if (incoming.playbackState != Player.STATE_READY) return // not loaded yet: start a moment late rather than stall
        val incomingDuration = incoming.duration
        if (incomingDuration != C.TIME_UNSET && incomingDuration < fadeMs * 3) {
            nextId?.let { skippedShort = nextIndex to it }
            return cancel()
        }
        val outgoing = main
        val count = outgoing.mediaItemCount
        val items = List(count) { outgoing.getMediaItemAt(it) }
        incoming.addMediaItems(0, items.subList(0, nextIndex))
        incoming.addMediaItems(items.subList(nextIndex + 1, count))
        incoming.playlistMetadata = outgoing.playlistMetadata
        incoming.repeatMode = outgoing.repeatMode
        if (outgoing.shuffleModeEnabled) {
            incoming.setShuffleOrder(DefaultShuffleOrder(outgoing.playOrder().toIntArray(), Random.nextLong()))
            incoming.shuffleModeEnabled = true
        }

        fadeLength = remaining().coerceAtLeast(MIN_FADE_MS)
        fadeStart = now()
        outgoing.removeListener(listener)
        outgoing.pauseAtEndOfMediaItems = true // its song ends the fade; it must never go on to the next
        main = incoming
        other = outgoing
        nextIndex = C.INDEX_UNSET
        nextId = null
        handOver(incoming, outgoing)
        incoming.addListener(listener)
        state = State.Fading
        incoming.play()
    }

    private fun fade() {
        val t = ((now() - fadeStart).toFloat() / fadeLength).coerceIn(0f, 1f)
        main.volume = sin(t * PI / 2).toFloat()
        other?.volume = cos(t * PI / 2).toFloat()
        if (t >= 1f) cancel() // the outgoing song is over (or all but silent): let its player go
    }

    private companion object {
        const val TICK_MS = 200L
        const val MAX_WAIT_MS = 10_000L
        const val FRAME_MS = 20L
        const val PREPARE_AHEAD_MS = 3_000L
        const val MIN_FADE_MS = 500L
    }
}
