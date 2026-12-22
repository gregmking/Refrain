package com.gregmking.refrain.feature.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {
    @Test fun parsesCentisecondsMillisecondsAndNoFraction() {
        val lines = Lrc.parse("[00:01.50]a\n[00:02.250]b\n[01:03]c")!!
        assertEquals(listOf(1_500L, 2_250L, 63_000L), lines.map { it.timeMs })
        assertEquals(listOf("a", "b", "c"), lines.map { it.text })
    }

    @Test fun repeatsLinesWithSeveralTimestampsAndSorts() {
        val lines = Lrc.parse("[00:10.00][00:02.00]chorus\n[00:05.00]verse")!!
        assertEquals(listOf(2_000L, 5_000L, 10_000L), lines.map { it.timeMs })
        assertEquals("chorus", lines.first().text)
    }

    @Test fun ignoresTagsAndAppliesOffset() {
        val lines = Lrc.parse("[ar:Someone]\n[offset:+500]\n[00:01.00]x")!!
        assertEquals(1, lines.size)
        assertEquals(500L, lines.single().timeMs)
    }

    @Test fun keepsEmptyLinesAsBreaks() {
        val lines = Lrc.parse("[00:01.00]x\n[00:04.00]\n[00:06.00]y")!!
        assertEquals("", lines[1].text)
    }

    @Test fun plainTextIsNotSynced() {
        assertNull(Lrc.parse("just\nwords"))
        val lyrics = Lrc.lyricsOf("\njust\nwords\n\n")
        assertTrue(lyrics is Lyrics.Plain)
        assertEquals(listOf("just", "words"), (lyrics as Lyrics.Plain).lines)
    }

    @Test fun activeIndexIsTheLastStartedLine() {
        val lines = Lrc.parse("[00:01.00]a\n[00:03.00]b\n[00:05.00]c")!!
        assertEquals(-1, Lrc.activeIndex(lines, 500))
        assertEquals(0, Lrc.activeIndex(lines, 1_000))
        assertEquals(1, Lrc.activeIndex(lines, 4_999))
        assertEquals(2, Lrc.activeIndex(lines, 60_000))
    }

    @Test fun survivesAnAbsurdOffset() {
        val lines = Lrc.parse("[offset:99999999999999999999999]\n[00:01.00]x")!!
        assertEquals(1_000L, lines.single().timeMs) // too large to be real: ignored
    }

    @Test fun readsTheFirstLineBehindAByteOrderMark() {
        val lines = Lrc.parse("\uFEFF[00:01.00]first\n[00:02.00]second")!!
        assertEquals(listOf("first", "second"), lines.map { it.text })
    }

    @Test fun acceptsSpacesBetweenTimestamps() {
        val lines = Lrc.parse("[00:10.00] [00:20.00] chorus")!!
        assertEquals(listOf(10_000L, 20_000L), lines.map { it.timeMs })
        assertEquals("chorus", lines.first().text)
    }

    @Test fun dropsEnhancedWordTimestamps() {
        val line = Lrc.parse("[00:01.00]<00:01.00> Hello <00:01.50> world")!!.single()
        assertEquals("Hello world", line.text)
    }

    @Test fun readsLineBehindBomAndLeadingSpaces() {
        val lines = Lrc.parse("\uFEFF  [00:05.00]first\n[00:08.00]second")!!
        assertEquals(listOf(5_000L, 8_000L), lines.map { it.timeMs })
        assertEquals(listOf("first", "second"), lines.map { it.text })
        val plain = Lrc.lyricsOf("\uFEFF  just words") as Lyrics.Plain
        assertEquals(listOf("just words"), plain.lines)
    }

    @Test fun appliesOffsetDeclaredAfterLyricLines() {
        val lines = Lrc.parse("[00:05.00]first\n[00:10.00]second\n[offset:+500]")!!
        assertEquals(listOf(4_500L, 9_500L), lines.map { it.timeMs })
    }
}
