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
    fun write_isReadBackAsTheSameSongs() {
        val text = M3u.write(library)
        assertEquals(
            "#EXTM3U\n#EXTINF:0,01 - Intro.flac\n/storage/emulated/0/Music/Band/First/01 - Intro.flac\n",
            text.lineSequence().take(3).joinToString("\n", postfix = "\n"),
        )
        assertEquals(listOf(1L, 2L, 3L), M3u.match(M3u.entries(text), library))
    }

    @Test
    fun write_songOnAMemoryCard_usesItsMountPoint() {
        val text = M3u.write(library.take(1)) { M3u.volumeRoot("content://media/1a2b-3c4d/audio/media/1") }
        assertEquals("/storage/1A2B-3C4D/Music/Band/First/01 - Intro.flac", M3u.entries(text).single())
        assertEquals(M3u.PRIMARY_ROOT, M3u.volumeRoot("content://media/external_primary/audio/media/1"))
    }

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

    @Test
    fun match_fileUrl_preservesNonBmpEmojiAndLiteralPercentSequences() {
        val tricky = listOf(
            song(10, "Music/", "🎵 Track.mp3"),
            song(11, "Music/", "100%-5 Mix.mp3"),
            song(12, "Music/", "A%+1.mp3"),
        )
        assertEquals(
            listOf(10L, 11L, 12L),
            M3u.match(
                listOf(
                    "file:///storage/emulated/0/Music/🎵%20Track.mp3",
                    "file:///storage/emulated/0/Music/100%-5%20Mix.mp3",
                    "file:///storage/emulated/0/Music/A%+1.mp3",
                ),
                tricky,
            ),
        )
    }
}
