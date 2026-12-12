package com.gregmking.tune.library.scan

import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.gregmking.tune.library.db.AlbumEntity
import com.gregmking.tune.library.db.ArtistEntity
import com.gregmking.tune.library.db.FolderEntity
import com.gregmking.tune.library.db.SearchEntry
import com.gregmking.tune.library.db.SongEntity
import com.gregmking.tune.library.db.TuneDatabase
import com.gregmking.tune.library.model.AlbumGrouping
import com.gregmking.tune.library.model.FolderRules
import com.gregmking.tune.library.model.GroupingInput
import com.gregmking.tune.library.model.SongResolver
import com.gregmking.tune.library.model.TagNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    private val db: TuneDatabase,
    private val source: MediaStoreSource,
    private val tags: TagReader,
    private val art: ArtworkStore,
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
            val rows = source.queryAll()

            // 1. Folders: keep the user's choices, add newly seen folders with the default.
            val enabled = updateFolders(rows)

            // 2. Diff against what's stored.
            val wanted = rows.filter { FolderRules.folderKey(it.relativePath) in enabled }
            val stored = db.songs().fingerprints().associateBy { it.id }
            val toRead = if (full) wanted else wanted.filter { row ->
                val old = stored[row.id]
                old == null || old.dateModified != row.dateModified || old.size != row.size
            }
            val wantedIds = wanted.mapTo(HashSet()) { it.id }
            val removed = stored.keys.filter { it !in wantedIds }
            val added = toRead.count { it.id !in stored }

            // 3. Read tags for new and changed files, 4 at a time.
            val t0 = System.currentTimeMillis()
            val read = readTags(toRead)
            val t1 = System.currentTimeMillis()

            // 4. Write songs, then rebuild albums / artists / search from the full song table.
            db.withTransaction {
                removed.chunked(900).forEach { db.songs().deleteByIds(it) }
                read.chunked(500).forEach { db.songs().upsertAll(it) }
                if (read.isNotEmpty() || removed.isNotEmpty()) rebuildAggregates()
            }

            val t2 = System.currentTimeMillis()
            // Songs, albums and artists are browsable now; artwork fills in from here.
            onIndexed()
            // 5. Artwork for albums that need it.
            extractArtwork(full)
            Log.i(TAG, "Timing: query+diff=${t0 - started}ms tags=${t1 - t0}ms db=${t2 - t1}ms art=${System.currentTimeMillis() - t2}ms")

            ScanResult(added, toRead.size - added, removed.size, wanted.size, System.currentTimeMillis() - started)
                .also { Log.i(TAG, "Scan done: $it") }
        } finally {
            _state.value = ScanState.Idle
        }
    }

    /** First run: find the folders that contain audio, without reading any files yet. */
    suspend fun discoverFolders() = withContext(Dispatchers.IO) {
        updateFolders(source.queryAll())
    }

    private suspend fun updateFolders(rows: List<AudioRow>): Set<String> {
        val counts = rows.groupingBy { FolderRules.folderKey(it.relativePath) }.eachCount()
        val known = db.folders().getAll().associateBy { it.path }
        val folders = counts.map { (path, count) ->
            FolderEntity(path, known[path]?.enabled ?: FolderRules.enabledByDefault(path), count)
        }
        db.folders().upsertAll(folders)
        db.folders().deleteAllExcept(folders.map { it.path })
        return folders.filter { it.enabled }.mapTo(HashSet()) { it.path }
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

    private suspend fun rebuildAggregates() {
        val songs = db.songs().getAll()
        val previousArt = db.albums().getAll().associate { it.id to it.artKey }
        val byId = songs.associateBy { it.id }
        val groups = AlbumGrouping.group(
            songs.map { GroupingInput(it.id, it.relativePath, it.album, it.albumArtistTag, it.artist) },
        )

        val updatedSongs = ArrayList<SongEntity>(songs.size)
        val albums = groups.map { g ->
            val members = g.songIds.map { byId.getValue(it) }
            members.forEach { updatedSongs += it.copy(albumId = g.albumId, artistId = g.artistId) }
            AlbumEntity(
                id = g.albumId,
                title = g.title,
                sortTitle = TagNormalizer.sortKey(g.title),
                artistId = g.artistId,
                artistName = g.displayArtist,
                year = members.mapNotNull { it.year }.maxOrNull(),
                songCount = members.size,
                durationMs = members.sumOf { it.durationMs },
                artKey = previousArt[g.albumId],
                seedColor = null,
            )
        }
        val artists = albums.groupBy { it.artistId }.map { (id, list) ->
            ArtistEntity(
                id = id,
                name = list.first().artistName,
                sortName = TagNormalizer.sortKey(list.first().artistName),
                albumCount = list.size,
                songCount = list.sumOf { it.songCount },
                artKey = null,
            )
        }

        updatedSongs.chunked(500).forEach { db.songs().upsertAll(it) }
        db.albums().deleteAll()
        albums.chunked(500).forEach { db.albums().upsertAll(it) }
        db.artists().deleteAll()
        db.artists().upsertAll(artists)
        db.artists().refreshArt()

        var row = 1
        val entries = buildList {
            artists.forEach { add(SearchEntry(row++, it.name, "artist", it.id)) }
            albums.forEach { add(SearchEntry(row++, "${it.title} ${it.artistName}", "album", it.id)) }
            updatedSongs.forEach { add(SearchEntry(row++, "${it.title} ${it.artist}", "song", it.id)) }
        }
        db.search().clear()
        entries.chunked(500).forEach { db.search().insertAll(it) }
    }

    private suspend fun extractArtwork(refreshAll: Boolean) = coroutineScope {
        val albums = db.albums().getAll()
        val pending = if (refreshAll) albums else albums.filter { it.artKey == null }
        if (pending.isNotEmpty()) {
            val songsByAlbum = db.songs().getAll().groupBy { it.albumId }
            val done = AtomicInteger(0)
            _state.value = ScanState.Artwork(0, pending.size)
            // Batches, so lists update in visible steps instead of re-querying after every album.
            pending.chunked(48).forEach { batch ->
                val results = batch.map { album ->
                    async(artDispatcher) {
                        val first = songsByAlbum[album.id]
                            ?.minWithOrNull(compareBy({ it.discNo ?: 0 }, { it.trackNo ?: 0 }))
                        val key = first?.let { art.extract(Uri.parse(it.uri)) }
                        _state.value = ScanState.Artwork(done.incrementAndGet(), pending.size)
                        album to key
                    }
                }.awaitAll()
                val changed = results.filter { (album, key) -> key != album.artKey }
                if (changed.isNotEmpty()) {
                    db.withTransaction {
                        changed.forEach { (album, key) -> db.albums().setArt(album.id, key) }
                        db.artists().refreshArt()
                    }
                }
            }
        }
        art.prune(db.albums().getAll().mapNotNull { it.artKey }.toSet())
    }

    private val artDispatcher = Dispatchers.IO.limitedParallelism(4)

    private companion object { const val TAG = "LibraryScanner" }
}
