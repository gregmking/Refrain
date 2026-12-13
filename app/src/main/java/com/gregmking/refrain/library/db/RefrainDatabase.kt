package com.gregmking.refrain.library.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gregmking.refrain.library.model.TagNormalizer

@Database(
    entities = [
        FolderEntity::class, SongEntity::class, AlbumEntity::class, ArtistEntity::class, SearchEntry::class,
        LikedEntity::class, PlayEntity::class, PlaylistEntity::class, PlaylistSongEntity::class,
    ],
    // Version 4 is the first release. Each later version needs a Migration from the one before,
    // added in AppModule, and its exported schema committed under app/schemas. The songs, albums
    // and artists are a cache of the device's music, so a migration may just recreate those
    // tables and let the next scan refill them, but it must keep the folders table and the
    // tables in UserData.kt: those are the user's choices.
    version = 8,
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

        val MIGRATIONS = arrayOf(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
    }

    abstract fun folders(): FolderDao
    abstract fun songs(): SongDao
    abstract fun albums(): AlbumDao
    abstract fun artists(): ArtistDao
    abstract fun search(): SearchDao
    abstract fun userData(): UserDataDao
}
