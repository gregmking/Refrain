package com.gregmking.refrain.core.ui

import java.text.NumberFormat

private val numbers = NumberFormat.getIntegerInstance()

/** "1 song", "1,204 songs". */
fun count(n: Int, one: String, many: String = one + "s") = "${numbers.format(n)} ${if (n == 1) one else many}"

/** Track length: "3:48", "1:02:15". */
fun trackLength(ms: Long): String {
    val total = (ms + 500) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Total running time: "44 min", "1 hr 32 min", "2 hr". */
fun runningTime(ms: Long): String {
    val minutes = ((ms + 30_000) / 60_000).coerceAtLeast(1)
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0L -> "$m min"
        m == 0L -> "$h hr"
        else -> "$h hr $m min"
    }
}

/** Section letter for a sort key: "A".."Z", or "#" for numbers and symbols. */
fun sectionLetter(sortKey: String): String {
    val c = sortKey.firstOrNull() ?: return "#"
    return if (c.isLetter()) c.uppercase() else "#"
}
