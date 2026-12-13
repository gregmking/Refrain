package com.gregmking.refrain.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistEditTest {
    @Test fun `dragging shown songs keeps hidden ones in their places`() {
        // Stored: 10, 20 (hidden), 30, 40. The screen shows positions 0, 2, 3 and the user drags
        // the last one to the top.
        val stored = listOf(10L, 20L, 30L, 40L)
        assertEquals(listOf(40L, 20L, 10L, 30L), reorderedSlots(stored, listOf(3, 0, 2)))
    }

    @Test fun `an unchanged order changes nothing`() {
        val stored = listOf(10L, 20L, 30L)
        assertEquals(stored, reorderedSlots(stored, listOf(0, 1, 2)))
    }

    @Test fun `stale or repeated positions are refused`() {
        val stored = listOf(10L, 20L)
        assertNull(reorderedSlots(stored, listOf(0, 5)))
        assertNull(reorderedSlots(stored, listOf(1, 1)))
    }
}
