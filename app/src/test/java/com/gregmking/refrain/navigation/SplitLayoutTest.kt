package com.gregmking.refrain.navigation

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitLayoutTest {
    @Test fun `phone portrait and compact landscape stay single pane`() {
        assertFalse(showAlongsideLibrary(width = 412.dp, height = 915.dp, separating = false))
        assertFalse(showAlongsideLibrary(width = 835.dp, height = 412.dp, separating = false))
        assertFalse(showAlongsideLibrary(width = 700.dp, height = 600.dp, separating = false))
    }

    @Test fun `unfolded foldables and tablets split list and detail`() {
        assertTrue(showAlongsideLibrary(width = 760.dp, height = 700.dp, separating = false))
        assertTrue(showAlongsideLibrary(width = 1200.dp, height = 800.dp, separating = false))
    }

    @Test fun `separating hinge stays single pane`() {
        assertFalse(showAlongsideLibrary(width = 840.dp, height = 700.dp, separating = true))
    }
}
