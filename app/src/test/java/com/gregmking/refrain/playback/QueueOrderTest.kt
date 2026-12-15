package com.gregmking.refrain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class QueueOrderTest {
    // Queue of 5, shuffled as 3 1 4 0 2, playing index 4.
    private val order = listOf(3, 1, 4, 0, 2)

    @Test
    fun added_next_goRightAfterTheCurrentSong() {
        assertEquals(listOf(3, 1, 4, 5, 6, 0, 2), QueueOrder.withAdded(order, current = 4, start = 5, count = 2, next = true))
    }

    @Test
    fun added_toQueue_goAtTheEnd() {
        assertEquals(listOf(3, 1, 4, 0, 2, 5, 6), QueueOrder.withAdded(order, current = 4, start = 5, count = 2, next = false))
    }

    @Test
    fun shuffle_startsAtTheCurrentSong_andKeepsEverySong() {
        repeat(20) { seed ->
            val shuffled = QueueOrder.shuffledFrom(current = 3, count = 8, random = Random(seed))
            assertEquals(3, shuffled.first())
            assertEquals((0 until 8).toList(), shuffled.sorted())
        }
        assertEquals(emptyList<Int>(), QueueOrder.shuffledFrom(0, 0))
    }

    @Test
    fun move_takesAnEntryToItsNewPlace() {
        assertEquals(listOf(1, 4, 3, 0, 2), QueueOrder.moved(order, from = 0, to = 2))
        assertEquals(listOf(2, 3, 1, 4, 0), QueueOrder.moved(order, from = 4, to = 0))
        assertEquals(order, QueueOrder.moved(order, from = 1, to = 1))
    }

    @Test
    fun move_outOfRange_isRefused() {
        assertNull(QueueOrder.moved(order, from = 5, to = 0))
        assertNull(QueueOrder.moved(order, from = 0, to = -1))
    }

    @Test
    fun upNextIndicesToRemove_returnsFollowingItemsHighestFirst() {
        // Playing index 4 in [3, 1, 4, 0, 2]: up next are 0 and 2 -> remove 2 then 0.
        assertEquals(listOf(2, 0), QueueOrder.upNextIndicesToRemove(order, current = 4))
        // Playing index 3 (start of shuffled order): up next are 1, 4, 0, 2 -> descending.
        assertEquals(listOf(4, 2, 1, 0), QueueOrder.upNextIndicesToRemove(order, current = 3))
        // Playing the last item or missing index: nothing to remove.
        assertEquals(emptyList<Int>(), QueueOrder.upNextIndicesToRemove(order, current = 2))
        assertEquals(emptyList<Int>(), QueueOrder.upNextIndicesToRemove(order, current = 99))
    }
}
