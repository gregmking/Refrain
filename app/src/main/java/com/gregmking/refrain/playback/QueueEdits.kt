@file:OptIn(UnstableApi::class)

package com.gregmking.refrain.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.random.Random

// The queue edits PlaybackService makes, in play order; the orders themselves come from QueueOrder.

/** A new shuffle that starts at the current song; see [QueueOrder.shuffledFrom]. */
internal fun ExoPlayer.reshuffle() {
    if (mediaItemCount == 0) return
    setOrder(QueueOrder.shuffledFrom(currentMediaItemIndex, mediaItemCount))
}

private fun ExoPlayer.setOrder(order: List<Int>) = setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))

/** The [saved] shuffle order when a shuffled session is being restored and it still fits, or else a new one. */
internal fun ExoPlayer.shuffleOrRestore(saved: IntArray?) {
    if (saved != null && saved.size == mediaItemCount) {
        setShuffleOrder(DefaultShuffleOrder(saved, Random.nextLong()))
    } else {
        reshuffle()
    }
}

/**
 * Adds songs to a queue that has some, after the current one ([next]) or at the end, in play
 * order: shuffled, they're appended to the list and placed in the shuffle order, so the songs
 * around them keep theirs.
 */
internal fun ExoPlayer.addInPlayOrder(items: List<MediaItem>, next: Boolean) {
    if (!shuffleModeEnabled) {
        addMediaItems(if (next) currentMediaItemIndex + 1 else mediaItemCount, items)
        return
    }
    val before = playOrder()
    val start = mediaItemCount
    addMediaItems(items)
    setOrder(QueueOrder.withAdded(before, currentMediaItemIndex, start, items.size, next))
}

/**
 * Moves the song at play-order position [from] to [to]. Shuffled, the songs keep their places
 * in the list and the shuffle order changes instead, so turning shuffle off still goes back
 * to the album or list order.
 */
internal fun ExoPlayer.moveInPlayOrder(from: Int, to: Int): Boolean {
    val order = playOrder()
    val reordered = QueueOrder.moved(order, from, to) ?: return false
    if (from == to) return true
    if (shuffleModeEnabled) {
        setOrder(reordered)
    } else {
        moveMediaItem(from, to)
    }
    return true
}

/** Removes every item after the current song in play order (normal or shuffled). */
internal fun Player.clearUpNext() {
    val count = mediaItemCount
    val current = currentMediaItemIndex
    if (count <= 1 || current !in 0 until count) return
    if (!shuffleModeEnabled) {
        if (current + 1 < count) removeMediaItems(current + 1, count)
        return
    }
    for (range in QueueOrder.upNextRangesToRemove(playOrder(), current)) {
        val from = range.first.coerceAtLeast(0)
        val to = (range.last + 1).coerceAtMost(mediaItemCount)
        if (from < to) removeMediaItems(from, to)
    }
}

/** The queue as it stands, for [QueueStore]; null when empty or holding a file from outside the library. */
internal fun Player.queueSnapshot(): SavedQueue? {
    val count = mediaItemCount
    if (count == 0) return null
    val ids = (0 until count).mapNotNull { getMediaItemAt(it).mediaId.toLongOrNull() }
    if (ids.size != count) return null
    return SavedQueue(ids, if (shuffleModeEnabled) playOrder().toIntArray() else null)
}
