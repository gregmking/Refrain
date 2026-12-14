package com.gregmking.refrain.library

import android.net.Uri
import com.gregmking.refrain.feature.lyrics.LyricsFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Recognising library songs in files opened from other apps, and finding .lrc files beside songs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenedFileTest {
    private fun id(uri: String) = FileOpener.mediaStoreId(Uri.parse(uri))

    @Test
    fun mediaStoreIds_fromMediaAndMediaDocumentUris() {
        assertEquals(123L, id("content://media/external/audio/media/123"))
        assertEquals(123L, id("content://media/external_primary/audio/media/123"))
        assertEquals(42L, id("content://com.android.providers.media.documents/document/audio%3A42"))
    }

    @Test
    fun otherUris_haveNoMediaStoreId() {
        assertNull(id("content://media/external/images/media/5")) // not audio
        assertNull(id("content://com.android.providers.media.documents/document/image%3A42"))
        assertNull(id("content://com.android.externalstorage.documents/document/primary%3AMusic%2Fa.flac"))
        assertNull(id("content://com.google.android.apps.nbu.files.provider/1/file.mp3"))
    }

    @Test
    fun lrcBesideTheSong_onThePhoneAndOnACard() {
        assertEquals("primary:Music/Juniper Vale/01 Lanternlight.lrc", LyricsFolder.lrcDocumentId("external_primary", "Music/Juniper Vale/", "01 Lanternlight.flac"))
        assertEquals("1A2B-3C4D:Music/song.lrc", LyricsFolder.lrcDocumentId("1a2b-3c4d", "Music/", "song.mp3"))
        assertEquals("primary:song.lrc", LyricsFolder.lrcDocumentId("external_primary", "", "song.mp3"))
    }

    @Test
    fun folderName_fromItsTreeUri() {
        assertEquals("Music", LyricsFolder.name(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3AMusic")))
        assertEquals("", LyricsFolder.name(Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A")))
    }
}
