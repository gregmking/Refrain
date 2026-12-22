package com.gregmking.refrain.library.model

import com.gregmking.refrain.library.db.SongEntity
import java.util.Locale

data class Genre(val id: Long, val name: String, val songs: List<SongEntity>)

/** A genre as the genre list shows it: its size and the album whose cover stands for it. */
data class GenreSummary(val id: Long, val name: String, val songCount: Int, val coverAlbumId: Long?)

/**
 * Genres from the genre tag. A tag can hold several, separated by ";" (or the null and "|"
 * separators some taggers write); "/" isn't split on, since names like "Hip-Hop/Rap" use it.
 * Spelling differences in case and spacing count as the same genre.
 */
object Genres {
    private val numeric = Regex("^\\((\\d+)\\)")

    fun split(raw: String?): List<String> = raw.orEmpty()
        .split(';', '\u0000', '|')
        .map { it.replace(numeric, "").trim().replace(Regex("\\s+"), " ") }
        .filter { it.isNotEmpty() && it.any(Char::isLetter) }
        .distinctBy { it.lowercase(Locale.ROOT) }

    fun id(name: String): Long = TagNormalizer.stableId("genre:" + name.lowercase(Locale.ROOT))

    /** Every genre, by name, each with its songs by artist, album and track. */
    fun all(songs: List<SongEntity>): List<Genre> {
        val names = HashMap<String, String>()
        val members = HashMap<String, MutableList<SongEntity>>()
        for (s in songs) for (g in split(s.genre)) {
            val key = g.lowercase(Locale.ROOT)
            names.putIfAbsent(key, g)
            members.getOrPut(key) { ArrayList() } += s
        }
        return members.map { (key, list) -> Genre(id(key), names.getValue(key), Sorting.songs(list, SongSort.Album)) }
            .sortedBy { TagNormalizer.sortKey(it.name) }
    }

    /**
     * Every genre, by name, with how many songs it has and the album its first song (in [all]'s
     * order) comes from: what the genre list needs, without sorting every genre's songs.
     */
    fun summaries(songs: List<SongEntity>): List<GenreSummary> {
        val names = HashMap<String, String>()
        val counts = HashMap<String, Int>()
        val firsts = HashMap<String, SongEntity>()
        // An album's sort key once per album, not once per song per genre.
        val albumKeys = HashMap<Long, String>()
        val order = compareBy<SongEntity>(
            { albumKeys.getOrPut(it.albumId) { TagNormalizer.sortKey(it.album) } },
            { it.albumId }, { it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE }, { it.sortTitle },
        )
        for (s in songs) for (g in split(s.genre)) {
            val key = g.lowercase(Locale.ROOT)
            names.putIfAbsent(key, g)
            counts[key] = (counts[key] ?: 0) + 1
            val first = firsts[key]
            if (first == null || order.compare(s, first) < 0) firsts[key] = s
        }
        return counts.map { (key, n) -> GenreSummary(id(key), names.getValue(key), n, firsts[key]?.albumId) }
            .sortedBy { TagNormalizer.sortKey(it.name) }
    }

    /** One genre and its songs, without grouping or sorting any other genre. */
    fun one(songs: List<SongEntity>, id: Long): Genre? {
        var name: String? = null
        val members = ArrayList<SongEntity>()
        for (s in songs) {
            var matched = false
            for (g in split(s.genre)) {
                if (id(g) == id) {
                    if (name == null) name = g
                    matched = true
                }
            }
            if (matched) members += s
        }
        val found = name ?: return null
        return Genre(id, found, Sorting.songs(members, SongSort.Album))
    }

    /** A genre's name as [one] gives it, without collecting or sorting its songs. */
    fun nameOf(songs: List<SongEntity>, id: Long): String? {
        for (s in songs) for (g in split(s.genre)) if (id(g) == id) return g
        return null
    }

    /** Number of distinct genres across raw genre tags, without building or sorting song lists. */
    fun count(rawGenres: Collection<String>): Int {
        val seen = HashSet<String>()
        for (raw in rawGenres) for (g in split(raw)) seen += g.lowercase(Locale.ROOT)
        return seen.size
    }
}

/** A subfolder: [coverAlbumId] is the album of the first song it plays, for its cover. */
data class FolderEntry(val path: String, val name: String, val songCount: Int, val coverAlbumId: Long? = null)

/** One folder's contents: its subfolders (with every song below each) and the songs directly in it. */
data class FolderListing(val folders: List<FolderEntry>, val songs: List<SongEntity>)

/**
 * Folders as the files are laid out, from each song's relative path ("Music/Band/Album/").
 * The root is "".
 */
object Folders {
    fun id(path: String): Long = TagNormalizer.stableId("folder:$path")

    private fun normalize(relativePath: String): String = relativePath.trimStart('/')

    fun list(songs: List<SongEntity>, path: String): FolderListing {
        val counts = HashMap<String, Int>()
        val firsts = HashMap<String, SongEntity>()
        val here = ArrayList<SongEntity>()
        for (s in songs) {
            val rel = normalize(s.relativePath)
            if (rel == path) here += s
            else if (rel.startsWith(path)) {
                val child = path + rel.substring(path.length).substringBefore('/') + "/"
                counts[child] = (counts[child] ?: 0) + 1
                firsts.merge(child, s) { a, b -> if (playOrder.compare(b, a) < 0) b else a }
            }
        }
        val folders = counts.map { (p, n) -> FolderEntry(p, name(p), n, firsts[p]?.albumId) }.sortedBy { TagNormalizer.sortKey(it.name) }
        return FolderListing(folders, sortedInFolder(here))
    }

    /** Every song in [path] and below, folder by folder. */
    fun songsUnder(songs: List<SongEntity>, path: String): List<SongEntity> =
        songs.filter { normalize(it.relativePath).startsWith(path) }
            .groupBy { normalize(it.relativePath) }
            .toSortedMap(compareBy<String> { it.lowercase(Locale.ROOT) }.thenBy { it })
            .values.flatMap(::sortedInFolder)

    /** The folder an [id] stands for, if any song is in it or below. */
    fun pathOf(songs: List<SongEntity>, id: Long): String? {
        if (id == id("")) return ""
        val seen = HashSet<String>()
        for (s in songs) {
            var p = normalize(s.relativePath)
            while (p.isNotEmpty() && seen.add(p)) {
                if (id(p) == id) return p
                p = p.dropLast(1).substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            }
        }
        return null
    }

    /** Where browsing starts: the top, or below it while there's only a single folder and no songs. */
    fun top(songs: List<SongEntity>): String {
        var path = ""
        while (true) {
            val here = list(songs, path)
            if (here.folders.size != 1 || here.songs.isNotEmpty()) return path
            path = here.folders.single().path
        }
    }

    fun name(path: String): String = path.trimEnd('/').substringAfterLast('/')

    /** The first song [songsUnder] would play, from any list of songs: for a folder's cover. */
    fun firstSong(songs: List<SongEntity>): SongEntity? = songs.minWithOrNull(playOrder)

    /** [songsUnder]'s order without grouping: folder by folder, then as [sortedInFolder]. */
    private val playOrder = compareBy<SongEntity>({ normalize(it.relativePath).lowercase(Locale.ROOT) }, { normalize(it.relativePath) })
        .thenBy { it.discNo ?: 1 }.thenBy { it.trackNo ?: Int.MAX_VALUE }.thenBy { it.fileName.lowercase(Locale.ROOT) }

    /** Track order where the tags have it, then file name, as a file manager would list them. */
    private fun sortedInFolder(list: List<SongEntity>) =
        list.sortedWith(compareBy<SongEntity>({ it.discNo ?: 1 }, { it.trackNo ?: Int.MAX_VALUE }, { it.fileName.lowercase(Locale.ROOT) }))
}
