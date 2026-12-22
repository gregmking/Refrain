package com.gregmking.refrain.library.model

import com.gregmking.refrain.library.db.SongEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseTest {
    private fun song(id: Long, path: String, genre: String? = null, track: Int? = null) = SongEntity(
        id = id, uri = "", folderKey = "", relativePath = path, fileName = "$id.mp3", dateModified = 0, dateAdded = 0,
        size = 0, mime = null, title = "t$id", sortTitle = "t$id", artist = "a", album = "b", albumArtistTag = null,
        trackNo = track, discNo = null, year = null, durationMs = 0, genre = genre,
    )

    @Test
    fun split_onSemicolons_keepsSlashNames_dropsNumbersAndRepeats() {
        assertEquals(listOf("Metal", "Hip-Hop/Rap"), Genres.split(" Metal ;Hip-Hop/Rap; metal; (17); "))
        assertEquals(listOf("Rock"), Genres.split("(17)Rock"))
    }

    @Test
    fun all_groupsAcrossCaseAndSeveralGenres() {
        val songs = listOf(song(1, "M/", "Metal; Djent"), song(2, "M/", "metal"), song(3, "M/", null))
        val genres = Genres.all(songs)
        assertEquals(listOf("Djent", "Metal"), genres.map { it.name })
        assertEquals(listOf(1L, 2L), genres[1].songs.map { it.id }.sorted())
        assertEquals(genres.size, Genres.count(songs.mapNotNull { it.genre }))
    }

    @Test
    fun summaries_matchAll_inNamesCountsAndCover() {
        val songs = listOf(
            song(1, "M/", "Metal; Djent").copy(album = "Zeta", albumId = 9), song(2, "M/", "metal").copy(album = "Alpha", albumId = 4),
            song(3, "M/", null), song(4, "M/", "Djent").copy(album = "Alpha", albumId = 4, trackNo = 2),
        )
        val all = Genres.all(songs)
        assertEquals(
            all.map { GenreSummary(it.id, it.name, it.songs.size, it.songs.first().albumId) },
            Genres.summaries(songs),
        )
    }

    @Test
    fun count_ignoresNumbersBlanksAndDuplicatesAcrossTags() {
        assertEquals(3, Genres.count(listOf("Metal; Djent", "metal", "(17)Rock", "(12)", "  ")))
        assertEquals(0, Genres.count(emptyList()))
    }

    @Test
    fun one_matchesAllForEveryGenreAndReturnsNullWhenMissing() {
        val songs = listOf(song(1, "M/", "Metal; Djent"), song(2, "M/", "metal"), song(3, "M/", null))
        for (g in Genres.all(songs)) {
            assertEquals(g, Genres.one(songs, g.id))
        }
        assertEquals(null, Genres.one(songs, Genres.id("Jazz")))
        for (g in Genres.all(songs)) assertEquals(g.name, Genres.nameOf(songs, g.id))
        assertEquals(null, Genres.nameOf(songs, Genres.id("Jazz")))
    }

    @Test
    fun list_showsSubfoldersWithCounts_andSongsHere() {
        val songs = listOf(
            song(1, "Music/A/X/"), song(2, "Music/A/Y/"), song(3, "Music/B/"), song(4, "Music/", track = 2), song(5, "Music/", track = 1),
        ).map { it.copy(albumId = 10 + it.id) }
        // Each folder's cover is the album of the first song it plays: the top folder's songs, then its subfolders'.
        val root = Folders.list(songs, "")
        assertEquals(listOf(FolderEntry("Music/", "Music", 5, coverAlbumId = 15)), root.folders)
        val music = Folders.list(songs, "Music/")
        assertEquals(listOf(FolderEntry("Music/A/", "A", 2, coverAlbumId = 11), FolderEntry("Music/B/", "B", 1, coverAlbumId = 13)), music.folders)
        assertEquals(Folders.songsUnder(songs, "Music/").first(), Folders.firstSong(songs))
        assertEquals(listOf(5L, 4L), music.songs.map { it.id })
    }

    @Test
    fun top_skipsLoneFolders_untilThereIsAChoice() {
        assertEquals("Music/", Folders.top(listOf(song(1, "Music/A/"), song(2, "Music/B/"))))
        assertEquals("Music/A/", Folders.top(listOf(song(1, "Music/A/X/"), song(2, "Music/A/Y/"))))
        assertEquals("", Folders.top(listOf(song(1, "Music/"), song(2, "Podcasts/"))))
        assertEquals("Music/", Folders.top(listOf(song(1, "Music/"))))
    }

    @Test
    fun pathOf_findsAncestorFolders() {
        val songs = listOf(song(1, "Music/A/X/"))
        assertEquals("Music/A/", Folders.pathOf(songs, Folders.id("Music/A/")))
        assertEquals("", Folders.pathOf(songs, Folders.id("")))
        assertEquals(null, Folders.pathOf(songs, Folders.id("Nope/")))
    }

    @Test
    fun songsUnder_keepsFoldersThatDifferOnlyInCase() {
        val songs = listOf(song(1, "Music/live/", track = 1), song(2, "Music/Live/", track = 1))
        assertEquals(listOf(2L, 1L), Folders.songsUnder(songs, "Music/").map { it.id })
    }

    @Test
    fun list_rootSlashRelativePath_staysAtRootWithoutBlankSubfolder() {
        val songs = listOf(song(1, "/", track = 1), song(2, "Music/", track = 1))
        val root = Folders.list(songs, "")
        assertEquals(listOf("Music/"), root.folders.map { it.path })
        assertEquals(listOf(1L), root.songs.map { it.id })
        assertEquals(listOf(1L, 2L), Folders.songsUnder(songs, "").map { it.id })
        assertEquals("", Folders.top(songs))
    }
}
