package com.gregmking.refrain.library.model

import com.gregmking.refrain.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class M3uTest {
    private fun song(id: Long, path: String, file: String) = SongEntity(
        id = id, uri = "", folderKey = "", relativePath = path, fileName = file, dateModified = 0, dateAdded = 0,
        size = 0, mime = null, title = file, sortTitle = file, artist = "", album = "", albumArtistTag = null,
        trackNo = null, discNo = null, year = null, durationMs = 0,
    )

    private val library = listOf(
        song(1, "Music/Band/First/", "01 - Intro.flac"),
        song(2, "Music/Band/Second/", "01 - Intro.flac"),
        song(3, "Music/Other Band/Album/", "Song Name.mp3"),
    )

    @Test
    fun entries_skipCommentsAndBlankLines() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:123,Band - Intro\nBand/First/01 - Intro.flac\n\n  \r\nOther.mp3\n"
        assertEquals(listOf("Band/First/01 - Intro.flac", "Other.mp3"), M3u.entries(text))
    }

    @Test
    fun match_absoluteAndroidPath() {
        assertEquals(listOf(3L), M3u.match(listOf("/storage/emulated/0/Music/Other Band/Album/Song Name.mp3"), library))
    }

    @Test
    fun match_windowsRelativePath_pickingTheRightAlbum() {
        assertEquals(listOf(2L), M3u.match(listOf("..\\Band\\Second\\01 - Intro.flac"), library))
    }

    @Test
    fun match_fileUrl_isDecoded_andCaseIgnored() {
        assertEquals(listOf(3L), M3u.match(listOf("file:///C:/music/other%20band/album/SONG%20NAME.mp3"), library))
    }

    @Test
    fun match_missingAndStreams_areNull() {
        assertEquals(listOf(null, null), M3u.match(listOf("Nope.mp3", "https://radio.example/stream.mp3"), library))
    }
}
