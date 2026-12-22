package com.gregmking.refrain.feature.lyrics

/** A song's lyrics: time-synced lines, plain text, or a note that the song is instrumental. */
sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>) : Lyrics
    data class Plain(val lines: List<String>) : Lyrics
    data object Instrumental : Lyrics
}

/** One synced line, shown from [timeMs] until the next line's time. */
data class LyricLine(val timeMs: Long, val text: String)

/**
 * LRC, the timed-lyrics format LRCLIB and most taggers use: `[mm:ss.xx]text`, one or more
 * timestamps per line, optional `[offset:±ms]`, and other `[tag:…]` lines that are ignored.
 * Enhanced LRC's per-word `<mm:ss.xx>` marks are dropped, leaving the line's words.
 */
object Lrc {
    private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val wordStamp = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")
    private val repeatedSpaces = Regex(" {2,}")

    /** No real file shifts its lyrics by more than this; a bigger offset is a typo. */
    private const val MAX_OFFSET_MS = 10 * 60_000L

    /** The synced lines, sorted by time, or null if [text] has no timestamps at all. */
    fun parse(text: String): List<LyricLine>? {
        var offset = 0L
        val rawLines = mutableListOf<LyricLine>()
        for (raw in text.lineSequence()) {
            // trim() leaves a byte-order mark, which could sit before leading spaces and hide the tag.
            val line = raw.trim().removePrefix("\uFEFF").trim()
            offsetTag.find(line)?.let { m ->
                offset = m.groupValues[1].toLongOrNull()?.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS) ?: 0L
                continue
            }
            var rest = line
            val times = mutableListOf<Long>()
            while (true) {
                val match = stamp.matchAt(rest, 0) ?: break
                val (min, sec, frac) = match.destructured
                val fraction = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.toLong()
                }
                times += min.toLong() * 60_000 + sec.toLong() * 1_000 + fraction
                // Some files put a space between a line's timestamps.
                rest = rest.substring(match.range.last + 1).trimStart()
            }
            if (times.isEmpty()) continue
            val words = rest.replace(wordStamp, "").replace(repeatedSpaces, " ").trim()
            times.forEach { rawLines += LyricLine(it, words) }
        }
        if (rawLines.isEmpty()) return null
        // A positive offset means the lyrics come earlier, per the LRC convention; applied after
        // scanning the whole file so an [offset:...] tag placed after lyric lines still takes effect.
        return rawLines
            .map { LyricLine((it.timeMs - offset).coerceAtLeast(0), it.text) }
            .sortedBy { it.timeMs }
    }

    /** Lyrics from any text: synced if it has timestamps, else its non-blank lines. */
    fun lyricsOf(text: String): Lyrics? {
        parse(text)?.let { return Lyrics.Synced(it) }
        val lines = text.trimStart().removePrefix("\uFEFF").lines().map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
        return if (lines.isEmpty()) null else Lyrics.Plain(lines)
    }

    /** The line being sung at [positionMs]: the last one that has started, or -1 before the first. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) { found = mid; low = mid + 1 } else high = mid - 1
        }
        return found
    }
}
