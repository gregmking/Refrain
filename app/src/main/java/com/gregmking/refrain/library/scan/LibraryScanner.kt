package com.gregmking.refrain.library.scan

import android.util.Log
import androidx.core.net.toUri
import androidx.room.withTransaction
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.db.SongKeyEntity
import com.gregmking.refrain.library.model.FolderRules
import com.gregmking.refrain.library.model.SongKeys
import com.gregmking.refrain.library.model.SongResolver
import com.gregmking.refrain.library.model.TagNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ScanState {
    data object Idle : ScanState
    data class ReadingTags(val done: Int, val total: Int) : ScanState
    data class Artwork(val done: Int, val total: Int) : ScanState
}

data class ScanResult(val added: Int, val changed: Int, val removed: Int, val total: Int, val millis: Long)

/**
 * The library pipeline: MediaStore -> diff -> read tags (changed files only) -> group into
 * albums and artists -> one transaction -> artwork. Safe to run often: an unchanged library
 * costs one MediaStore query and a diff.
 */
@Singleton
class LibraryScanner @Inject constructor(
    private val db: RefrainDatabase,
    private val source: MediaStoreSource,
    private val tags: TagReader,
    private val art: ArtworkStore,
    private val pendingFolders: PendingFolderChoices,
) {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()

    /**
     * @param full manual Rescan: re-read every file's tags and re-extract every cover, for files
     *   that were retagged without their modified date changing.
     */
    suspend fun scan(full: Boolean = false, onIndexed: suspend () -> Unit = {}): ScanResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        try {
            val rows = queryChecked()

            // 1. Folders: keep the user's choices, add newly seen folders with the default.
            val enabled = updateFolders(rows)

            // 2. Diff against what's stored.
            val wanted = rows.filter { FolderRules.folderKey(it.relativePath) in enabled }
            val stored = db.songs().fingerprints().associateBy { it.id }
            val toRead = if (full) wanted else wanted.filter { row ->
                val old = stored[row.id]
                old == null || old.dateModified != row.dateModified || old.size != row.size ||
                    old.durationMs != row.durationMs ||
                    // Moved or renamed: the id stays, but the path, folder and file-name title change.
                    old.relativePath != row.relativePath || old.fileName != row.fileName
            }
            // Songs stored before dates added, genres or volume-specific URIs were kept just get those.
            val readIds = toRead.mapTo(HashSet()) { it.id }
            val newStoreFields = wanted.filter { row ->
                row.id !in readIds && stored[row.id]?.let {
                    it.dateAdded != row.dateAdded || it.genre != row.genre || it.uri != row.uri.toString()
                } == true
            }
            val wantedIds = wanted.mapTo(HashSet()) { it.id }
            val removed = stored.keys.filter { it !in wantedIds }
            val added = toRead.count { it.id !in stored }

            // 3. Read tags for new and changed files, 4 at a time.
            val t0 = System.currentTimeMillis()
            val read = readTags(toRead)
            val t1 = System.currentTimeMillis()

            // 4. Regroup in memory, then write only the rows that differ from what's stored, so a
            //    scan that changes one song doesn't rewrite (and wake every screen observing) the
            //    whole library.
            var touchedAlbums: Set<Long> = emptySet()
            db.withTransaction {
                newStoreFields.forEach { db.songs().setStoreFields(it.id, it.dateAdded, it.genre, it.uri.toString()) }
                if (read.isNotEmpty() || removed.isNotEmpty()) touchedAlbums = applyChanges(read, removed)
            }

            val t2 = System.currentTimeMillis()
            // Songs, albums and artists are browsable now; artwork fills in from here.
            onIndexed()
            // 5. Artwork for albums that need it.
            extractArtwork(full, touchedAlbums)
            Log.i(TAG, "Timing: query+diff=${t0 - started}ms tags=${t1 - t0}ms db=${t2 - t1}ms art=${System.currentTimeMillis() - t2}ms")

            ScanResult(added, toRead.size - added, removed.size, wanted.size, System.currentTimeMillis() - started)
                .also { Log.i(TAG, "Scan done: $it") }
        } finally {
            _state.value = ScanState.Idle
        }
    }

    /**
     * MediaStore's files. An empty answer while songs are stored is asked again a few seconds
     * later before it's believed: just after boot or a storage hiccup MediaStore can briefly list
     * nothing, and taking that at its word would empty the library and the folder choices.
     */
    private suspend fun queryChecked(): List<AudioRow> {
        val rows = source.queryAll()
        if (rows.isNotEmpty() || db.songs().count() == 0) return rows
        delay(EMPTY_RECHECK_MS)
        return source.queryAll()
    }

    /** First run: find the folders that contain audio, without reading any files yet. */
    suspend fun discoverFolders() = withContext(Dispatchers.IO) {
        updateFolders(source.queryAll())
    }

    /**
     * In one transaction, so a folder the user switches on or off while a scan runs keeps that
     * choice: the switch lands either before this reads the folders or after it writes them.
     */
    private suspend fun updateFolders(rows: List<AudioRow>): Set<String> {
        val pending = pendingFolders.pendingFolders()
        val taken = HashSet<String>()
        val enabled = db.withTransaction {
            val counts = rows.groupingBy { FolderRules.folderKey(it.relativePath) }.eachCount()
            val known = db.folders().getAll().associateBy { it.path }
            val folders = counts.map { (path, count) ->
                // A folder new to this phone takes the switch a restored backup had for it.
                val on = known[path]?.enabled ?: pending[path]?.also { taken.add(path) } ?: FolderRules.enabledByDefault(path)
                FolderEntity(path, on, count)
            }
            // A folder with no currently indexed files may return later (for instance on an
            // ejected SD card). Keep its switch, but set its count to zero so it is hidden in
            // the folder picker until it returns. Only write rows that actually changed.
            val absent = known.values.filter { it.path !in counts && it.audioCount != 0 }
                .map { it.copy(audioCount = 0) }
            db.folders().upsertAll(folders.filter { known[it.path] != it } + absent)
            folders.filter { it.enabled }.mapTo(HashSet()) { it.path }
        }
        if (taken.isNotEmpty()) pendingFolders.forgetPendingFolders(taken)
        return enabled
    }

    private suspend fun readTags(rows: List<AudioRow>): List<SongEntity> = coroutineScope {
        if (rows.isEmpty()) return@coroutineScope emptyList()
        val done = AtomicInteger(0)
        _state.value = ScanState.ReadingTags(0, rows.size)
        val io = Dispatchers.IO.limitedParallelism(6)
        rows.chunked(50).map { chunk ->
            async(io) {
                chunk.map { row ->
                    val t = SongResolver.resolve(tags.read(row.uri), row.storeTags, row.fileName, row.relativePath)
                    SongEntity(
                        id = row.id,
                        uri = row.uri.toString(),
                        folderKey = FolderRules.folderKey(row.relativePath),
                        relativePath = row.relativePath,
                        fileName = row.fileName,
                        dateModified = row.dateModified,
                        dateAdded = row.dateAdded,
                        genre = row.genre,
                        size = row.size,
                        mime = row.mime,
                        title = t.title,
                        sortTitle = TagNormalizer.sortKey(t.title),
                        artist = t.artist,
                        album = t.album,
                        albumArtistTag = t.albumArtistTag,
                        trackNo = t.trackNo,
                        discNo = t.discNo,
                        year = t.year,
                        durationMs = row.durationMs,
                    ).also { _state.value = ScanState.ReadingTags(done.incrementAndGet(), rows.size) }
                }
            }
        }.awaitAll().flatten()
    }

    private fun keyOf(s: SongEntity) = SongKeyEntity(
        s.id,
        SongKeys.path(s.relativePath, s.fileName),
        SongKeys.tags(s.relativePath, s.title, s.artist, s.album, s.durationMs),
    )

    /**
     * Albums and artists are grouped from the whole library, since one new song can move others
     * (a second artist turns an album into a compilation), but only the songs, albums, artists
     * and search entries that come out different from the stored ones are written or deleted.
     * Runs inside the caller's transaction.
     */
    internal suspend fun applyChanges(read: List<SongEntity>, removed: List<Long>): Set<Long> {
        val storedSongs = db.songs().getAll().associateBy { it.id }
        val gone = removed.toHashSet().apply { read.forEach { add(it.id) } }
        // In song id order, as grouping takes an album's title and artist name from its first song:
        // any other order could flip their spelling ("The Beatles" / "Beatles") between scans.
        val songs = (storedSongs.values.filter { it.id !in gone } + read).sortedBy { it.id }
        val storedAlbums = db.albums().getAll()
        val aggregates = Aggregates.build(songs, storedAlbums.associateBy { it.id })

        removed.chunked(900).forEach { db.songs().deleteByIds(it) }
        aggregates.songs.filter { storedSongs[it.id] != it }.chunked(500).forEach { db.songs().upsertAll(it) }
        if (read.isNotEmpty()) db.userData().upsertKeys(read.map(::keyOf))
        relinkSongs(db)

        upsertChanged(aggregates.albums, storedAlbums, { it.id }, db.albums()::deleteByIds, db.albums()::upsertAll)
        // Artist art isn't decided here: keep what's stored, and let refreshArt move it if needed.
        val storedArtists = db.artists().getAll()
        val storedArt = storedArtists.associate { it.id to it.artKey }
        val artists = aggregates.artists.map { it.copy(artKey = storedArt[it.id]) }
        upsertChanged(artists, storedArtists, { it.id }, db.artists()::deleteByIds, db.artists()::upsertAll)
        db.artists().refreshArt()

        // Search rows have no identity of their own: one per (kind, id). A stored row is kept if
        // its text is still right (and it's the first for its key); anything else is deleted, and
        // missing or changed entries are added under new rowids past the highest in use.
        val storedSearch = db.search().getAll()
        val wantedText = aggregates.search.associate { (it.kind to it.refId) to it.text }
        val kept = HashSet<Pair<String, Long>>()
        val stale = ArrayList<Int>()
        for (e in storedSearch) {
            val key = e.kind to e.refId
            if (wantedText[key] != e.text || !kept.add(key)) stale += e.rowId
        }
        stale.chunked(900).forEach { db.search().deleteByRowIds(it) }
        var row = (storedSearch.maxOfOrNull { it.rowId } ?: 0) + 1
        val fresh = aggregates.search.filter { (it.kind to it.refId) !in kept }.map { it.copy(rowId = row++) }
        fresh.chunked(500).forEach { db.search().insertAll(it) }

        val readIds = read.mapTo(HashSet()) { it.id }
        return buildSet {
            removed.forEach { id -> storedSongs[id]?.albumId?.let(::add) }
            read.forEach { s -> storedSongs[s.id]?.albumId?.let(::add) }
            aggregates.songs.forEach { s -> if (s.id in readIds) add(s.albumId) }
        }
    }

    /** Deletes stored rows that are no longer wanted and writes wanted rows that differ from storage. */
    private suspend fun <T> upsertChanged(
        wanted: List<T>,
        stored: List<T>,
        id: (T) -> Long,
        delete: suspend (List<Long>) -> Unit,
        upsert: suspend (List<T>) -> Unit,
    ) {
        val storedById = stored.associateBy(id)
        val wantedIds = wanted.mapTo(HashSet(), id)
        storedById.keys.filter { it !in wantedIds }.chunked(900).forEach { delete(it) }
        wanted.filter { storedById[id(it)] != it }.chunked(500).forEach { upsert(it) }
    }

    internal suspend fun extractArtwork(refreshAll: Boolean, touchedAlbums: Set<Long> = emptySet()) = coroutineScope {
        if (refreshAll) {
            coverlessAlbums.clear()
            greyCovers.clear()
        } else if (touchedAlbums.isNotEmpty()) {
            coverlessAlbums.removeAll(touchedAlbums)
        }
        val albums = db.albums().getAll()
        if (touchedAlbums.isNotEmpty()) {
            val liveIds = albums.mapTo(HashSet()) { it.id }
            coverlessAlbums.retainAll(liveIds)
        }
        val pending = if (refreshAll) albums else albums.filter {
            (it.artKey == null && it.id !in coverlessAlbums) || it.id in touchedAlbums
        }
        var anyArtChanged = false
        if (pending.isNotEmpty()) {
            val songsByAlbum = db.songs().getAll().groupBy { it.albumId }
            val done = AtomicInteger(0)
            _state.value = ScanState.Artwork(0, pending.size)
            // Batches, so lists update in visible steps instead of re-querying after every album.
            pending.chunked(48).forEach { batch ->
                val results = batch.map { album ->
                    async(artDispatcher) {
                        val tracks = songsByAlbum[album.id]
                            ?.sortedWith(compareBy({ it.discNo ?: 0 }, { it.trackNo ?: 0 }, { it.id }))
                            .orEmpty()
                        val key = tracks.firstNotNullOfOrNull { art.extract(it.uri.toUri()) }
                        if (key == null) coverlessAlbums.add(album.id) else coverlessAlbums.remove(album.id)
                        _state.value = ScanState.Artwork(done.incrementAndGet(), pending.size)
                        album to key
                    }
                }.awaitAll()
                val changed = results.filter { (album, key) -> key != album.artKey }
                if (changed.isNotEmpty()) {
                    anyArtChanged = true
                    db.withTransaction {
                        changed.forEach { (album, key) -> db.albums().setArt(album.id, key) }
                        db.artists().refreshArt()
                    }
                }
            }
        }
        if (refreshAll || anyArtChanged || touchedAlbums.isNotEmpty()) {
            art.prune(db.albums().getAll().mapNotNull { it.artKey }.toSet())
        }
        if (refreshAll || anyArtChanged || albums.any { it.artKey != null && it.seedColor == null && it.artKey !in greyCovers }) {
            computeSeeds()
        }
    }

    /**
     * Album color seeds for covers that don't have one yet. Covers without a usable color keep
     * null and are retried only when their art changes. Each distinct cover is read once.
     */
    private suspend fun computeSeeds() = coroutineScope {
        val pending = db.albums().getAll().filter { it.artKey != null && it.seedColor == null && it.artKey !in greyCovers }
        if (pending.isEmpty()) return@coroutineScope
        val started = System.currentTimeMillis()
        val seeds = pending.mapNotNull { it.artKey }.distinct().map { key ->
            async(artDispatcher) { key to art.seed(key) }
        }.awaitAll().toMap()
        greyCovers += seeds.filterValues { it == null }.keys
        db.withTransaction {
            pending.forEach { album -> seeds[album.artKey]?.let { db.albums().setSeed(album.id, it) } }
        }
        Log.i(TAG, "Seed colors: ${seeds.size} covers in ${System.currentTimeMillis() - started}ms")
    }

    /** Albums confirmed to have no cover art, so unchanged foreground scans don't re-probe them. */
    private val coverlessAlbums = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

    /** Covers with no usable color, so they aren't re-read on every scan of this process. */
    private val greyCovers = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val artDispatcher = Dispatchers.IO.limitedParallelism(4)

    private companion object {
        const val TAG = "LibraryScanner"
        const val EMPTY_RECHECK_MS = 5_000L
    }
}

/**
 * Songs that likes, plays or playlists still name but that are gone: if one came back under a
 * new id (same file path, or same tags in the same folder), move what named it to the new id.
 */
internal suspend fun relinkSongs(db: RefrainDatabase) {
    val user = db.userData()
    for (old in user.orphanKeys()) {
        val now = user.songsAtPath(old.pathKey).singleOrNull()
            ?: user.songsWithTags(old.tagKey).singleOrNull()
            ?: continue
        user.moveLike(old.songId, now)
        user.deleteLike(old.songId)
        user.movePlays(old.songId, now)
        user.movePlaylistPlaces(old.songId, now)
        user.deleteKey(old.songId)
        Log.i("LibraryScanner", "Relinked song ${old.songId} -> $now")
    }
    user.pruneKeys()
}
