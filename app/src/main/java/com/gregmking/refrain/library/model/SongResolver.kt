package com.gregmking.refrain.library.model

/** Raw tag values from one source (the file itself, or MediaStore's copy). All nullable, all untrusted. */
data class RawTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val track: String? = null,
    val disc: String? = null,
    val year: String? = null,
    val date: String? = null,
)

data class ResolvedTags(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtistTag: String?,
    val trackNo: Int?,
    val discNo: Int?,
    val year: Int?,
)

/**
 * Picks the best value for each field: the file's own tags first, then MediaStore's copy,
 * then the file and folder names.
 */
object SongResolver {
    fun resolve(file: RawTags, store: RawTags, fileName: String, relativePath: String): ResolvedTags {
        val folder = TagNormalizer.lastFolder(relativePath)
        fun pick(a: String?, b: String?) = TagNormalizer.clean(a) ?: TagNormalizer.clean(b)
        // For untagged files MediaStore fills in the file name as the title and the folder name as
        // the album. Those aren't real tags, so ignore them and use our own cleaner fallbacks.
        val storeTitle = store.title.takeUnless { it == fileName.substringBeforeLast('.', fileName) }
        val storeAlbum = store.album.takeUnless { it != null && it == folder }
        return ResolvedTags(
            title = pick(file.title, storeTitle) ?: TagNormalizer.titleFromFileName(fileName),
            artist = pick(file.artist, store.artist) ?: TagNormalizer.UNKNOWN_ARTIST,
            album = pick(file.album, storeAlbum)
                ?: folder?.let(TagNormalizer::albumFromFolderName)
                ?: TagNormalizer.UNKNOWN_ALBUM,
            albumArtistTag = pick(file.albumArtist, store.albumArtist),
            trackNo = TagNormalizer.parseNumber(file.track) ?: TagNormalizer.parseNumber(store.track),
            discNo = TagNormalizer.parseNumber(file.disc) ?: TagNormalizer.parseNumber(store.disc),
            year = TagNormalizer.parseYear(file.year) ?: TagNormalizer.parseYear(file.date)
                ?: TagNormalizer.parseYear(store.year) ?: TagNormalizer.yearFromFolderName(folder),
        )
    }
}
