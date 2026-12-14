package com.gregmking.refrain.library.model

import java.util.Locale

/**
 * Ways to recognise a song again when MediaStore gives it a new id (the file was copied back,
 * or the phone re-indexed its storage), so likes, plays and playlists can follow it.
 */
object SongKeys {
    /** Where the file is: its folder and name, ignoring case as Android's storage does. */
    fun path(relativePath: String, fileName: String): String =
        (relativePath.trimEnd('/') + "/" + fileName).lowercase(Locale.ROOT)

    /**
     * What it is, for a file renamed in the same folder: its folder, title, artist, album and
     * length in whole seconds. Kept to one folder so a copy of the album elsewhere (or on a card
     * that's out for now) doesn't take over a song that's only missing.
     */
    fun tags(relativePath: String, title: String, artist: String, album: String, durationMs: Long): String =
        listOf(
            relativePath.trimEnd('/').lowercase(Locale.ROOT),
            TagNormalizer.searchKey(title),
            TagNormalizer.searchKey(artist),
            TagNormalizer.searchKey(album),
            ((durationMs + 500) / 1000).toString(),
        ).joinToString("\u001F")
}
