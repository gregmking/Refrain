package com.gregmking.refrain.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.gregmking.refrain.di.ApplicationScope
import com.gregmking.refrain.library.db.AlbumEntity
import com.gregmking.refrain.library.db.ArtistEntity
import com.gregmking.refrain.library.db.FolderEntity
import com.gregmking.refrain.library.db.LibraryStats
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.db.SearchQuery
import com.gregmking.refrain.library.db.SongEntity
import com.gregmking.refrain.library.model.TagNormalizer
import com.gregmking.refrain.library.scan.ArtworkStore
import com.gregmking.refrain.library.scan.LibraryScanner
import com.gregmking.refrain.library.scan.MediaStoreSource
import com.gregmking.refrain.library.scan.ScanState
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The library's single entry point for the UI: observable data, the scan state,
 * folder choices, and automatic sync with the device's media.
 */
@OptIn(FlowPreview::class)
@Singleton
class LibraryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
    private val db: RefrainDatabase,
    private val scanner: LibraryScanner,
    private val source: MediaStoreSource,
    private val artwork: ArtworkStore,
    private val settings: SettingsRepository,
) {
    val artists: Flow<List<ArtistEntity>> = db.artists().observeAll()
    val albums: Flow<List<AlbumEntity>> = db.albums().observeAll()
    /**
     * Every song, read once and kept: the songs tab, genres and folders all start from it, so
     * opening one of them filters a list already in memory instead of reading the table again.
     */
    val songs: Flow<List<SongEntity>> = db.songs().observeAll().shareIn(scope, SharingStarted.Eagerly, replay = 1)
    val rawGenres: Flow<List<String>> = db.songs().observeGenres()
    val songsWithGenre: Flow<List<SongEntity>> = songs.map { all -> all.filter { !it.genre.isNullOrEmpty() } }
    val stats: Flow<LibraryStats> = db.songs().observeLibraryStats()
    val albumDatesAdded: Flow<Map<Long, Long>> = db.songs().observeAlbumDatesAdded()
        .map { rows -> rows.associate { it.albumId to it.dateAdded } }
    val folders: Flow<List<FolderEntity>> = db.folders().observePresent()
    val scanState: StateFlow<ScanState> = scanner.state
    val lastSyncedAt: Flow<Long?> = settings.lastSyncedAt

    /** Shared cover-art lookup map, built off the main thread so every screen has covers on frame 1. */
    val covers: StateFlow<Covers> = db.albums().observeArtKeys()
        .map { rows -> Covers(rows.associate { it.id to it.artKey }, ::smallArt) }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, Covers())

    /** Shared album color seed map, live, built off the main thread. */
    val seeds: StateFlow<Map<Long, Int>> = db.albums().observeSeedColors()
        .map { rows -> rows.associate { it.id to it.seedColor } }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun songsUnderFolder(path: String): Flow<List<SongEntity>> =
        if (path.isEmpty()) songs else songs.map { all -> all.filter { it.relativePath.startsWith(path) } }

    fun artist(id: Long): Flow<ArtistEntity?> = db.artists().observe(id)
    fun album(id: Long): Flow<AlbumEntity?> = db.albums().observe(id)
    fun albumsBy(artistId: Long): Flow<List<AlbumEntity>> = db.albums().observeForArtist(artistId)
    fun songsBy(artistId: Long): Flow<List<SongEntity>> = db.songs().observeForArtist(artistId)
    fun songsOn(albumId: Long): Flow<List<SongEntity>> = db.songs().observeForAlbum(albumId)
    suspend fun song(id: Long): SongEntity? = db.songs().byIds(listOf(id)).firstOrNull()

    /**
     * Search: every word must appear somewhere in the name, ignoring case and accents ("light"
     * finds "Lanternlight", "olafur" finds "Ólafur"). Names with a word starting with the first
     * word typed come first.
     */
    suspend fun search(query: String): SearchResults {
        val words = TagNormalizer.searchWords(query)
        if (words.isEmpty()) return SearchResults.Empty
        return SearchResults(
            artists = db.artists().search(SearchQuery.build(SearchQuery.Kind.Artist, words, 5)),
            albums = db.albums().search(SearchQuery.build(SearchQuery.Kind.Album, words, 20)),
            songs = db.songs().search(SearchQuery.build(SearchQuery.Kind.Song, words, 50)),
        )
    }

    /** First run: until the user has chosen folders and the first scan has indexed them. */
    val onboarded: Flow<Boolean> = settings.onboarded
    private val _setupScanStarted = MutableStateFlow(false)
    val setupScanStarted: StateFlow<Boolean> = _setupScanStarted.asStateFlow()
    private val _setupScanFailed = MutableStateFlow(false)
    val setupScanFailed: StateFlow<Boolean> = _setupScanFailed.asStateFlow()

    /** Called from the first-run folder step: index the chosen folders. */
    fun finishFolderSetup() {
        _setupScanFailed.value = false
        _setupScanStarted.value = true
        requests.trySend(Unit)
    }

    /** Return from a failed initial scan to the folder selection step. */
    fun cancelFolderSetup() {
        _setupScanFailed.value = false
        _setupScanStarted.value = false
    }

    private val _hasPermission = MutableStateFlow(checkPermission())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    /**
     * Scan requests; CONFLATED so a burst of file changes becomes one scan. Whether a manual
     * full rescan is waiting is kept apart in [fullPending], so a quick check that arrives after
     * it can't replace it.
     */
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val fullPending = AtomicBoolean(false)
    private var started = false

    fun smallArt(artKey: String?): File? = artKey?.let(artwork::small)
    fun largeArt(artKey: String?): File? = artKey?.let(artwork::large)

    /** Called once from Application.onCreate. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            // Process requests one at a time, so scans never overlap.
            // Installs from before onboarding existed have synced before: count them as set up.
            if (!settings.onboarded.first() && settings.lastSyncedAt.first() != null) settings.setOnboarded()
            for (request in requests) {
                if (!checkPermission()) continue
                val full = fullPending.getAndSet(false)
                val ready = settings.onboarded.first() || _setupScanStarted.value
                if (ready) _setupScanFailed.value = false
                runCatching {
                    if (ready) {
                        scanner.scan(full, onIndexed = { if (!settings.onboarded.first()) settings.setOnboarded() })
                    } else {
                        scanner.discoverFolders() // first run: just list folders for the user to choose
                    }
                }
                    .onSuccess {
                        if (ready) {
                            _setupScanFailed.value = false
                            settings.setLastSyncedAt(System.currentTimeMillis())
                        }
                    }
                    .onFailure {
                        Log.e("LibraryRepository", "Scan failed", it)
                        if (ready && _setupScanStarted.value && !settings.onboarded.first()) _setupScanFailed.value = true
                    }
            }
        }
        scope.launch {
            // Media changes arrive in bursts (a copied album is dozens of events): wait for quiet.
            // MediaStore can notify before a new file's row is visible to queries, so check once
            // more shortly after. An unchanged library costs a single query, so this is cheap.
            observerEvents.consumeAsFlow().debounce(2_000).collectLatest {
                requests.trySend(Unit)
                delay(6_000)
                requests.trySend(Unit)
            }
        }
        context.contentResolver.registerContentObserver(source.collection, true, observer)
        // Catch changes made while Refrain wasn't running: check whenever the app comes to the foreground
        // (this also runs the first scan at launch).
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) requests.trySend(Unit) },
            )
        }
    }

    /** Re-check after the permission dialog or returning from system settings. */
    fun refreshPermission() {
        val granted = checkPermission()
        val was = _hasPermission.value
        _hasPermission.value = granted
        if (granted && !was) requests.trySend(Unit)
    }

    /** Check for changes now, as after deleting a file (a quick check, not a full re-read). */
    fun refresh() { requests.trySend(Unit) }

    /** Manual Rescan in Settings: re-reads every file and cover. */
    fun rescan() {
        fullPending.set(true)
        requests.trySend(Unit)
    }

    fun setFolderEnabled(path: String, enabled: Boolean) {
        scope.launch {
            db.folders().setEnabled(path, enabled)
            requests.trySend(Unit)
        }
    }

    private val observerEvents = Channel<Unit>(Channel.CONFLATED)
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { observerEvents.trySend(Unit) }
    }

    private fun checkPermission() =
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
}

data class SearchResults(
    val artists: List<ArtistEntity>,
    val albums: List<AlbumEntity>,
    val songs: List<SongEntity>,
) {
    val isEmpty get() = artists.isEmpty() && albums.isEmpty() && songs.isEmpty()

    companion object {
        val Empty = SearchResults(emptyList(), emptyList(), emptyList())
    }
}
