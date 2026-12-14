package com.gregmking.refrain.library.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagNormalizerTest {

    @Test fun `clean trims, collapses whitespace and drops blanks`() {
        assertEquals("Pink Floyd", TagNormalizer.clean("  Pink   Floyd "))
        assertNull(TagNormalizer.clean("   "))
        assertNull(TagNormalizer.clean("<unknown>"))
        assertNull(TagNormalizer.clean(null))
    }

    @Test fun `track and disc numbers parse common forms`() {
        assertEquals(3, TagNormalizer.parseNumber("3"))
        assertEquals(3, TagNormalizer.parseNumber("03"))
        assertEquals(3, TagNormalizer.parseNumber("3/12"))
        assertEquals(1, TagNormalizer.parseNumber(" 1 / 2 "))
        assertNull(TagNormalizer.parseNumber("0"))
        assertNull(TagNormalizer.parseNumber("A1"))
    }

    @Test fun `years parse from dates and folder names`() {
        assertEquals(1987, TagNormalizer.parseYear("1987"))
        assertEquals(1987, TagNormalizer.parseYear("1987-09-07"))
        assertEquals(1987, TagNormalizer.parseYear("19870907T000000.000Z"))
        assertNull(TagNormalizer.parseYear("0000"))
        assertEquals(1977, TagNormalizer.yearFromFolderName("Animals (1977)"))
        assertEquals(2014, TagNormalizer.yearFromFolderName("Atonement Is Nigh [2014]"))
        assertNull(TagNormalizer.yearFromFolderName("Animals"))
    }

    @Test fun `file and folder names give fallback titles`() {
        assertEquals("Signs of Life", TagNormalizer.titleFromFileName("01 - Signs of Life.mp3"))
        assertEquals("Prosperity", TagNormalizer.titleFromFileName("04. Prosperity.flac"))
        assertEquals("1979", TagNormalizer.titleFromFileName("1979.mp3"))
        assertEquals("Animals", TagNormalizer.albumFromFolderName("Animals (1977)"))
        assertEquals("Woe (2022)", TagNormalizer.lastFolder("Music/An Abstract Illusion/Woe (2022)/"))
    }

    @Test fun `sort keys ignore articles, punctuation, accents and case`() {
        assertEquals("beatles", TagNormalizer.sortKey("The Beatles"))
        assertEquals("olafur arnalds", TagNormalizer.sortKey("Ólafur Arnalds"))
        assertEquals("neutralization\"", TagNormalizer.sortKey("\"Neutralization\""))
        assertEquals("ions", TagNormalizer.sortKey("(-) Ions"))
        assertEquals("the", TagNormalizer.sortKey("The"))
    }

    @Test fun `names starting with a digit sort after letters`() {
        val names = listOf("10,000 Days", "Zebra", "*#..", "Aenima", "'67 Pontiac Firebird", "11 Nights")
        val sorted = names.sortedBy { TagNormalizer.sortKey(it) }
        assertEquals(listOf("Aenima", "Zebra", "*#..", "10,000 Days", "11 Nights", "'67 Pontiac Firebird"), sorted)
    }

    @Test fun `identity treats spelling variants as the same name`() {
        assertEquals(TagNormalizer.identity("The Ocean"), TagNormalizer.identity("ocean"))
        assertEquals(TagNormalizer.identity("Mestís"), TagNormalizer.identity("MESTIS"))
        assertNotEquals(TagNormalizer.identity("Tool"), TagNormalizer.identity("Toto"))
        // Names that are only punctuation stay apart instead of all becoming "".
        assertNotEquals(TagNormalizer.identity("!!!"), TagNormalizer.identity("???"))
        assertEquals("!!!", TagNormalizer.identity("!!!"))
        assertEquals(TagNormalizer.identity("AC/DC"), TagNormalizer.identity("ac dc"))
    }

    @Test fun `stable ids are deterministic and spread out`() {
        assertEquals(TagNormalizer.stableId("abc"), TagNormalizer.stableId("abc"))
        val ids = (1..10_000).map { TagNormalizer.stableId("album $it") }.toSet()
        assertTrue(ids.size == 10_000)
    }

    @Test
    fun searchKey_foldsCaseAndAccents() {
        assertEquals("olafur arnalds", TagNormalizer.searchKey("Ólafur Arnalds"))
        assertEquals("ca plane", TagNormalizer.searchKey("Ça plane"))
        assertEquals("beyonce", TagNormalizer.searchKey("BEYONCÉ"))
    }

    @Test
    fun searchWords_splitsOnAnythingButLettersAndDigits() {
        assertEquals(listOf("summer", "of", "69"), TagNormalizer.searchWords("Summer of '69"))
        assertEquals(listOf("don", "t", "stop"), TagNormalizer.searchWords("Don't  stop!"))
        assertEquals(emptyList<String>(), TagNormalizer.searchWords("  -- "))
    }

    /** Keys and ids mustn't depend on the phone's language: Turkish lowercases "I" to "ı". */
    @Test
    fun keys_ignoreThePhonesLanguage() {
        val default = java.util.Locale.getDefault()
        val english = Triple(TagNormalizer.sortKey("IRIS"), TagNormalizer.identity("IRIS"), TagNormalizer.searchKey("IRIS"))
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"))
            assertEquals(english, Triple(TagNormalizer.sortKey("IRIS"), TagNormalizer.identity("IRIS"), TagNormalizer.searchKey("IRIS")))
            assertEquals("iris", TagNormalizer.searchKey("IRIS"))
        } finally {
            java.util.Locale.setDefault(default)
        }
    }
}
