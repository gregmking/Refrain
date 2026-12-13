package com.gregmking.refrain.feature.playlists

import com.gregmking.refrain.library.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/**
 * Album covers by album id. Screens collect this, so rows pick up covers once they've loaded;
 * reading a flow's value without collecting it would never start it.
 */
class Covers(private val keys: Map<Long, String?> = emptyMap(), private val file: (String?) -> File? = { null }) {
    operator fun get(albumId: Long?): File? = albumId?.let { keys[it] }?.let(file)
}

fun LibraryRepository.covers(): Flow<Covers> = albums.map { list -> Covers(list.associate { it.id to it.artKey }, ::smallArt) }
