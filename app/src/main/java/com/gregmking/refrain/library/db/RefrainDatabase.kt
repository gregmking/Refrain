package com.gregmking.refrain.library.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, SongEntity::class, AlbumEntity::class, ArtistEntity::class, SearchEntry::class],
    // The library is a rebuildable cache: bumping the version rescans from scratch (see AppModule).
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
