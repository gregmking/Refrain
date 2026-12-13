package com.gregmking.refrain.library.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, SongEntity::class, AlbumEntity::class, ArtistEntity::class, SearchEntry::class],
    // Version 4 is the first release. Each later version needs a Migration from the one before,
    // added in AppModule, and its exported schema committed under app/schemas. The songs, albums
    // and artists are a cache of the device's music, so a migration may just recreate those
    // tables and let the next scan refill them, but it must keep the folders table: those are
    // the user's choices.
    version = 4,
    exportSchema = true,
)
abstract class RefrainDatabase : RoomDatabase() {
    abstract fun folders(): FolderDao
    abstract fun songs(): SongDao
    abstract fun albums(): AlbumDao
    abstract fun artists(): ArtistDao
    abstract fun search(): SearchDao
}
