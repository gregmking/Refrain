package com.gregmking.tune.library.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [FolderEntity::class, SongEntity::class, AlbumEntity::class, ArtistEntity::class, SearchEntry::class],
    // The library is a rebuildable cache: bumping the version rescans from scratch (see AppModule).
    version = 3,
    exportSchema = true,
)
abstract class TuneDatabase : RoomDatabase() {
    abstract fun folders(): FolderDao
    abstract fun songs(): SongDao
    abstract fun albums(): AlbumDao
    abstract fun artists(): ArtistDao
    abstract fun search(): SearchDao
}
