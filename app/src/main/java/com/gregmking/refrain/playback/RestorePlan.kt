package com.gregmking.refrain.playback

import androidx.media3.common.MediaItem

/** What restoring the last session brings back; see [RestorePlan.choose]. */
internal class RestorePlan(
    val items: List<MediaItem>,
    val index: Int,
    /** The saved shuffle order, when the saved queue came back whole. */
    val order: IntArray?,
    /** True when it's the saved queue (edits and all); false when rebuilt from the album or list. */
    val fromSavedQueue: Boolean,
) {
    companion object {
        /**
         * The saved queue if it still holds the song that was playing ([savedItems] are its songs
         * still in the library); otherwise the album or list it came from, rebuilt. Null when
         * the song itself is gone (deleted, or its folder switched off).
         */
        suspend fun choose(
            songId: Long,
            saved: SavedQueue?,
            savedItems: List<MediaItem>?,
            fromContext: suspend () -> List<MediaItem>,
        ): RestorePlan? {
            val id = songId.toString()
            val usable = savedItems?.takeIf { items -> saved != null && items.any { it.mediaId == id } }
            val items = usable ?: fromContext()
            val index = items.indexOfFirst { it.mediaId == id }
            if (index < 0) return null
            // The order only fits if every song is still there.
            val order = if (usable == null) null else saved?.shuffleOrder?.takeIf { usable.size == saved.songIds.size && it.size == usable.size }
            return RestorePlan(items, index, order, fromSavedQueue = usable != null)
        }
    }
}
