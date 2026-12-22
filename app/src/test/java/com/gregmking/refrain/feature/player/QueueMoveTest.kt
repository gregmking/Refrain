package com.gregmking.refrain.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueMoveTest {
    // Playing play-order position 2 when the drag began, so up next starts at 3.

    @Test
    fun `rows map to their places in the play order`() {
        assertEquals(5 to 3, queueMove(from = 2, to = 0, first = 3, current = 2))
        assertEquals(3 to 6, queueMove(from = 0, to = 3, first = 3, current = 2))
    }

    @Test
    fun `nothing to move without a drag or a change of place`() {
        assertNull(queueMove(from = 1, to = 1, first = 3, current = 2))
        assertNull(queueMove(from = -1, to = 1, first = 3, current = 2))
        assertNull(queueMove(from = 1, to = -1, first = 3, current = 2))
    }

    @Test
    fun `a song change mid-drag still moves the dragged song`() {
        // Position 3 started playing while position 6 was dragged below it.
        assertEquals(6 to 4, queueMove(from = 3, to = 1, first = 3, current = 3))
    }

    @Test
    fun `a drop above the song that started playing goes right after it`() {
        assertEquals(6 to 4, queueMove(from = 3, to = 0, first = 3, current = 3))
        // Already right after it.
        assertNull(queueMove(from = 1, to = 0, first = 3, current = 3))
    }

    @Test
    fun `the song that started playing mid-drag stays put`() {
        assertNull(queueMove(from = 0, to = 2, first = 3, current = 3))
        assertNull(queueMove(from = 0, to = 2, first = 3, current = 4))
    }
}
