package com.gregmking.refrain.library.model

import java.text.Normalizer
import java.util.Locale

/**
 * Pure functions that turn raw, messy tag values into clean, sortable library data.
 * No Android dependencies, so all of this is covered by plain JVM unit tests.
 */
object TagNormalizer {

    const val UNKNOWN_ARTIST = "Unknown artist"
    const val UNKNOWN_ALBUM = "Unknown album"
    const val VARIOUS_ARTISTS = "Various Artists"

    private val whitespace = Regex("\\s+")
    private val leadingDigits = Regex("^(\\d{1,4})")
    private val leadingYear = Regex("^(\\d{4})")
    private val bracketedYear = Regex("[(\\[](\\d{4})[)\\]]")
    private val leadingTrackPrefix = Regex("^\\s*\\d{1,3}\\s*[-._)]\\s*")
    private val trailingYear = Regex("\\s*[(\\[]\\d{4}[)\\]]\\s*$")
    private val leadingArticle = Regex("^(the|a|an)\\s+", RegexOption.IGNORE_CASE)
    private val leadingSymbols = Regex("^[^\\p{L}\\p{N}]+")
    private val allMarks = Regex("\\p{M}+")
    private val combiningMarks = Regex("\\p{Mn}+")
    private val nonWordChars = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    private val nonAlphaNum = Regex("[^\\p{L}\\p{N}]+")

    /** Trims and collapses blank values (including "<unknown>", which MediaStore uses) to null. */
    fun clean(value: String?): String? {
        val v = value?.trim()?.replace(whitespace, " ") ?: return null
        if (v.isEmpty() || v.equals("<unknown>", ignoreCase = true)) return null
        return v
    }

    /** "3", "03", "3/12", " 3 / 12 " -> 3. Returns null for anything without a leading number. */
    fun parseNumber(value: String?): Int? {
        val v = clean(value) ?: return null
        return leadingDigits.find(v)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    }

    /** "1987", "1987-05-01", "19870501", "1987-05-01T00:00:00Z" -> 1987. */
    fun parseYear(value: String?): Int? {
        val v = clean(value) ?: return null
        val year = leadingYear.find(v)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return year.takeIf { it in 1000..2999 }
    }

    /** A year written in a folder name, e.g. "A Momentary Lapse of Reason (1987)" -> 1987. */
    fun yearFromFolderName(folder: String?): Int? {
        val v = folder ?: return null
        val match = bracketedYear.findAll(v).lastOrNull() ?: return null
        return match.groupValues[1].toInt().takeIf { it in 1000..2999 }
    }

    /** "01 - Signs of Life.mp3" -> "Signs of Life"; "track.flac" -> "track". */
    fun titleFromFileName(fileName: String): String {
        val base = fileName.substringBeforeLast('.', fileName)
        val stripped = base.replace(leadingTrackPrefix, "")
        return clean(stripped) ?: clean(base) ?: fileName
    }

    /** The last folder of a relative path: "Music/Pink Floyd/Animals (1977)/" -> "Animals (1977)". */
    fun lastFolder(relativePath: String): String? =
        relativePath.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }

    /** Folder name without a trailing "(1977)"-style year, for use as an album fallback. */
    fun albumFromFolderName(folder: String): String =
        clean(folder.replace(trailingYear, "")) ?: folder

    /** Prefix that sorts after every letter in SQLite's binary collation (UTF-8 EF BF BF). */
    private const val AFTER_LETTERS = "\uFFFF"

    /**
     * Sort key, matching how Google's and Apple's music apps order names:
     * leading punctuation and an English article are ignored, accents are stripped, case is folded,
     * and names that start with a digit (or are only symbols) go after Z.
     * "The Beatles" -> "beatles", "\"Neutralization\"" -> "neutralization", "10,000 Days" -> after Z.
     */
    fun sortKey(name: String): String {
        val trimmed = name.trim()
        val noSymbols = trimmed.replace(leadingSymbols, "").ifBlank { trimmed }
        val noArticle = noSymbols.replace(leadingArticle, "").ifBlank { noSymbols }
        val decomposed = Normalizer.normalize(noArticle, Normalizer.Form.NFD)
        val key = decomposed.replace(allMarks, "").lowercase(Locale.ROOT)
        // Numbers and all-symbol names ("*#..") go in the "#" section after Z, like Google's and Apple's apps.
        return if (key.firstOrNull()?.isLetter() == true) key else AFTER_LETTERS + key
    }

    /** Stable 64-bit id from a string (FNV-1a), so ids survive rescans and reinstalls. */
    fun stableId(key: String): Long {
        var hash = -0x340d631b7bdddcdbL // FNV offset basis
        for (ch in key) {
            hash = hash xor ch.code.toLong()
            hash *= 0x100000001b3L // FNV prime
        }
        return hash
    }

    /**
     * Text as search compares it: lowercase, accents removed ("Ólafur" -> "olafur", "Ça" -> "ca").
     * The search index stores names this way and queries are folded the same.
     */
    fun searchKey(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(combiningMarks, "").lowercase(Locale.ROOT)

    /**
     * A search query's words, each folded by [searchKey]: "Dark Sid" -> ["dark", "sid"]. Marks
     * that remain (the vowel signs of Hindi, Tamil and other scripts) belong to their word.
     */
    fun searchWords(query: String): List<String> =
        searchKey(query).split(nonWordChars).filter { it.isNotEmpty() }

    /**
     * Case- and accent-insensitive identity used when grouping (not for display). Punctuation is
     * ignored, except in a name that's nothing but punctuation ("!!!", "???"): those stay as
     * they are, rather than all becoming "" and merging into one.
     */
    fun identity(name: String): String {
        val key = sortKey(name).removePrefix(AFTER_LETTERS)
        return key.replace(nonAlphaNum, " ").trim().ifEmpty { key.trim() }
    }
}
