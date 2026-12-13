package com.gregmking.refrain.library.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [FolderEntity::class, SongEntity::class, AlbumEntity::class, ArtistEntity::class, SearchEntry::class],
    // Version 4 is the first release. Each later version needs a Migration from the one before,
    // added in AppModule, and its exported schema committed under app/schemas. The songs, albums
    // and artists are a cache of the device's music, so a migration may just recreate those
    // tables and let the next scan refill them, but it must keep the folders table: those are
    // the user's choices.
    version = 5,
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

        val MIGRATIONS = arrayOf(MIGRATION_4_5)
    }

    abstract fun folders(): FolderDao
    abstract fun songs(): SongDao
    abstract fun albums(): AlbumDao
    abstract fun artists(): ArtistDao
    abstract fun search(): SearchDao
}
