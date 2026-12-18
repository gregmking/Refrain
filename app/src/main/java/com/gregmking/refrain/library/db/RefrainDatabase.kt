package com.gregmking.refrain.library.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.library.model.TagNormalizer

@Database(
    entities = [
        FolderEntity::class, SongEntity::class, AlbumEntity::class, ArtistEntity::class, SearchEntry::class,
        LikedEntity::class, PlayEntity::class, PlaylistEntity::class, PlaylistSongEntity::class, SongKeyEntity::class,
    ],
    // Version 4 is the first release. Each later version needs a Migration from the one before,
    // added in AppModule, and its exported schema committed under app/schemas. The songs, albums
    // and artists are a cache of the device's music, so a migration may just recreate those
    // tables and let the next scan refill them, but it must keep the folders table and the
    // tables in UserData.kt: those are the user's choices.
    version = 11,
    exportSchema = true,
)
abstract class RefrainDatabase : RoomDatabase() {
    companion object {
        /** 5: each song's date added, for sorting by it. The next scan fills it in. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE song ADD COLUMN dateAdded INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** 6: likes, play history and playlists. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `liked` (`songId` INTEGER NOT NULL, `likedAt` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `play` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `songId` INTEGER NOT NULL, `playedAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_songId` ON `play` (`songId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_playedAt` ON `play` (`playedAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `playlist` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playlist_song` (`playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, " +
                        "`songId` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `position`), FOREIGN KEY(`playlistId`) " +
                        "REFERENCES `playlist`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_song_songId` ON `playlist_song` (`songId`)")
            }
        }

        /** 7: each song's genre tag, for browsing by genre. The next scan fills it in. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE song ADD COLUMN genre TEXT")
            }
        }

        /**
         * 8: search matches anywhere in a name, so the search text is stored folded (lowercase,
         * no accents) instead of leaning on the full-text tokenizer. Folds what's stored now, so
         * search works before the next change to the library rebuilds it.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val rows = buildList {
                    db.query("SELECT rowid, text FROM search").use { c ->
                        while (c.moveToNext()) add(c.getLong(0) to c.getString(1).orEmpty())
                    }
                }
                rows.forEach { (id, text) ->
                    db.execSQL("UPDATE search SET text = ? WHERE rowid = ?", arrayOf<Any>(TagNormalizer.searchKey(text), id))
                }
            }
        }

        /** 9: song_key, so likes and playlists can follow a song that comes back under a new id. */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `song_key` (`songId` INTEGER NOT NULL, `pathKey` TEXT NOT NULL, `tagKey` TEXT NOT NULL, PRIMARY KEY(`songId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_key_pathKey` ON `song_key` (`pathKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_key_tagKey` ON `song_key` (`tagKey`)")
                db.query("SELECT id, relativePath, fileName, title, artist, album, durationMs FROM song").use { c ->
                    while (c.moveToNext()) {
                        val path = c.getString(1)
                        db.execSQL(
                            "INSERT OR REPLACE INTO song_key (songId, pathKey, tagKey) VALUES (?, ?, ?)",
                            arrayOf<Any>(
                                c.getLong(0),
                                SongKeys.path(path, c.getString(2)),
                                SongKeys.tags(path, c.getString(3), c.getString(4), c.getString(5), c.getLong(6)),
                            ),
                        )
                    }
                }
            }
        }

        /**
         * 10: artist art is the newest album's cover instead of the earliest's. No schema change;
         * re-picks the stored art now, since the next scan only does it if the library changed.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(REFRESH_ARTIST_ART)
            }
        }

        /**
         * 11: each listen keeps how long it played and a copy of the song's names, for listening
         * stats. Earlier listens get the names of songs still in the library; how long they
         * played stays unknown.
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE play ADD COLUMN msPlayed INTEGER")
                for (column in listOf("title", "artist", "albumArtist", "album")) {
                    db.execSQL("ALTER TABLE play ADD COLUMN $column TEXT")
                }
                db.execSQL("ALTER TABLE play ADD COLUMN durationMs INTEGER")
                db.execSQL(
                    """UPDATE play SET
                         title = (SELECT s.title FROM song s WHERE s.id = play.songId),
                         artist = (SELECT s.artist FROM song s WHERE s.id = play.songId),
                         albumArtist = (SELECT COALESCE(a.name, s.artist) FROM song s LEFT JOIN artist a ON a.id = s.artistId WHERE s.id = play.songId),
                         album = (SELECT s.album FROM song s WHERE s.id = play.songId),
                         durationMs = (SELECT s.durationMs FROM song s WHERE s.id = play.songId)""",
                )
            }
        }

        val MIGRATIONS = arrayOf(
            MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
        )
    }

    abstract fun folders(): FolderDao
    abstract fun songs(): SongDao
    abstract fun albums(): AlbumDao
    abstract fun artists(): ArtistDao
    abstract fun search(): SearchDao
    abstract fun userData(): UserDataDao
    abstract fun stats(): StatsDao
}
