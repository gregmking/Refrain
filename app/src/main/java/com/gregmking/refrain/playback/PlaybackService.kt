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
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.CommandButton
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
import com.gregmking.refrain.R
import com.gregmking.refrain.di.ApplicationScope
import com.gregmking.refrain.library.UserDataRepository
import com.gregmking.refrain.playback.loudness.AlbumTrack
import com.gregmking.refrain.playback.loudness.LoudnessAnalyzer
import com.gregmking.refrain.playback.loudness.LoudnessStore
import com.gregmking.refrain.playback.loudness.NormalizationProcessor
import com.gregmking.refrain.playback.loudness.ReplayGainReader
import com.gregmking.refrain.playback.widget.RefrainWidget
import com.gregmking.refrain.playback.widget.WidgetState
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
import java.util.concurrent.ConcurrentHashMap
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

    /** Measures upcoming songs while normalization is on; one song at a time, in the background. */
    private var measuring: Job? = null
    private val measureDispatcher = Dispatchers.IO.limitedParallelism(1)

    /**
     * Files whose tags couldn't be read this session, by id and size. Not tried again until the
     * app restarts, rather than at every song change. (Songs that couldn't be measured are kept
     * by [LoudnessStore], which leaves them out of an album's loudness.)
     */
    private val unreadable = ConcurrentHashMap.newKeySet<String>()
    private val widgetDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** How long the current song has played, and whether that made it a listen yet. */
    private val listen = ListenCounter()

    /** The current listen's row in the history, once it counts. */
    private var listenRow: Deferred<Long>? = null

    /** When [listen] last took in playing time (elapsed realtime), or null while paused. */
    private var listenClock: Long? = null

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
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, Callback())
            .setSessionActivity(open)
            .build()
        updateMediaButtons()
        announceAudioSession()

        scope.launch { player.repeatMode = settings.repeatMode.first() }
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
     * Adds the playing time since the last call to the current listen, and records the listen
     * in the history the moment it counts (see [ListenCounter]).
     */
    private fun timeListen() {
        val since = listenClock ?: return
        val now = SystemClock.elapsedRealtime()
        listenClock = now
        val songId = player.currentMediaItem?.mediaId?.toLongOrNull()
        if (songId != listen.songId) newListen()
        if (listen.add(now - since, player.duration)) {
            val id = songId ?: return
            val playedMs = listen.playedMs
            // The app's scope: the row must land even if the service stops right after.
            listenRow = appScope.async(Dispatchers.IO) { userData.recordPlay(id, playedMs) }
        }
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
        val queue = queueSnapshot()
        val stoppedWidget = currentWidgetState(playing = false)
        val context = applicationContext
        appScope.launch(Dispatchers.IO) {
            last?.let { settings.setLastSession(it) }
            queue?.let(queueStore::save)
            RefrainWidget.updateAll(context, stoppedWidget)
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
        val queue = queues.build(context)
        if (queue.items.isEmpty() || generation != queueGeneration) return
        val start = when {
            startSongId != null -> queue.items.indexOfFirst { it.mediaId == startSongId.toString() }.coerceAtLeast(0)
            shuffle -> Random.nextInt(queue.items.size)
            else -> 0
        }
        player.setMediaItems(queue.items, start, 0)
        player.playlistMetadata = queue.metadata
        if (shuffle && player.shuffleModeEnabled) reshuffle() else player.shuffleModeEnabled = shuffle
        player.prepare()
        player.play()
    }

    /**
     * A file opened from another app that isn't in the library: played on its own. It isn't
     * saved as the last session, since the permission to read it ends with the app that shared it.
     */
    private fun playFile(uri: Uri, title: String) {
        queueGeneration++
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

    /** The queue as it stands, for [queueStore]. */
    private fun queueSnapshot(): SavedQueue? {
        val count = player.mediaItemCount
        if (count == 0) return null
        val ids = (0 until count).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.size != count) return null
        return SavedQueue(ids, if (player.shuffleModeEnabled) player.playOrder().toIntArray() else null)
    }

    private fun saveQueueSoon() {
        savingQueue?.cancel()
        savingQueue = scope.launch {
            delay(300)
            val queue = queueSnapshot() ?: return@launch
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
            queueGeneration++
            player.setMediaItems(items)
            player.playlistMetadata = queues.metadata(context)
            player.shuffleModeEnabled = false
            player.prepare()
            player.play()
            return
        }
        if (!player.shuffleModeEnabled) {
            player.addMediaItems(if (next) player.currentMediaItemIndex + 1 else player.mediaItemCount, items)
            return
        }
        val before = player.playOrder()
        val start = player.mediaItemCount
        player.addMediaItems(items)
        setOrder(QueueOrder.withAdded(before, player.currentMediaItemIndex, start, items.size, next))
    }

    /** A new shuffle order, or the saved one when a shuffled session is being restored. */
    private fun shuffleOrRestoreOrder() {
        val saved = pendingOrder
        pendingOrder = null
        if (saved != null && saved.size == player.mediaItemCount) {
            player.setShuffleOrder(DefaultShuffleOrder(saved, Random.nextLong()))
        } else {
            reshuffle()
        }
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
        outgoing.removeListener(listener)
        outgoing.setAudioAttributes(MUSIC, /* handleAudioFocus = */ false)
        outgoing.setHandleAudioBecomingNoisy(false)
        incoming.setAudioAttributes(MUSIC, /* handleAudioFocus = */ true)
        incoming.setHandleAudioBecomingNoisy(true)
        incoming.pauseAtEndOfMediaItems = sleepTimer.endOfSong
        player = incoming
        incoming.addListener(listener)
        session?.player = incoming
        // What a new song would otherwise trigger through onMediaItemTransition.
        updateAlbumInOrder()
        timeListen()
        newListen()
        save()
        updateMediaButtons()
        updateWidget()
        measureUpcoming()
    }

    /** A new shuffle that starts at the current song; see [QueueOrder.shuffledFrom]. */
    private fun reshuffle() {
        if (player.mediaItemCount == 0) return
        setOrder(QueueOrder.shuffledFrom(player.currentMediaItemIndex, player.mediaItemCount))
    }

    private fun setOrder(order: List<Int>) = player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))

    /**
     * Moves the song at play-order position [from] to [to]. Shuffled, the songs keep their places
     * in the list and the shuffle order changes instead, so turning shuffle off still goes back
     * to the album or list order.
     */
    private fun moveInQueue(from: Int, to: Int): Boolean {
        val order = player.playOrder()
        val reordered = QueueOrder.moved(order, from, to) ?: return false
        if (from == to) return true
        if (player.shuffleModeEnabled) {
            setOrder(reordered)
        } else {
            player.moveMediaItem(from, to)
        }
        return true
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

    /**
     * With normalization on, reads ReplayGain tags for songs not yet looked at, and measures
     * the ones without tags: the current one first, then the next [MEASURE_AHEAD] in the order
     * they'll play (it runs again at every song change, so that's always enough). Each takes
     * about a second and is remembered, so a library is measured once, a little at a time, as
     * it's listened to. Songs already known cost nothing: their size comes with the queue.
     */
    private fun measureUpcoming() {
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
        measuring = scope.launch(measureDispatcher) {
            for (item in order) {
                val uri = item.localConfiguration?.uri ?: continue
                // The same size the player looks gains up by (see NormalizationProcessor).
                val size = item.mediaMetadata.extras?.getLong(PlaybackExtras.FILE_SIZE)?.takeIf { it > 0 }
                    ?: analyzer.fileSize(uri) ?: continue
                val key = "${item.mediaId}@$size"
                if (loudness.needsTags(item.mediaId, size) && key !in unreadable) {
                    val rg = replayGain.read(uri)
                    if (rg == null) {
                        unreadable += key
                    } else {
                        loudness.putTags(item.mediaId, size, rg)
                        if (!rg.isEmpty) Log.i("Loudness", "Song ${item.mediaId}: ReplayGain $rg")
                    }
                }
                if (loudness.hasTagGain(item.mediaId) || !loudness.needs(item.mediaId, size)) continue
                val started = SystemClock.elapsedRealtime()
                val measured = analyzer.measure(uri)
                if (measured == null) {
                    // Silent or very short, unreadable, or a decoder that stalled.
                    loudness.putUnmeasurable(item.mediaId, size)
                    continue
                }
                loudness.put(item.mediaId, size, measured)
                Log.i(
                    "Loudness",
                    "Song ${item.mediaId}: %.1f LUFS, peak %.1f dBFS, gain %+.1f dB (%d ms)".format(
                        measured.lufs, measured.peakDb, measured.gainDb, SystemClock.elapsedRealtime() - started,
                    ),
                )
            }
        }
    }

    /** Starts the timer for [minutes], until the end of the song ([SleepArgs.END_OF_SONG]), or turns it off. */
    private fun setSleepTimer(minutes: Int) {
        sleeping?.cancel()
        sleeping = null
        player.pauseAtEndOfMediaItems = minutes == SleepArgs.END_OF_SONG
        sleepTimer = when {
            minutes == SleepArgs.END_OF_SONG -> SleepTimer(endOfSong = true)
            minutes > 0 -> SleepTimer(endsAt = System.currentTimeMillis() + minutes * 60_000L)
            else -> SleepTimer.OFF
        }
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
            scope.launch { settings.setRepeatMode(repeatMode) }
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
            val keepPlaying = player.playWhenReady
            player.removeMediaItem(player.currentMediaItemIndex)
            player.prepare()
            player.playWhenReady = keepPlaying
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // A new song, or the same one again (repeat one): a new listen to count.
            timeListen()
            newListen()
            save()
            updateMediaButtons()
            updateWidget()
            measureUpcoming()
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

    /** Whether an error comes from the song's file (missing, unreadable, corrupt or unsupported). */
    private fun PlaybackException.isTheSong(): Boolean = errorCode in 2000..2999 || // file and I/O
        errorCode in 3000..3999 || // parsing
        errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ||
        errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED

    /**
     * Refrain itself and the system's trusted controllers (System UI, Bluetooth and car
     * connections, apps the user allowed to control media) get everything. Any other app gets
     * the standard playback controls only: not the app's own commands, and not the library.
     */
    private fun MediaSession.ControllerInfo.isOurs() = packageName == this@PlaybackService.packageName || isTrusted

    /**
     * Android Auto: may browse the library and play from it, plus shuffle and repeat, but gets
     * none of the app's other commands. Checked to really be Auto (see [CarIds.isCar]).
     */
    private fun MediaSession.ControllerInfo.isCar() =
        packageName in CarIds.CAR_PACKAGES && (isTrusted || CarIds.isCar(this@PlaybackService, packageName, uid))

    /** Like, shuffle and repeat as custom buttons in the system media controls and Android Auto. */
    private fun updateMediaButtons() {
        val buttons = ImmutableList.builder<CommandButton>()
        val currentId = player.currentMediaItem?.mediaId?.toLongOrNull()
        if (currentId != null) {
            val liked = currentId in likedIds
            buttons.add(
                CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
                    .setDisplayName(getString(if (liked) R.string.unlike else R.string.like))
                    .setSessionCommand(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY))
                    .setSlots(CommandButton.SLOT_OVERFLOW)
                    .build(),
            )
        }
        val on = player.shuffleModeEnabled
        val shuffle = CommandButton.Builder(if (on) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(getString(if (on) R.string.turn_shuffle_off else R.string.turn_shuffle_on))
            .setSessionCommand(SessionCommand(Commands.TOGGLE_SHUFFLE, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        // Each button names what a tap does next: off -> all -> one -> off.
        val (icon, label) = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL to R.string.turn_repeat_one
            Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE to R.string.turn_repeat_off
            else -> CommandButton.ICON_REPEAT_OFF to R.string.turn_repeat_all
        }
        val repeat = CommandButton.Builder(icon)
            .setDisplayName(getString(label))
            .setSessionCommand(SessionCommand(Commands.CYCLE_REPEAT, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        buttons.add(shuffle, repeat)
        session?.setMediaButtonPreferences(buttons.build())
    }

    /** Pushes the current track, play state and liked state to any pinned home-screen widgets. */
    private fun updateWidget(playing: Boolean = player.isPlaying) {
        val state = currentWidgetState(playing)
        scope.launch(widgetDispatcher) { RefrainWidget.updateAll(this@PlaybackService, state) }
    }

    private fun currentWidgetState(playing: Boolean): WidgetState {
        val item = player.currentMediaItem
        val meta = item?.mediaMetadata
        val songId = item?.mediaId?.toLongOrNull()
        return WidgetState(
            title = meta?.title?.toString(),
            artist = meta?.artist?.toString(),
            album = meta?.albumTitle?.toString(),
            artPath = meta?.artworkUri?.takeIf { it.scheme == "file" }?.path,
            playing = playing && item != null,
            liked = songId != null && songId in likedIds,
            canLike = songId != null,
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
        )
    }

    /** Removes every item after the current song in play order (normal or shuffled). */
    private fun clearUpNext() {
        val current = player.currentMediaItemIndex
        val indices = QueueOrder.upNextIndicesToRemove(player.playOrder(), current)
        for (i in indices) {
            if (i in 0 until player.mediaItemCount) player.removeMediaItem(i)
        }
    }

    private inner class Callback : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (!controller.isOurs()) {
                // Auto shows the like, shuffle and repeat buttons (see updateMediaButtons) only if it may send them.
                val commands = if (controller.isCar()) {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                        .add(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY))
                        .add(SessionCommand(Commands.TOGGLE_SHUFFLE, Bundle.EMPTY))
                        .add(SessionCommand(Commands.CYCLE_REPEAT, Bundle.EMPTY))
                        .build()
                } else {
                    MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                }
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                    // The standard playback controls (see isOurs), where Media3 would allow an app
                    // the user hasn't trusted only to read the player.
                    .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                    .setAvailableSessionCommands(commands)
                    .build()
            }
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(Commands.PLAY_CONTEXT, Bundle.EMPTY))
                .add(SessionCommand(Commands.TOGGLE_LIKE, Bundle.EMPTY))
                .add(SessionCommand(Commands.TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(Commands.CYCLE_REPEAT, Bundle.EMPTY))
                .add(SessionCommand(Commands.MOVE_IN_QUEUE, Bundle.EMPTY))
                .add(SessionCommand(Commands.CLEAR_UP_NEXT, Bundle.EMPTY))
                .add(SessionCommand(Commands.ENQUEUE, Bundle.EMPTY))
                .add(SessionCommand(Commands.RESTORE, Bundle.EMPTY))
                .add(SessionCommand(Commands.SET_SLEEP_TIMER, Bundle.EMPTY))
                .add(SessionCommand(Commands.PLAY_URI, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(commands)
                .build()
        }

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
                clearUpNext()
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
                val moved = moveInQueue(args.getInt(QueueArgs.FROM, -1), args.getInt(QueueArgs.TO, -1))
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
            queueGeneration++
            lastSession()?.apply() ?: error("Nothing to resume")
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            if (!browser.isOurs() && !browser.isCar()) return Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED))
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
            if (!browser.isOurs() && !browser.isCar()) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
            val items = if (parentId == RECENT_ROOT) {
                player.currentMediaItem?.let { listOf(it) } ?: run {
                    val last = settings.lastSession.first()
                    val context = last?.let { PlayContext.of(it.contextKind, it.contextId) }
                    context?.let { queues.build(it).items.firstOrNull { item -> item.mediaId == last.songId.toString() } }
                        ?.let { listOf(it) }.orEmpty()
                }
            } else car.children(parentId, page, pageSize)
            val shown = if (browser.isCar()) items.map(car::forCar) else items
            LibraryResult.ofItemList(ImmutableList.copyOf(shown), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future {
            if (!browser.isOurs() && !browser.isCar()) return@future LibraryResult.ofError(SessionError.ERROR_PERMISSION_DENIED)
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
            if (!controller.isOurs() && !controller.isCar()) throw SecurityException("Not allowed to set the queue")
            queueGeneration++
            val request = mediaItems.singleOrNull() ?: error("One item at a time")
            val query = request.requestMetadata.searchQuery
            val play = when {
                request.mediaId.isNotEmpty() -> CarIds.play(request.mediaId)
                query.isNullOrBlank() -> null
                else -> car.search(query, request.requestMetadata.extras)
            }
            if (play == null) {
                // "Play music on Refrain" with nothing named, or nothing found: pick up where you left off.
                return@future lastSession()?.apply() ?: error("Nothing to play")
            }
            val queue = queues.build(play.context)
            if (queue.items.isEmpty()) error("Nothing to play")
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
            if (!controller.isOurs() && !controller.isCar()) throw SecurityException("Not allowed to add songs")
            mediaItems.mapNotNull { CarIds.song(it.mediaId)?.first }.let { queues.songs(it) }.toMutableList()
        }
    }

    private companion object {
        const val ROOT = "root"
        const val RECENT_ROOT = "recent"
        const val MAX_UNPLAYABLE_IN_A_ROW = 5
        const val FADE_STEPS = 30
        const val FADE_MS = 4_000L
        const val MEASURE_AHEAD = 25
        val MUSIC: AudioAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
    }
}

private const val TAG = "PlaybackService"
