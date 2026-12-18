package com.gregmking.refrain.library.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Every upgrade from the first release keeps the user's folder choices and the stored library.
 * Each test builds the old database from its schema exported to app/schemas, fills it, then lets
 * Room open it at the current version: Room runs the migrations and then checks every table
 * against the current schema, failing if a migration left anything different.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-test.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    @Test
    fun from4_keepsFoldersAndSongs_andAddsDateAdded() {
        createFromSchema(4) { db ->
            db.execSQL("INSERT INTO folder (path, enabled, audioCount) VALUES ('Music/', 0, 12)")
            db.execSQL(
                "INSERT INTO song (id, uri, folderKey, relativePath, fileName, dateModified, size, mime, title, sortTitle, " +
                    "artist, album, albumArtistTag, trackNo, discNo, year, durationMs, albumId, artistId) VALUES " +
                    "(7, 'content://media/7', 'Music/', 'Music/', 'a.flac', 100, 2000, 'audio/flac', 'Song', 'song', " +
                    "'Artist', 'Album', NULL, 1, 1, 2020, 180000, 3, 4)",
            )
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT enabled, audioCount FROM folder WHERE path = 'Music/'").use { c ->
                c.moveToFirst()
                assertEquals(0, c.getInt(0))
                assertEquals(12, c.getInt(1))
            }
            db.query("SELECT title, albumId, dateAdded FROM song WHERE id = 7").use { c ->
                c.moveToFirst()
                assertEquals("Song", c.getString(0))
                assertEquals(3L, c.getLong(1))
                assertEquals(0L, c.getLong(2)) // filled in by the next scan
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun from5_keepsSongs_andAddsLikesHistoryAndPlaylists() {
        createFromSchema(5) { db ->
            db.execSQL("INSERT INTO folder (path, enabled, audioCount) VALUES ('Music/', 1, 3)")
            db.execSQL(
                "INSERT INTO song (id, uri, folderKey, relativePath, fileName, dateModified, dateAdded, size, mime, title, " +
                    "sortTitle, artist, album, albumArtistTag, trackNo, discNo, year, durationMs, albumId, artistId) VALUES " +
                    "(7, 'content://media/7', 'Music/', 'Music/', 'a.flac', 100, 50, 2000, 'audio/flac', 'Song', 'song', " +
                    "'Artist', 'Album', NULL, 1, 1, 2020, 180000, 3, 4)",
            )
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT dateAdded FROM song WHERE id = 7").use { c ->
                c.moveToFirst()
                assertEquals(50L, c.getLong(0))
            }
            // The new tables take data.
            db.execSQL("INSERT INTO liked (songId, likedAt) VALUES (7, 1)")
            db.execSQL("INSERT INTO play (songId, playedAt) VALUES (7, 2)")
            db.execSQL("INSERT INTO playlist (id, name, createdAt, updatedAt) VALUES (1, 'Mix', 3, 3)")
            db.execSQL("INSERT INTO playlist_song (playlistId, position, songId) VALUES (1, 0, 7)")
            db.query("SELECT COUNT(*) FROM playlist_song").use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun from6_keepsPlaylists_andAddsGenre() {
        createFromSchema(6) { db ->
            db.execSQL(
                "INSERT INTO song (id, uri, folderKey, relativePath, fileName, dateModified, dateAdded, size, mime, title, " +
                    "sortTitle, artist, album, albumArtistTag, trackNo, discNo, year, durationMs, albumId, artistId) VALUES " +
                    "(7, 'content://media/7', 'Music/', 'Music/', 'a.flac', 100, 50, 2000, 'audio/flac', 'Song', 'song', " +
                    "'Artist', 'Album', NULL, 1, 1, 2020, 180000, 3, 4)",
            )
            db.execSQL("INSERT INTO playlist (id, name, createdAt, updatedAt) VALUES (1, 'Mix', 3, 3)")
            db.execSQL("INSERT INTO playlist_song (playlistId, position, songId) VALUES (1, 0, 7)")
            db.execSQL("INSERT INTO liked (songId, likedAt) VALUES (7, 1)")
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT (SELECT COUNT(*) FROM playlist_song), (SELECT COUNT(*) FROM liked), (SELECT genre FROM song WHERE id = 7)").use { c ->
                c.moveToFirst()
                assertEquals(1, c.getInt(0))
                assertEquals(1, c.getInt(1))
                assertEquals(true, c.isNull(2)) // filled in by the next scan
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun from7_foldsSearchText() {
        createFromSchema(7) { db ->
            db.execSQL("INSERT INTO search (rowid, text, kind, refId) VALUES (1, 'Ólafur Arnalds', 'artist', 4)")
            db.execSQL("INSERT INTO search (rowid, text, kind, refId) VALUES (2, 'Ça plane pour moi Plastic Bertrand', 'song', 7)")
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT text FROM search ORDER BY rowid").use { c ->
                c.moveToFirst()
                assertEquals("olafur arnalds", c.getString(0))
                c.moveToNext()
                assertEquals("ca plane pour moi plastic bertrand", c.getString(0))
            }
        } finally {
            room.close()
        }
    }

    @Test
    fun from8_remembersEachSongsPathAndTags() {
        createFromSchema(8) { db ->
            db.execSQL(
                "INSERT INTO song (id, uri, folderKey, relativePath, fileName, dateModified, dateAdded, size, title, sortTitle, " +
                    "artist, album, durationMs, albumId, artistId) VALUES (7, 'content://media/external_primary/audio/media/7', " +
                    "'Music', 'Music/Ólafur Arnalds/', 'Saman.flac', 0, 0, 0, 'Saman', 'saman', 'Ólafur Arnalds', 'Living Room Songs', " +
                    "201400, 1, 2)",
            )
            db.execSQL("INSERT INTO liked (songId, likedAt) VALUES (7, 1)")
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT songId, pathKey, tagKey FROM song_key").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals(7L, c.getLong(0))
                assertEquals("music/ólafur arnalds/saman.flac", c.getString(1))
                assertEquals(listOf("music/ólafur arnalds", "saman", "olafur arnalds", "living room songs", "201"), c.getString(2).split('\u001F'))
            }
            db.query("SELECT songId FROM liked").use { c -> c.moveToFirst(); assertEquals(7L, c.getLong(0)) }
        } finally {
            room.close()
        }
    }

    @Test
    fun from9_repicksArtistArtFromTheNewestAlbum() {
        createFromSchema(9) { db ->
            db.execSQL(
                "INSERT INTO song (id, uri, folderKey, relativePath, fileName, dateModified, dateAdded, size, title, sortTitle, " +
                    "artist, album, durationMs, albumId, artistId) VALUES " +
                    "(7, 'content://media/7', 'Music', 'Music/', 'a.flac', 0, 100, 0, 'Old song', 'old song', 'Artist', 'Debut', 0, 1, 4), " +
                    "(8, 'content://media/8', 'Music', 'Music/', 'b.flac', 0, 200, 0, 'New song', 'new song', 'Artist', 'Latest', 0, 2, 4)",
            )
            db.execSQL(
                "INSERT INTO album (id, title, sortTitle, artistId, artistName, year, songCount, durationMs, artKey) VALUES " +
                    "(1, 'Debut', 'debut', 4, 'Artist', 2005, 1, 0, 'debut'), (2, 'Latest', 'latest', 4, 'Artist', 2021, 1, 0, 'latest')",
            )
            // Picked by the old rule: the earliest album.
            db.execSQL("INSERT INTO artist (id, name, sortName, albumCount, songCount, artKey) VALUES (4, 'Artist', 'artist', 2, 2, 'debut')")
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT artKey FROM artist WHERE id = 4").use { c -> c.moveToFirst(); assertEquals("latest", c.getString(0)) }
        } finally {
            room.close()
        }
    }

    @Test
    fun from10_copiesSongNamesIntoListens_andLeavesTheirLengthUnknown() {
        createFromSchema(10) { db ->
            db.execSQL(
                "INSERT INTO song (id, uri, folderKey, relativePath, fileName, dateModified, dateAdded, size, title, sortTitle, " +
                    "artist, album, durationMs, albumId, artistId) VALUES " +
                    "(7, 'content://media/7', 'Music', 'Music/', 'a.flac', 0, 0, 0, 'Saman', 'saman', 'Ólafur Arnalds feat. Alice', 'Living Room Songs', 201400, 1, 4)",
            )
            db.execSQL("INSERT INTO artist (id, name, sortName, albumCount, songCount, artKey) VALUES (4, 'Ólafur Arnalds', 'olafur arnalds', 1, 1, NULL)")
            // A listen of a song that's still there, and one of a song that's gone.
            db.execSQL("INSERT INTO play (songId, playedAt) VALUES (7, 1000), (99, 2000)")
        }

        val room = Room.databaseBuilder(context, RefrainDatabase::class.java, name)
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val db = room.openHelper.writableDatabase // migrates and validates
            db.query("SELECT songId, msPlayed, title, artist, albumArtist, album, durationMs FROM play ORDER BY playedAt").use { c ->
                c.moveToFirst()
                assertEquals(7L, c.getLong(0))
                assertTrue(c.isNull(1))
                assertEquals("Saman", c.getString(2))
                assertEquals("Ólafur Arnalds feat. Alice", c.getString(3))
                assertEquals("Ólafur Arnalds", c.getString(4))
                assertEquals("Living Room Songs", c.getString(5))
                assertEquals(201400L, c.getLong(6))
                c.moveToNext()
                assertEquals(99L, c.getLong(0))
                assertTrue(c.isNull(2))
            }
        } finally {
            room.close()
        }
    }

    /** The database exactly as [version] created it, from its exported schema, then [fill]. */
    private fun createFromSchema(version: Int, fill: (SQLiteDatabase) -> Unit) {
        val schema = JSONObject(File("schemas/${RefrainDatabase::class.java.name}/$version.json").readText())
            .getJSONObject("database")
        context.deleteDatabase(name)
        val db = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null)
        try {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                entity.optJSONArray("indices")?.let { indices ->
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
            }
            schema.optJSONArray("views")?.let { views ->
                for (i in 0 until views.length()) {
                    val view = views.getJSONObject(i)
                    db.execSQL("CREATE VIEW `${view.getString("viewName")}` AS ${view.getString("createSql").substringAfter(" AS ")}")
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.version = version
            fill(db)
        } finally {
            db.close()
        }
    }
}
