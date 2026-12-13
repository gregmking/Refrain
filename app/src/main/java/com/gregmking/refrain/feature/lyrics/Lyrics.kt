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
 */
object Lrc {
    private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""^\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    /** The synced lines, sorted by time, or null if [text] has no timestamps at all. */
    fun parse(text: String): List<LyricLine>? {
        var offset = 0L
        val lines = mutableListOf<LyricLine>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            offsetTag.find(line)?.let { offset = it.groupValues[1].toLong(); continue }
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
                rest = rest.substring(match.range.last + 1)
            }
            if (times.isEmpty()) continue
            val words = rest.trim()
            // A positive offset means the lyrics come earlier, per the LRC convention.
            times.forEach { lines += LyricLine((it - offset).coerceAtLeast(0), words) }
        }
        return lines.sortedBy { it.timeMs }.takeIf { it.isNotEmpty() }
    }

    /** Lyrics from any text: synced if it has timestamps, else its non-blank lines. */
    fun lyricsOf(text: String): Lyrics? {
        parse(text)?.let { return Lyrics.Synced(it) }
        val lines = text.lines().map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }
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
