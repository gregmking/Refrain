package com.gregmking.refrain.library.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderRulesTest {
    @Test fun `top-level folder is the switchable unit`() {
        assertEquals("Music", FolderRules.folderKey("Music/Pink Floyd/Animals (1977)/"))
        assertEquals("Download", FolderRules.folderKey("Download/"))
        assertEquals("/", FolderRules.folderKey(""))
    }

    @Test fun `app folders under Android stay separate`() {
        assertEquals(
            "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio",
            FolderRules.folderKey("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio/"),
        )
    }

    @Test fun `only Music is on by default`() {
        assertTrue(FolderRules.enabledByDefault("Music"))
        assertFalse(FolderRules.enabledByDefault("Recordings"))
        assertFalse(FolderRules.enabledByDefault("Notifications"))
    }
}
