package com.gregmking.refrain.playback

import androidx.media3.common.MediaItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which queue comes back at launch: the saved one, edits and all, or the album or list rebuilt. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RestorePlanTest {
    private fun items(vararg ids: Long) = ids.map { MediaItem.Builder().setMediaId(it.toString()).build() }
    private val album = items(10, 11, 12, 13)
    private var rebuilt = 0

    private fun choose(songId: Long, saved: SavedQueue?, stillThere: List<MediaItem>?) = runBlocking {
        RestorePlan.choose(songId, saved, stillThere) { rebuilt++; album }
    }

    private fun ids(plan: RestorePlan?) = plan?.items?.map { it.mediaId.toLong() }

    @Test
    fun savedQueue_comesBackWithItsEditsAndShuffle() {
        // Queued 30 after 11, then shuffled.
        val saved = SavedQueue(listOf(10, 11, 30, 12), intArrayOf(1, 2, 0, 3))
        val plan = choose(11, saved, items(10, 11, 30, 12))!!
        assertEquals(listOf(10L, 11L, 30L, 12L), ids(plan))
        assertEquals(1, plan.index)
        assertArrayEquals(intArrayOf(1, 2, 0, 3), plan.order)
        assertTrue(plan.fromSavedQueue)
        assertEquals(0, rebuilt)
    }

    @Test
    fun songGoneFromTheSavedQueue_keepsTheRest_butNotItsShuffleOrder() {
        val saved = SavedQueue(listOf(10, 11, 30, 12), intArrayOf(1, 2, 0, 3))
        val plan = choose(11, saved, items(10, 11, 12))!! // 30 was deleted
        assertEquals(listOf(10L, 11L, 12L), ids(plan))
        assertNull(plan.order)
        assertTrue(plan.fromSavedQueue)
    }

    @Test
    fun savedQueueWithoutThePlayingSong_rebuildsTheAlbum() {
        val saved = SavedQueue(listOf(20, 21), null) // from an older session
        val plan = choose(12, saved, items(20, 21))!!
        assertEquals(listOf(10L, 11L, 12L, 13L), ids(plan))
        assertEquals(2, plan.index)
        assertFalse(plan.fromSavedQueue)
    }

    @Test
    fun noSavedQueue_rebuildsTheAlbum() {
        val plan = choose(13, null, null)!!
        assertEquals(3, plan.index)
        assertFalse(plan.fromSavedQueue)
        assertEquals(1, rebuilt)
    }

    @Test
    fun songGoneEverywhere_nothingIsRestored() {
        assertNull(choose(99, SavedQueue(listOf(99, 10), null), items(10)))
    }
}
