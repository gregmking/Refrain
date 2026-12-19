package com.gregmking.refrain.feature.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/** Snapshot of the title, artist and album block so AnimatedContent crossfades cleanly on track changes. */
internal data class TrackHeading(
    val songId: String?,
    val title: String,
    val artist: String,
    val artistId: Long?,
    val album: String,
    val albumId: Long?,
)

/**
 * "Artist · Album" under the title, each a link to its page when it's in the library. One line
 * that's cut short at its end, so a long line loses the album's name before the artist's.
 */
internal fun byline(
    heading: TrackHeading,
    separator: Color,
    pressed: Color,
    onArtist: (Long) -> Unit,
    onAlbum: (Long) -> Unit,
): AnnotatedString = buildAnnotatedString {
    val styles = TextLinkStyles(pressedStyle = SpanStyle(background = pressed))
    fun part(text: String, id: Long?, open: (Long) -> Unit) {
        if (id == null) append(text) else withLink(LinkAnnotation.Clickable(text, styles) { open(id) }) { append(text) }
    }
    if (heading.artist.isNotEmpty()) part(heading.artist, heading.artistId, onArtist)
    if (heading.artist.isNotEmpty() && heading.album.isNotEmpty()) withStyle(SpanStyle(color = separator)) { append(" · ") }
    if (heading.album.isNotEmpty()) part(heading.album, heading.albumId, onAlbum)
}
