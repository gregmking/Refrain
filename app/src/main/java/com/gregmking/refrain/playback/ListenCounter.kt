package com.gregmking.refrain.playback

/**
 * How long the current song has actually played, and when that makes it a listen.
 *
 * Time counts only while music plays, whatever the position does, so seeking past the start of
 * a song doesn't count it and minutes listened are real minutes. A song becomes a listen after
 * [COUNT_AFTER_MS] of playing, or half its length if that's shorter; from then on every change
 * to the total is worth saving.
 */
internal class ListenCounter {
    /** The song being timed, or null between songs. */
    var songId: Long? = null
        private set

    /** How long [songId] has played since it started. */
    var playedMs = 0L
        private set

    /** Whether [songId] has played long enough to be a listen. */
    var counted = false
        private set

    /** Starts timing a new listen: another song, or the same one again. */
    fun begin(songId: Long?) {
        this.songId = songId
        playedMs = 0
        counted = false
    }

    /**
     * Adds [ms] of playing to a song [durationMs] long. Returns true the moment the listen
     * counts, once per listen.
     */
    fun add(ms: Long, durationMs: Long): Boolean {
        if (songId == null || ms <= 0) return false
        playedMs += ms
        if (counted || durationMs <= 0 || playedMs < minOf(COUNT_AFTER_MS, durationMs / 2)) return false
        counted = true
        return true
    }

    companion object {
        const val COUNT_AFTER_MS = 30_000L
    }
}
