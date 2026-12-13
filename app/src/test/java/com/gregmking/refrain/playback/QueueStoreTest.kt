package com.gregmking.refrain.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueStoreTest {
    @Test fun `a full play order is kept`() {
        assertArrayEquals(intArrayOf(2, 0, 1), QueueStore.parseOrder("2,0,1", 3))
    }

    @Test fun `a damaged order resumes unshuffled`() {
        assertNull(QueueStore.parseOrder("", 3))
        assertNull(QueueStore.parseOrder("2,0", 3)) // too short
        assertNull(QueueStore.parseOrder("2,0,0", 3)) // repeats
        assertNull(QueueStore.parseOrder("2,0,7", 3)) // out of range
        assertNull(QueueStore.parseOrder("2,0,x", 3)) // torn
    }
}
