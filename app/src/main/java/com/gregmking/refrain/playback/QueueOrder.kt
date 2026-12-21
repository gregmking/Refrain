package com.gregmking.refrain.playback

/**
 * Play-order arithmetic for a shuffled queue, as plain lists of queue indices, so it can be
 * tested without a player. PlaybackService applies the results as ExoPlayer shuffle orders.
 */
object QueueOrder {
    /**
     * [order] with songs just appended to the queue (indices [start] until [start] + [count])
     * placed right after the current song ([next]) or at the end.
     */
    fun withAdded(order: List<Int>, current: Int, start: Int, count: Int, next: Boolean): List<Int> {
        val added = (start until start + count).toList()
        if (!next) return order + added
        val position = order.indexOf(current)
        return order.take(position + 1) + added + order.drop(position + 1)
    }

    /**
     * A shuffled order that starts at the current song, so nothing is skipped: ExoPlayer's
     * default order is random throughout, and playback stops at its last entry.
     */
    fun shuffledFrom(current: Int, count: Int, random: kotlin.random.Random = kotlin.random.Random): List<Int> =
        if (count == 0) emptyList() else listOf(current) + (0 until count).filter { it != current }.shuffled(random)

    /** [order] with the entry at position [from] moved to [to]; null if either is out of range. */
    fun moved(order: List<Int>, from: Int, to: Int): List<Int>? {
        if (from !in order.indices || to !in order.indices) return null
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }

    /**
     * Queue indices after [current] in [order], sorted highest first so removing them one by one
     * leaves lower indices valid and keeps [current] playing uninterrupted.
     */
    fun upNextIndicesToRemove(order: List<Int>, current: Int): List<Int> {
        val pos = order.indexOf(current)
        if (pos < 0 || pos >= order.lastIndex) return emptyList()
        return order.subList(pos + 1, order.size).sortedDescending()
    }

    /**
     * Contiguous inclusive ranges covering every item after [current] in [order], ordered highest
     * first so removing each range with `removeMediaItems(range.first, range.last + 1)` keeps lower
     * indices valid without per-item timeline rebuilds.
     */
    fun upNextRangesToRemove(order: List<Int>, current: Int): List<IntRange> {
        val desc = upNextIndicesToRemove(order, current)
        if (desc.isEmpty()) return emptyList()
        val ranges = ArrayList<IntRange>()
        var end = desc[0]
        var start = desc[0]
        for (k in 1 until desc.size) {
            val i = desc[k]
            if (i == start - 1) {
                start = i
            } else {
                ranges.add(start..end)
                end = i
                start = i
            }
        }
        ranges.add(start..end)
        return ranges
    }

    /**
     * Index of [next] after removing [failed] from the queue, or null when there is no distinct
     * next track to advance to (end of queue or repeat-one on the failing track).
     */
    fun nextIndexAfterRemoving(failed: Int, next: Int): Int? {
        if (next < 0 || next == failed) return null
        return if (next > failed) next - 1 else next
    }
}
