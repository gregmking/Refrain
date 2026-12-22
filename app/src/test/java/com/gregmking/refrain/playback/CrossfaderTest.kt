package com.gregmking.refrain.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.FakeMediaSourceFactory
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The crossfade's states on real players with fake media (10 s songs): when it loads the next
 * song, how it hands the queue over, the fade itself, and what calls it off. The clock loop is
 * stepped by hand ([Crossfader.tick]) and the fade's clock is [time], so nothing depends on timing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CrossfaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val made = mutableListOf<ExoPlayer>()
    private val handed = mutableListOf<Pair<ExoPlayer, ExoPlayer>>()
    private var allowed = true
    private var time = 0L
    private lateinit var first: ExoPlayer
    private lateinit var crossfader: Crossfader

    // One clock for every player, as on a phone: while the test waits for the next song to load,
    // the playing song can't run on ahead on a clock of its own (and end, calling the fade off)
    // however the runner schedules the players' threads.
    private val clock = FakeClock(/* isAutoAdvancing= */ true)

    private val baseFactory = FakeMediaSourceFactory()
    private val mediaSourceFactory = object : MediaSource.Factory {
        override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider) = this
        override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy) = this
        override fun getSupportedTypes(): IntArray = baseFactory.supportedTypes
        override fun createMediaSource(mediaItem: MediaItem): MediaSource {
            val base = baseFactory.createMediaSource(mediaItem)
            val endUs = mediaItem.clippingConfiguration.endPositionUs
            return if (endUs != C.TIME_END_OF_SOURCE) ClippingMediaSource.Builder(base).setEndPositionUs(endUs).build() else base
        }
    }

    private fun player(): ExoPlayer =
        TestExoPlayerBuilder(context).setClock(clock).setMediaSourceFactory(mediaSourceFactory).build().also { made += it }

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("fake://$id").build()

    @Before
    fun setUp() {
        first = player()
        first.setMediaItems(listOf(item("1"), item("2"), item("3")))
        first.prepare()
        TestPlayerRunHelper.run(first).untilState(Player.STATE_READY)
        first.play()
        crossfader = Crossfader(
            first, TestScope(), ::player, allowed = { allowed },
            handOver = { incoming, outgoing -> handed += incoming to outgoing }, now = { time },
        )
        crossfader.fadeMs = 2_000
        crossfader.start()
    }

    @After
    fun tearDown() {
        crossfader.release()
        made.forEach { it.release() }
    }

    /** Plays [player] from [positionMs] in the current song. */
    private fun at(positionMs: Long, player: ExoPlayer = first) {
        player.seekTo(positionMs)
        TestPlayerRunHelper.run(player).untilPendingCommandsAreFullyHandled()
    }

    /** Through to the start of the fade: the next song loaded, then handed the queue. */
    private fun startFade(): ExoPlayer {
        at(8_100)
        crossfader.tick()
        assertEquals(Crossfader.State.Ready, crossfader.state)
        val incoming = made.last()
        TestPlayerRunHelper.run(incoming).untilState(Player.STATE_READY)
        crossfader.tick()
        assertEquals(Crossfader.State.Fading, crossfader.state)
        return incoming
    }

    @Test
    fun farFromTheEnd_nothingHappens() {
        at(2_000)
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertEquals(1, made.size)
    }

    @Test
    fun clockLoop_sleepsUntilShortlyBeforeTheNextSongLoads() {
        at(1_000)
        // 10 s song, 2 s fade, loaded 3 s ahead: nothing to do until 5 s in.
        assertTrue(crossfader.nextTickMs() in 3_500L..4_000L)
        at(6_000)
        assertEquals(200L, crossfader.nextTickMs())
        // A song whose length isn't known yet is checked often, not waited out.
        val unknown = player().apply { setMediaItem(item("4")) }
        assertEquals(200L, Crossfader(unknown, TestScope(), ::player, allowed = { true }, handOver = { _, _ -> }).nextTickMs())
    }

    @Test
    fun nearTheEnd_loadsTheNextSong_silent() {
        at(6_000) // 4 s left: within fade (2 s) + loading time (3 s)
        crossfader.tick()
        assertEquals(Crossfader.State.Ready, crossfader.state)
        val incoming = made.last()
        assertEquals("2", incoming.currentMediaItem?.mediaId)
        assertEquals(0f, incoming.volume)
        assertSame(first, crossfader.main)
    }

    @Test
    fun fade_handsTheWholeQueueToTheIncomingPlayer() {
        val incoming = startFade()
        assertEquals(listOf(incoming to first), handed)
        assertSame(incoming, crossfader.main)
        assertEquals(listOf("1", "2", "3"), List(incoming.mediaItemCount) { incoming.getMediaItemAt(it).mediaId })
        assertEquals(1, incoming.currentMediaItemIndex)
        assertTrue(incoming.playWhenReady)
        assertTrue(first.pauseAtEndOfMediaItems)
    }

    @Test
    fun fade_isEqualPower_andEndsAtFullVolume() {
        val incoming = startFade()
        // Always mid-fade for any fadeLength in [MIN_FADE_MS (500), fadeMs (2000)], even if first
        // advances on a busy runner while incoming prepares.
        time += 250
        crossfader.tick()
        assertTrue(incoming.volume in 0.1f..0.99f)
        // Equal power: the two together stay as loud as one song.
        assertEquals(1f, incoming.volume * incoming.volume + first.volume * first.volume, 0.01f)
        time += 5_000
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertEquals(1f, incoming.volume)
        assertTrue(first.isReleased)
    }

    @Test
    fun shuffled_incomingKeepsThePlayOrder() {
        first.setShuffleOrder(DefaultShuffleOrder(intArrayOf(0, 2, 1), 0))
        first.shuffleModeEnabled = true
        val incoming = startFade()
        assertEquals("3", incoming.currentMediaItem?.mediaId)
        assertTrue(incoming.shuffleModeEnabled)
        assertEquals(listOf(0, 2, 1), incoming.playOrder())
    }

    @Test
    fun pausingWhileReady_dropsTheNextSong() {
        at(8_500)
        crossfader.tick()
        val incoming = made.last()
        first.pause()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertTrue(incoming.isReleased)
    }

    @Test
    fun seekingDuringTheFade_stopsTheOldSong_newOneAtFullVolume() {
        val incoming = startFade()
        time += 250
        crossfader.tick()
        assertEquals(Crossfader.State.Fading, crossfader.state)
        incoming.seekTo(5_000)
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertEquals(1f, incoming.volume)
        assertTrue(first.isReleased)
    }

    @Test
    fun queueChangedWhileReady_callsItOff() {
        at(8_500)
        crossfader.tick()
        first.removeMediaItem(1) // the song that was loaded next
        assertEquals(Crossfader.State.Idle, crossfader.state)
    }

    @Test
    fun notAllowed_repeatOne_orLastSong_neverFades() {
        allowed = false // an album in order, or a sleep timer due at the end of the song
        at(8_500)
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)

        allowed = true
        first.repeatMode = Player.REPEAT_MODE_ONE
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)

        first.repeatMode = Player.REPEAT_MODE_OFF
        first.seekTo(2, 8_500)
        TestPlayerRunHelper.run(first).untilPendingCommandsAreFullyHandled()
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertEquals(1, made.size)
    }

    @Test
    fun shortIncomingTrack_cancelsFadeAndDoesNotReprepare() {
        val shortItem = MediaItem.Builder()
            .setMediaId("short")
            .setUri("fake://short")
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(2_000).build())
            .build()
        first.replaceMediaItem(1, shortItem)
        at(8_100)
        crossfader.tick()
        assertEquals(Crossfader.State.Ready, crossfader.state)
        val incoming = made.last()
        TestPlayerRunHelper.run(incoming).untilState(Player.STATE_READY)
        assertEquals(2_000L, incoming.duration)

        // Incoming track (2 s) is shorter than fadeMs * 3 (6 s): cancel instead of fading.
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertSame(first, crossfader.main)
        assertTrue(incoming.isReleased)
        val playersAfterCancel = made.size

        // Subsequent ticks must not spin up another player for the same short track.
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertEquals(playersAfterCancel, made.size)
    }

    @Test
    fun shortIncomingTrackWithMetadataDuration_neverPreparesSecondPlayer() {
        val shortTagged = MediaItem.Builder()
            .setMediaId("short-tagged")
            .setUri("fake://short-tagged")
            .setMediaMetadata(MediaMetadata.Builder().setDurationMs(2_000).build())
            .build()
        first.replaceMediaItem(1, shortTagged)
        at(8_100)
        crossfader.tick()
        assertEquals(Crossfader.State.Idle, crossfader.state)
        assertEquals(1, made.size)
    }
}
