package com.gregmking.refrain.library

import java.io.File

/**
 * Album covers by album id, shared from [LibraryRepository] so screens have covers on the first
 * frame without each re-querying the album table. Equality compares the keys map so unrelated
 * album updates don't recompose rows.
 */
class Covers(private val keys: Map<Long, String?> = emptyMap(), private val file: (String?) -> File? = { null }) {
    operator fun get(albumId: Long?): File? = albumId?.let { keys[it] }?.let(file)

    override fun equals(other: Any?): Boolean = other is Covers && keys == other.keys
    override fun hashCode(): Int = keys.hashCode()
}
