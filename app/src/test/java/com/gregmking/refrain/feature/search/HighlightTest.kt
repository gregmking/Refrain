package com.gregmking.refrain.feature.search

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class HighlightTest {
    /** The bolded parts of [text] for [query]. */
    private fun bold(text: String, query: String): List<String> =
        highlight(text, queryWords(query), Color.Red).let { a -> a.spanStyles.map { a.text.substring(it.start, it.end) } }

    @Test
    fun marksMatchesInsideWords() {
        assertEquals(listOf("light"), bold("Lanternlight", "light"))
        assertEquals(listOf("Light"), bold("Porch Light Summer", "LIGHT"))
    }

    @Test
    fun marksTheOriginalAccentedText() {
        assertEquals(listOf("Ólaf"), bold("Ólafur Arnalds", "olaf"))
        // The same name with the accent typed as a separate combining character.
        assertEquals(listOf("Ólaf"), bold("Ólafur", "olaf"))
        assertEquals(listOf("Ça"), bold("Ça plane", "ca"))
    }

    @Test
    fun keepsWordsWithVowelSignsWhole() {
        // Hindi "kitab" (book): its vowel signs mustn't split the query into letters.
        assertEquals(listOf("किताब"), queryWords("किताब"))
        assertEquals(listOf("किताब"), bold("मेरी किताब", "किताब"))
    }

    @Test
    fun marksEveryWord() {
        assertEquals(listOf("Vale", "Lantern"), bold("Vale · Lanternlight", "lantern vale"))
    }
}
