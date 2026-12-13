package com.gregmking.refrain.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class PlaylistImporterTest {
    private val decode = PlaylistImporter::decode

    @Test fun `reads UTF-8, and Latin-1 when it isn't valid UTF-8`() {
        assertEquals("Été.flac", decode("Été.flac".toByteArray(Charsets.UTF_8)))
        assertEquals("Été.flac", decode("Été.flac".toByteArray(Charsets.ISO_8859_1)))
    }

    @Test fun `reads UTF-16 with a byte-order mark`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "a.mp3".toByteArray(Charsets.UTF_16LE)
        assertEquals("a.mp3", decode(bytes))
    }

    @Test fun `refuses a binary file`() {
        assertNull(decode(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00, 0x00)))
    }

    @Test fun `refuses a file over the limit without reading it all`() {
        assertNull(PlaylistImporter.readAtMost(ByteArrayInputStream(ByteArray(11)), 10))
        assertNotNull(PlaylistImporter.readAtMost(ByteArrayInputStream(ByteArray(10)), 10))
    }
}
