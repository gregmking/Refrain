package com.gregmking.refrain.playback

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** The queue as it was last left: its songs in list order and, when shuffled, the play order. */
class SavedQueue(val songIds: List<Long>, val shuffleOrder: IntArray?)

/**
 * Keeps the queue across restarts, edits included (moved, removed and added songs), in a small
 * text file: song ids on the first line, the shuffle order on the second. Blocking; call off the
 * main thread.
 */
@Singleton
class QueueStore @Inject constructor(@param:ApplicationContext context: Context) {
    private val file = File(context.filesDir, "queue.txt")

    fun save(queue: SavedQueue) {
        val text = queue.songIds.joinToString(",") + "\n" + (queue.shuffleOrder?.joinToString(",") ?: "")
        try {
            val tmp = File.createTempFile("queue", ".tmp", file.parentFile)
            tmp.writeText(text)
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save the queue", e)
        }
    }

    fun load(): SavedQueue? = try {
        if (!file.exists()) {
            null
        } else {
            val lines = file.readLines()
            val ids = lines.getOrNull(0)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
            SavedQueue(ids, parseOrder(lines.getOrNull(1), ids.size)).takeIf { ids.isNotEmpty() }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read the saved queue", e)
        null
    }

    internal companion object {
        const val TAG = "QueueStore"

        /**
         * The saved shuffle order, if it's a true play order of [size] songs (each index once):
         * anything else would crash the player, so the queue then resumes unshuffled.
         */
        fun parseOrder(line: String?, size: Int): IntArray? {
            if (line.isNullOrBlank()) return null
            val order = line.split(',').map { it.toIntOrNull() ?: return null }
            if (order.size != size || order.toSet() != (0 until size).toSet()) return null
            return order.toIntArray()
        }
    }
}
