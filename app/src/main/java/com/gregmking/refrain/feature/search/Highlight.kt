package com.gregmking.refrain.feature.search

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import java.text.Normalizer

/** Lowercase, accent-free form of one character, so "Ó" lines up with "o" at the same index. */
private fun fold(c: Char): Char = Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first().lowercaseChar()

/** Splits a query into the words the index matches on. */
fun queryWords(query: String): List<String> =
    query.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }.map { w -> w.map(::fold).joinToString("") }

/**
 * Bolds the start of each word in [text] that a query word matches (mockup: Search), the same way
 * the full-text index matches: case- and accent-insensitive, at the start of a word.
 */
fun highlight(text: String, words: List<String>, color: Color): AnnotatedString {
    if (words.isEmpty()) return AnnotatedString(text)
    val folded = text.map(::fold).joinToString("")
    val marks = BooleanArray(text.length)
    for (word in words) {
        var from = 0
        while (true) {
            val at = folded.indexOf(word, from)
            if (at < 0) break
            val wordStart = at == 0 || !folded[at - 1].isLetterOrDigit()
            if (wordStart) for (i in at until (at + word.length).coerceAtMost(text.length)) marks[i] = true
            from = at + 1
        }
    }
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            val bold = marks[i]
            var j = i
            while (j < text.length && marks[j] == bold) j++
            if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = color)) { append(text, i, j) } else append(text, i, j)
            i = j
        }
    }
}
