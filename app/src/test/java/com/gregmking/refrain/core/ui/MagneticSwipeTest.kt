package com.gregmking.refrain.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagneticSwipeTest {

    @Test
    fun `hysteresis detaches at detachPx and only reattaches below reattachPx`() {
        val detach = 180f
        val reattach = 90f

        // Attached: stays attached below detachPx, detaches at/above detachPx.
        assertFalse(MagneticSwipePhysics.nextDetached(false, 100f, detach, reattach))
        assertFalse(MagneticSwipePhysics.nextDetached(false, 179f, detach, reattach))
        assertTrue(MagneticSwipePhysics.nextDetached(false, 180f, detach, reattach))

        // Detached: stays detached in hysteresis band [reattachPx, detachPx), reattaches below reattachPx.
        assertTrue(MagneticSwipePhysics.nextDetached(true, 170f, detach, reattach))
        assertTrue(MagneticSwipePhysics.nextDetached(true, 90f, detach, reattach))
        assertFalse(MagneticSwipePhysics.nextDetached(true, 89f, detach, reattach))
    }

    @Test
    fun `attached translation resists pull and couples only immediate neighbours`() {
        val pulled = MagneticSwipePhysics.targetTranslation(100f, detached = false)
        assertEquals(50f, pulled, 0.01f)
        assertEquals(100f, MagneticSwipePhysics.targetTranslation(100f, detached = true), 0.01f)

        // Immediate neighbours (1 and 3) follow attached row (2); distant rows (0, 4) and self (2) stay 0.
        assertEquals(0f, MagneticSwipePhysics.neighborOffset(2, pulled, detached = false, rowIndex = 0), 0.01f)
        assertEquals(8f, MagneticSwipePhysics.neighborOffset(2, pulled, detached = false, rowIndex = 1), 0.01f)
        assertEquals(0f, MagneticSwipePhysics.neighborOffset(2, pulled, detached = false, rowIndex = 2), 0.01f)
        assertEquals(8f, MagneticSwipePhysics.neighborOffset(2, pulled, detached = false, rowIndex = 3), 0.01f)
        assertEquals(0f, MagneticSwipePhysics.neighborOffset(2, pulled, detached = false, rowIndex = 4), 0.01f)

        // Once detached, neighbours recoil back to 0.
        assertEquals(0f, MagneticSwipePhysics.neighborOffset(2, 100f, detached = true, rowIndex = 1), 0.01f)
        assertEquals(0f, MagneticSwipePhysics.neighborOffset(2, 100f, detached = true, rowIndex = 3), 0.01f)
    }

    @Test
    fun `stack corner exposure rounds detached item and exposed neighbour edges`() {
        val stack = MagneticStackState()
        val last = 4

        // Resting middle row (2): neither top nor bottom exposed.
        assertFalse(stack.isTopExposed(2))
        assertFalse(stack.isBottomExposed(2, last))

        // Attached pull on row 2: corners stay tucked until magnetic detach.
        stack.swipingIndex = 2
        stack.swipingDetached = false
        assertFalse(stack.isTopExposed(2))
        assertFalse(stack.isBottomExposed(1, last))
        assertFalse(stack.isTopExposed(3))

        // Detached row 2: row 2 rounds all corners; row 1's bottom and row 3's top round out.
        stack.swipingDetached = true
        assertTrue(stack.isTopExposed(2))
        assertTrue(stack.isBottomExposed(2, last))
        assertTrue(stack.isBottomExposed(1, last))
        assertFalse(stack.isTopExposed(1))
        assertTrue(stack.isTopExposed(3))
        assertFalse(stack.isBottomExposed(3, last))

        // Reordering row 1 exposes row 0's bottom, row 1's both edges, and row 2's top.
        stack.clearSwipe(2)
        stack.reorderingIndex = 1
        assertTrue(stack.isBottomExposed(0, last))
        assertTrue(stack.isTopExposed(1))
        assertTrue(stack.isBottomExposed(1, last))
        assertTrue(stack.isTopExposed(2))
        assertFalse(stack.isBottomExposed(2, last))
    }

    @Test
    fun `resuming a mid-settle swipe preserves exact visual translation without jumping`() {
        val detach = 180f

        // Fresh grab at rest.
        val (raw0, det0) = MagneticSwipePhysics.resumeSwipe(0f, detach)
        assertFalse(det0)
        assertEquals(0f, MagneticSwipePhysics.targetTranslation(raw0, det0), 0.01f)

        // Mid-settle re-grab below detach threshold stays attached at exact offset.
        val (rawAttached, detAttached) = MagneticSwipePhysics.resumeSwipe(40f, detach)
        assertFalse(detAttached)
        assertEquals(40f, MagneticSwipePhysics.targetTranslation(rawAttached, detAttached), 0.01f)

        // Mid-settle re-grab leftwards beyond attached range stays detached at exact offset.
        val (rawDetached, detDetached) = MagneticSwipePhysics.resumeSwipe(-120f, detach)
        assertTrue(detDetached)
        assertEquals(-120f, MagneticSwipePhysics.targetTranslation(rawDetached, detDetached), 0.01f)
    }
}
