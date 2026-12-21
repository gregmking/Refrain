package com.gregmking.refrain.library

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Recognising library songs in files opened from other apps. */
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
}
