@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.gregmking.refrain.MainActivity
import com.gregmking.refrain.di.ApplicationScope
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.playback.loudness.AlbumTrack
import com.gregmking.refrain.playback.loudness.LoudnessAnalyzer
import com.gregmking.refrain.playback.loudness.LoudnessStore
import com.gregmking.refrain.playback.loudness.NormalizationProcessor
import com.gregmking.refrain.playback.loudness.ReplayGainReader
import com.gregmking.refrain.playback.widget.RefrainWidget
import com.gregmking.refrain.settings.LastSession
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.random.Random

/**
 * Owns the one ExoPlayer and its media session. Everything outside the app (media
 * controls, lock screen, Bluetooth and headset buttons, resumption from the shade) talks to
 * this session; the app's own UI does too, through [PlayerConnection].
 *
 * A library service rather than a plain session service only so the system can ask it for the
 * most recent song after a reboot; it offers no browsable tree.
 */
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {

    @Inject lateinit var queues: QueueBuilder
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var loudness: LoudnessStore
    @Inject lateinit var analyzer: LoudnessAnalyzer
    @Inject lateinit var replayGain: ReplayGainReader
    @Inject lateinit var queueStore: QueueStore
    @Inject lateinit var userData: UserDataRepository
    @Inject lateinit var car: CarLibrary
    @Inject @ApplicationScope lateinit var appScope: CoroutineScope

    private val scope = MainScope()
    /** The player the session uses. A crossfade swaps in a new one at the start of each fade. */
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null

    /** Shuffle to switch on once a resumed playlist has been set (see [onPlaybackResumption]). */
    private var pendingShuffle = false

    /** The saved shuffle order to put back with it, if the saved queue was restored whole. */
    private var pendingOrder: IntArray? = null

    /** Writes the queue to [queueStore] a moment after it changes; one write at a time. */
    private var savingQueue: Job? = null

    /**
     * Counts requests that replace the queue. Building a queue suspends, so a slower, older
     * request (restoring the last session at launch, or an earlier tap) checks this before
     * loading and gives way to anything newer.
     */
    private var queueGeneration = 0
    private val queueDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** Songs dropped in a row for being unplayable; past a few, the problem isn't the songs. */
    private var unplayableInARow = 0

    /** Measures upcoming songs while normalization is on. */
    private val measurer by lazy { UpcomingMeasurer(scope, loudness, analyzer, replayGain) }
    private val widgetDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** How long the current song has played, and whether that made it a listen yet. */
    private val listen = ListenCounter()

    /** The current listen's row in the history, once it counts. */
    private var listenRow: Deferred<Long>? = null

    /** When [listen] last took in playing time (elapsed realtime), or null while paused. */
    private var listenClock: Long? = null

    /** Duration of the song currently tracked in [listen], kept so transitions credit the outgoing song. */
    private var listenDuration = 0L

    /** Live liked song ids, for the media-card / Android Auto / widget heart button. */
    private var likedIds: Set<Long> = emptySet()

    private var sleepTimer = SleepTimer.OFF
    private var sleeping: Job? = null

    /** The sleep timer is fading the music out: no crossfade may start, or it would fade back in. */
    private var sleepFading = false

    /** See [whilePlaying]. */
    private var playingWork: Job? = null

    /** The session equalizers were told about, to close the same one. */
    private var announcedSession = C.AUDIO_SESSION_ID_UNSET

    /** True while applying a saved repeatMode from DataStore, so onRepeatModeChanged doesn't echo it back. */
    private var applyingRepeatFromSettings = false

    /** In-flight DataStore repeatMode writes from this service, so stale echoes can't revert rapid taps. */
    private var pendingRepeatWrites = 0

    private lateinit var crossfader: Crossfader

    override fun onCreate() {
        super.onCreate()
        player = newPlayer(main = true)
        player.addListener(listener)
        crossfader = Crossfader(
            initial = player,
            scope = scope,
            newPlayer = { newPlayer(main = false) },
            allowed = { loudness.albumInOrder == null && !sleepTimer.endOfSong && !sleepFading },
            handOver = ::handOver,
        )
        crossfader.start()
        scope.launch { settings.crossfadeSeconds.collect { crossfader.fadeMs = it * 1_000L } }

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .setAction(MainActivity.ACTION_OPEN_NOW_PLAYING)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, Callback())
            .setSessionActivity(open)
            .build()
        updateMediaButtons()
        announceAudioSession()

        scope.launch {
            settings.repeatMode.collect { mode ->
                if (pendingRepeatWrites > 0 || player.repeatMode == mode) return@collect
                applyingRepeatFromSettings = true
                try {
                    player.repeatMode = mode
                } finally {
                    applyingRepeatFromSettings = false
                }
            }
        }
        scope.launch {
            userData.likedIds.collect { ids ->
                val currentId = player.currentMediaItem?.mediaId?.toLongOrNull()
                val changed = currentId != null && (currentId in ids) != (currentId in likedIds)
                likedIds = ids
                if (changed) {
                    updateMediaButtons()
                    updateWidget()
                }
            }
        }
        scope.launch {
            loudness.load()
            settings.normalizeVolume.collect { on ->
                loudness.enabled = on
                measureUpcoming()
            }
        }

    }

    /**
     * Clock work that only matters while music plays, started and stopped with it: timing the
     * listen, and saving the position and the listen's length now and then.
     */
    private fun whilePlaying(playing: Boolean) {
        playingWork?.cancel()
        timeListen()
        listenClock = if (playing) SystemClock.elapsedRealtime() else null
        if (!playing) saveListen()
        playingWork = if (!playing) null else scope.launch {
            launch {
                while (true) {
                    delay(2_000)
                    timeListen()
                }
            }
            // Every 10 s, so a crash or reboot loses little.
            launch {
                while (true) {
                    delay(10_000)
                    if (player.isPlaying) save()
                    saveListen()
                }
            }
        }
    }

    /**
     * Adds the playing time since the last call to the song currently tracked in [listen], and
     * records the listen in the history the moment it counts (see [ListenCounter]).
     *
     * Pass [songChanged] = true when called from a transition callback where [player] has already
     * moved on to the incoming track, so the final elapsed slice still credits the outgoing song.
     */
    private fun timeListen(songChanged: Boolean = false) {
        val since = listenClock ?: return
        val now = SystemClock.elapsedRealtime()
        listenClock = now
        val elapsed = now - since
        if (!songChanged) {
            val currentId = player.currentMediaItem?.mediaId?.toLongOrNull()
            if (listen.songId == null && currentId != null) {
                newListen()
            } else if (listen.songId != currentId) {
                creditListen(elapsed, listenDuration)
                newListen()
                return
            }
            val d = currentDurationMs()
            if (d > 0) listenDuration = d
        }
        creditListen(elapsed, listenDuration)
    }

    private fun creditListen(elapsedMs: Long, durationMs: Long) {
        val id = listen.songId ?: return
        if (listen.add(elapsedMs, durationMs)) {
            val playedMs = listen.playedMs
            // The app's scope: the row must land even if the service stops right after.
            listenRow = appScope.async(Dispatchers.IO) { userData.recordPlay(id, playedMs) }
        }
    }

    private fun currentDurationMs(): Long {
        val d = player.duration
        if (d > 0 && d != C.TIME_UNSET) return d
        return player.currentMediaItem?.mediaMetadata?.durationMs?.takeIf { it > 0 } ?: 0L
    }

    /** Writes how long the current listen has played so far, if it counts. */
    private fun saveListen() {
        val row = listenRow ?: return
        val playedMs = listen.playedMs
        appScope.launch(Dispatchers.IO) { userData.extendPlay(row.await(), playedMs) }
    }

    /** The song changed, or the same one started again: finishes the last listen and starts timing anew. */
    private fun newListen() {
        saveListen()
        listenRow = null
        listen.begin(player.currentMediaItem?.mediaId?.toLongOrNull())
        listenDuration = currentDurationMs()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        // The last writes go to the app's scope, off the main thread: this service's scope is
        // cancelled below, which would drop them, and waiting for them here froze the UI.
        // Everything they need is read from the player now, before it's released.
        val last = snapshot()
        timeListen()
        saveListen()
        savingQueue?.cancel()
        val queue = player.queueSnapshot()
        val stoppedWidget = if (player.currentMediaItem != null) player.widgetState(playing = false, likedIds) else null
        val context = applicationContext
        appScope.launch(Dispatchers.IO) {
            last?.let { settings.setLastSession(it) }
            queue?.let(queueStore::save)
            if (stoppedWidget != null) RefrainWidget.updateAll(context, stoppedWidget)
            else RefrainWidget.markStopped(context)
        }
        if (announcedSession != C.AUDIO_SESSION_ID_UNSET) Equalizer.announce(this, announcedSession, open = false)
        crossfader.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun playContext(context: PlayContext, startSongId: Long?, shuffle: Boolean) {
        val generation = ++queueGeneration
        loudness.load()
        val queue = queues.build(context)
        if (queue.items.isEmpty() || generation != queueGeneration) return
        val start = when {
            startSongId != null -> queue.items.indexOfFirst { it.mediaId == startSongId.toString() }.coerceAtLeast(0)
            shuffle -> Random.nextInt(queue.items.size)
            else -> 0
        }
        pendingShuffle = false
        pendingOrder = null
        player.setMediaItems(queue.items, start, 0)
        player.playlistMetadata = queue.metadata
        if (shuffle && player.shuffleModeEnabled) player.reshuffle() else player.shuffleModeEnabled = shuffle
        player.prepare()
        player.play()
    }

    /**
     * A file opened from another app that isn't in the library: played on its own. It isn't
     * saved as the last session, since the permission to read it ends with the app that shared it.
     */
    private fun playFile(uri: Uri, title: String) {
        queueGeneration++
        pendingShuffle = false
        pendingOrder = null
        val item = MediaItem.Builder()
            .setMediaId(UriArgs.ID_PREFIX + uri)
            .setUri(uri)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsPlayable(true).setIsBrowsable(false).build())
            .build()
        player.shuffleModeEnabled = false
        player.setMediaItem(item)
        player.playlistMetadata = MediaMetadata.EMPTY
        player.prepare()
        player.play()
    }

    /** The last session, rebuilt; [apply] sets its label and queues its shuffle state. */
    private inner class Restored(
        val items: MediaSession.MediaItemsWithStartPosition,
        private val metadata: MediaMetadata,
        private val order: IntArray?,
        private val shuffle: Boolean,
    ) {
        fun apply(): MediaSession.MediaItemsWithStartPosition {
            player.playlistMetadata = metadata
            pendingOrder = order
            pendingShuffle = shuffle
            if (!shuffle && player.shuffleModeEnabled) player.shuffleModeEnabled = false
            return items
        }
    }

    /**
     * The saved session rebuilt as a playlist: the saved queue, edits and all, or failing that
     * the album or list it came from. Changes nothing until [Restored.apply], so a caller can
     * still drop it if something newer started meanwhile.
     */
    private suspend fun lastSession(): Restored? {
        // Saved gains first, so the song about to load plays at its normalized volume.
        loudness.load()
        val last = settings.lastSession.first() ?: return null
        val context = PlayContext.of(last.contextKind, last.contextId) ?: return null
        val saved = withContext(queueDispatcher) { queueStore.load() }
        val savedItems = saved?.let { queues.songs(it.songIds) }
        var rebuilt: MediaMetadata? = null
        val plan = RestorePlan.choose(last.songId, saved, savedItems) {
            queues.build(context).also { rebuilt = it.metadata }.items
        } ?: return null // the song was deleted or its folder turned off
        val metadata = if (plan.fromSavedQueue) queues.metadata(context) else rebuilt ?: queues.metadata(context)
        return Restored(MediaSession.MediaItemsWithStartPosition(plan.items, plan.index, last.positionMs), metadata, plan.order, last.shuffle)
    }

    private fun saveQueueSoon() {
        savingQueue?.cancel()
        savingQueue = scope.launch {
            delay(300)
            val queue = player.queueSnapshot() ?: return@launch
            withContext(queueDispatcher) { queueStore.save(queue) }
        }
    }

    /**
     * Adds songs after the current one ([next]) or at the end, in play order: shuffled, they're
     * appended to the list and placed in the shuffle order, so the songs around them keep theirs.
     * With nothing loaded they become the queue and start playing.
     */
    private suspend fun enqueue(items: List<MediaItem>, next: Boolean, context: PlayContext) {
        if (player.mediaItemCount == 0) {
            loudness.load()
            val metadata = queues.metadata(context)
            if (player.mediaItemCount == 0) {
                queueGeneration++
                pendingShuffle = false
                pendingOrder = null
                player.setMediaItems(items)
                player.playlistMetadata = metadata
                player.shuffleModeEnabled = false
                player.prepare()
                player.play()
                return
            }
        }
        player.addInPlayOrder(items, next)
    }

    /** A new shuffle order, or the saved one when a shuffled session is being restored. */
    private fun shuffleOrRestoreOrder() {
        val saved = pendingOrder
        pendingOrder = null
        player.shuffleOrRestore(saved)
    }

    /**
     * The player, or for [main] false the crossfade's next player, which loads the incoming song
     * before it takes over (see [handOver]): same normalization, but until then it leaves audio
     * focus and headphone unplugging to the main player.
     */
    private fun newPlayer(main: Boolean): ExoPlayer {
        // Normalization runs inside the audio sink, after its usual processors (see NormalizationProcessor).
        val normalizer = NormalizationProcessor(loudness)
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context).setAudioProcessorChain(NormalizationProcessor.chain(normalizer)).build()
        }
        return ExoPlayer.Builder(this, renderers)
            .setAudioAttributes(MUSIC, /* handleAudioFocus = */ main)
            .setHandleAudioBecomingNoisy(main) // pause when headphones disconnect
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    /**
     * A crossfade is starting: [incoming] holds the same queue, on the next song, and becomes the
     * player. [outgoing] keeps playing its last seconds, but no longer speaks for the session.
     */
    private fun handOver(incoming: ExoPlayer, outgoing: ExoPlayer) {
        timeListen(songChanged = true)
        outgoing.removeListener(listener)
        outgoing.setAudioAttributes(MUSIC, /* handleAudioFocus = */ false)
        outgoing.setHandleAudioBecomingNoisy(false)
        incoming.setAudioAttributes(MUSIC, /* handleAudioFocus = */ true)
        incoming.setHandleAudioBecomingNoisy(true)
        incoming.pauseAtEndOfMediaItems = sleepTimer.endOfSong
        player = incoming
        incoming.addListener(listener)
        session?.player = incoming
        announceAudioSession()
        // What a new song would otherwise trigger through onMediaItemTransition.
        updateAlbumInOrder()
        newListen()
        save()
        updateMediaButtons()
        // incoming.play() runs immediately after handOver returns: report playing = true so the widget doesn't flash paused.
        updateWidget(playing = true)
        measureUpcoming()
    }

    /**
     * An album playing unshuffled gets album gain; see [LoudnessStore.albumInOrder]. Returns
     * whether that album changed, so its songs can be measured.
     */
    private fun updateAlbumInOrder(): Boolean {
        val before = loudness.albumInOrder
        val id = player.playlistMetadata.extras?.takeIf {
            !player.shuffleModeEnabled && it.getString(PlaybackExtras.CONTEXT_KIND) == PlayContext.KIND_ALBUM
        }?.getLong(PlaybackExtras.CONTEXT_ID)
        val tracks = if (id == null) emptyList() else (0 until player.mediaItemCount).mapNotNull { i ->
            val item = player.getMediaItemAt(i)
            val extras = item.mediaMetadata.extras
            if (extras?.getLong(PlaybackExtras.ALBUM_ID) != id) return@mapNotNull null
            AlbumTrack(item.mediaId, extras.getLong(PlaybackExtras.FILE_SIZE).takeIf { it > 0 }, item.mediaMetadata.durationMs)
        }.distinctBy { it.mediaId }
        loudness.setAlbumInOrder(id, tracks)
        return id != before
    }

    private fun measureUpcoming() = measurer.measure(player)

    /** Starts the timer for [minutes], until the end of the song ([SleepArgs.END_OF_SONG]), or turns it off. */
    private fun setSleepTimer(minutes: Int) {
        sleeping?.cancel()
        sleeping = null
        player.pauseAtEndOfMediaItems = minutes == SleepArgs.END_OF_SONG
        sleepTimer = sleepTimer.next(minutes, System.currentTimeMillis())
        if (sleepTimer.endsAt > 0) {
            sleeping = scope.launch {
                // Checks the clock rather than trusting one long delay, which stops while the phone sleeps.
                while (true) {
                    val left = sleepTimer.endsAt - System.currentTimeMillis()
                    if (left <= 0) break
                    delay(left.coerceAtMost(30_000))
                }
                // Fade out over a few seconds rather than cut off mid-phrase.
                crossfader.cancel()
                val faded = player
                val volume = faded.volume
                sleepFading = true
                try {
                    if (faded.isPlaying) {
                        for (step in 1..FADE_STEPS) {
                            faded.volume = volume * (1f - step.toFloat() / FADE_STEPS)
                            delay(FADE_MS / FADE_STEPS)
                        }
                    }
                    faded.pause()
                } finally {
                    // Also when the timer is cancelled or changed mid-fade: never leave it near silent.
                    faded.volume = volume
                    sleepFading = false
                }
                sleeping = null
                sleepTimer = SleepTimer.OFF
                publishExtras()
            }
        }
        publishExtras()
    }

    private fun publishExtras() {
        session?.setSessionExtras(SessionExtras.bundle(sleepTimer, player.audioSessionId))
    }

    private fun announceAudioSession() {
        val id = player.audioSessionId
        if (id == announcedSession || id == C.AUDIO_SESSION_ID_UNSET) return
        if (announcedSession != C.AUDIO_SESSION_ID_UNSET) Equalizer.announce(this, announcedSession, open = false)
        Equalizer.announce(this, id, open = true)
        announcedSession = id
        publishExtras()
    }

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) = announceAudioSession()

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // "End of song" paused us: the timer is done.
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepTimer.endOfSong) setSleepTimer(SleepArgs.OFF)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            updateMediaButtons()
            updateWidget()
            if (applyingRepeatFromSettings) return
            pendingRepeatWrites++
            scope.launch {
                try {
                    settings.setRepeatMode(repeatMode)
                } finally {
                    pendingRepeatWrites--
                }
            }
        }

        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
            if (updateAlbumInOrder()) measureUpcoming()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (updateAlbumInOrder()) measureUpcoming()
            if (shuffleModeEnabled) shuffleOrRestoreOrder()
            updateMediaButtons()
            updateWidget()
            save()
            saveQueueSoon()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            updateAlbumInOrder()
            measureUpcoming()
            saveQueueSoon()
            if (pendingShuffle && !timeline.isEmpty) {
                pendingShuffle = false
                // Either way the order comes from shuffleOrRestoreOrder, which uses pendingOrder.
                if (player.shuffleModeEnabled) shuffleOrRestoreOrder() else player.shuffleModeEnabled = true
            }
        }

        /**
         * A song that can't be played (deleted while queued, moved, corrupt): drop it from the
         * queue and carry on with the next one instead of stopping the music.
         */
        override fun onPlayerError(error: PlaybackException) {
            // Only a problem with the song itself drops it. Anything else (the audio output, the
            // system) would fail the same way for every song and empty the queue one by one, so
            // playback just stops where it is and Play tries again. The same goes for a long run
            // of unplayable songs, such as storage that went away.
            if (!error.isTheSong() || ++unplayableInARow > MAX_UNPLAYABLE_IN_A_ROW) {
                Log.w(TAG, "Playback stopped", error)
                unplayableInARow = 0
                return
            }
            Log.w(TAG, "Skipping an unplayable song", error)
            if (player.mediaItemCount <= 1) {
                player.stop()
                player.clearMediaItems()
                return
            }
            val failed = player.currentMediaItemIndex
            val next = player.nextMediaItemIndex
            val keepPlaying = player.playWhenReady
            player.removeMediaItem(failed)
            val target = QueueOrder.nextIndexAfterRemoving(failed, next)
            if (target == null) {
                player.stop()
                return
            }
            player.seekTo(target, 0)
            player.prepare()
            player.playWhenReady = keepPlaying
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // A new song, or the same one again (repeat one): finish crediting the outgoing song first.
            timeListen(songChanged = true)
            newListen()
            save()
            updateMediaButtons()
            updateWidget()
            measureUpcoming()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            // While paused nothing else saves it, and the app can be closed before Play is pressed.
            if (reason == Player.DISCONTINUITY_REASON_SEEK) save()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) unplayableInARow = 0 else save()
            whilePlaying(isPlaying)
            updateWidget()
        }
    }

    private fun save() {
        val last = snapshot() ?: return
        scope.launch { settings.setLastSession(last) }
    }

    /** Where playback is now, or null with nothing loaded. */
    private fun snapshot(): LastSession? {
        val item = player.currentMediaItem ?: return null
        val songId = item.mediaId.toLongOrNull() ?: return null
        val extras = player.playlistMetadata.extras ?: return null
        val kind = extras.getString(PlaybackExtras.CONTEXT_KIND) ?: return null
        return LastSession(
            contextKind = kind,
            contextId = extras.getLong(PlaybackExtras.CONTEXT_ID),
            songId = songId,
            positionMs = player.currentPosition,
            shuffle = player.shuffleModeEnabled,
        )
    }

    private fun updateMediaButtons() {
        session?.setMediaButtonPreferences(player.mediaButtons(this, likedIds))
    }

    /** Pushes the current track, play state and liked state to any pinned home-screen widgets. */
    private fun updateWidget(playing: Boolean = player.isPlaying) {
        if (player.currentMediaItem == null) return
        val state = player.widgetState(playing, likedIds)
        scope.launch(widgetDispatcher) { RefrainWidget.updateAll(this@PlaybackService, state) }
    }

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            connectionResult(this@PlaybackService, session, controller)

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> = when (customCommand.customAction) {
            Commands.PLAY_CONTEXT -> scope.future {
                val context = PlayArgs.context(args) ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                playContext(context, PlayArgs.start(args), PlayArgs.shuffle(args))
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
            Commands.PLAY_URI -> {
                val uri = UriArgs.uri(args)
                if (uri == null) {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                } else {
                    playFile(uri, UriArgs.title(args))
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            // The app opened with nothing loaded: show the last session, paused.
            Commands.RESTORE -> scope.future {
                val generation = queueGeneration
                if (player.mediaItemCount == 0) {
                    val last = lastSession()
                    // A song tapped while this loaded wins: the old session mustn't replace it.
                    if (last != null && generation == queueGeneration && player.mediaItemCount == 0) {
                        val restored = last.apply()
                        player.setMediaItems(restored.mediaItems, restored.startIndex, restored.startPositionMs)
                        player.prepare()
                    }
                }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
            Commands.TOGGLE_LIKE -> scope.future {
                val songId = player.currentMediaItem?.mediaId?.toLongOrNull()
                    ?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                userData.setLiked(songId, songId !in likedIds)
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
            Commands.TOGGLE_SHUFFLE -> {
                player.shuffleModeEnabled = !player.shuffleModeEnabled
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            Commands.CLEAR_UP_NEXT -> {
                player.clearUpNext()
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            Commands.TOGGLE_PLAY_PAUSE -> scope.future {
                // Play also after the queue has ended or stopped on an error, where the widget shows Play.
                if (!Util.shouldShowPlayButton(player)) {
                    player.pause()
                } else if (player.mediaItemCount > 0) {
                    Util.handlePlayButtonAction(player)
                    // Hold the widget's controller briefly on cold start until Media3 promotes to foreground.
                    delay(WIDGET_PROMOTE_DELAY_MS)
                }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
            Commands.SKIP_NEXT -> {
                player.seekToNext()
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            Commands.SKIP_PREVIOUS -> {
                player.seekToPrevious()
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            Commands.ENQUEUE -> scope.future {
                val kind = EnqueueArgs.kind(args)
                val id = EnqueueArgs.id(args)
                val context = if (kind == EnqueueArgs.KIND_SONG) PlayContext.AllSongs else PlayContext.of(kind, id)
                val items = when {
                    kind == EnqueueArgs.KIND_SONG -> queues.songs(listOf(id))
                    context != null -> queues.build(context).items
                    else -> emptyList()
                }
                if (items.isEmpty() || context == null) return@future SessionResult(SessionError.ERROR_BAD_VALUE)
                enqueue(items, EnqueueArgs.next(args), context)
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
            Commands.MOVE_IN_QUEUE -> {
                val moved = player.moveInPlayOrder(args.getInt(QueueArgs.FROM, -1), args.getInt(QueueArgs.TO, -1))
                Futures.immediateFuture(SessionResult(if (moved) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE))
            }
            Commands.SET_SLEEP_TIMER -> {
                setSleepTimer(SleepArgs.minutes(args))
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            Commands.CYCLE_REPEAT -> {
                player.repeatMode = when (player.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            else -> super.onCustomCommand(session, controller, customCommand, args)
        }

        /** Play from the shade, a headset button or the app after a restart: rebuild the last session. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            if (!isForPlayback) {
                return@future lastSession()?.items ?: error("Nothing to resume")
            }
            val generation = ++queueGeneration
            val restored = lastSession() ?: error("Nothing to resume")
            if (generation != queueGeneration) error("Superseded by newer playback")
            restored.apply()
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (!browser.mayUseLibrary(this@PlaybackService)) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
            val id = if (params?.isRecent == true) RECENT_ROOT else ROOT
            val root = MediaItem.Builder()
                .setMediaId(id)
                .setMediaMetadata(MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build())
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        /** The system's "recent" root holds just the last song, for the resume card in the shade. */
        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            if (!browser.mayUseLibrary(this@PlaybackService)) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            val items = if (parentId == RECENT_ROOT) {
                player.currentMediaItem?.let { listOf(it) } ?: run {
                    settings.lastSession.first()?.let { queues.songs(listOf(it.songId)) }.orEmpty()
                }
            } else car.children(parentId, page, pageSize)
            val shown = if (browser.isCar(this@PlaybackService)) items.map(car::forCar) else items
            LibraryResult.ofItemList(ImmutableList.copyOf(shown), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            if (!browser.mayUseLibrary(this@PlaybackService)) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            car.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        /**
         * Something picked in Auto, or asked for by voice ("play Cloudkicker on Refrain"): play it
         * the way the app would, as the whole album or list from that song. The app sends media
         * items only for a voice request made on the phone (MainActivity hands it over), and other
         * apps aren't allowed to, so ids and queries are all this has to handle.
         */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            // Other apps keep the standard controls (play, pause, skip), but may not load songs.
            if (!controller.mayUseLibrary(this@PlaybackService)) throw SecurityException("Not allowed to set the queue")
            val generation = ++queueGeneration
            loudness.load()
            val request = mediaItems.singleOrNull() ?: error("One item at a time")
            val query = request.requestMetadata.searchQuery.orEmpty()
            val extras = request.requestMetadata.extras
            val play = when {
                request.mediaId.isNotEmpty() -> CarIds.play(request.mediaId)
                query.isBlank() && !CarLibrary.hasVoiceExtras(extras) -> null
                else -> car.search(query, extras)
            }
            if (play == null) {
                // "Play music on Refrain" with nothing named, or nothing found: pick up where you left off.
                val restored = lastSession() ?: error("Nothing to play")
                if (generation != queueGeneration) error("Superseded by newer playback")
                return@future restored.apply()
            }
            val queue = queues.build(play.context)
            if (queue.items.isEmpty()) error("Nothing to play")
            if (generation != queueGeneration) error("Superseded by newer playback")
            val start = when {
                play.startSongId != null -> queue.items.indexOfFirst { it.mediaId == play.startSongId.toString() }.coerceAtLeast(0)
                play.shuffle -> Random.nextInt(queue.items.size)
                else -> 0
            }
            player.playlistMetadata = queue.metadata
            // Shuffle starts once the new playlist is in, so the whole list plays (see onTimelineChanged).
            player.shuffleModeEnabled = false
            pendingOrder = null
            pendingShuffle = play.shuffle
            MediaSession.MediaItemsWithStartPosition(queue.items, start, 0)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = scope.future {
            if (!controller.mayUseLibrary(this@PlaybackService)) throw SecurityException("Not allowed to add songs")
            mediaItems.mapNotNull { CarIds.song(it.mediaId)?.first }.let { queues.songs(it) }.toMutableList()
        }
    }

    private companion object {
        const val ROOT = "root"
        const val RECENT_ROOT = "recent"
        const val MAX_UNPLAYABLE_IN_A_ROW = 5
        const val FADE_STEPS = 30
        const val FADE_MS = 4_000L
        const val WIDGET_PROMOTE_DELAY_MS = 300L
        val MUSIC: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
    }
}

private const val TAG = "PlaybackService"
