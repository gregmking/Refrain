package com.gregmking.tune.library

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
import com.gregmking.tune.di.ApplicationScope
import com.gregmking.tune.library.db.AlbumEntity
import com.gregmking.tune.library.db.ArtistEntity
import com.gregmking.tune.library.db.FolderEntity
import com.gregmking.tune.library.db.SongEntity
import com.gregmking.tune.library.db.TuneDatabase
import com.gregmking.tune.library.scan.ArtworkStore
import com.gregmking.tune.library.scan.LibraryScanner
import com.gregmking.tune.library.scan.MediaStoreSource
import com.gregmking.tune.library.scan.ScanState
import com.gregmking.tune.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import java.io.File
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
    private val db: TuneDatabase,
    private val scanner: LibraryScanner,
    private val source: MediaStoreSource,
    private val artwork: ArtworkStore,
    private val settings: SettingsRepository,
) {
    val artists: Flow<List<ArtistEntity>> = db.artists().observeAll()
    val albums: Flow<List<AlbumEntity>> = db.albums().observeAll()
    val songs: Flow<List<SongEntity>> = db.songs().observeAll()
    val folders: Flow<List<FolderEntity>> = db.folders().observeAll()
    val scanState: StateFlow<ScanState> = scanner.state
    val lastSyncedAt: Flow<Long?> = settings.lastSyncedAt

    private val _hasPermission = MutableStateFlow(checkPermission())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    /** Scan requests; CONFLATED so a burst of file changes becomes one scan. */
    private val requests = Channel<Boolean>(Channel.CONFLATED)
    private var started = false

    fun smallArt(artKey: String?): File? = artKey?.let(artwork::small)
    fun largeArt(artKey: String?): File? = artKey?.let(artwork::large)

    /** Called once from Application.onCreate. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            // Process requests one at a time, so scans never overlap.
            for (full in requests) {
                if (!checkPermission()) continue
                runCatching { scanner.scan(full) }
                    .onSuccess { settings.setLastSyncedAt(System.currentTimeMillis()) }
                    .onFailure { Log.e("LibraryRepository", "Scan failed", it) }
            }
        }
        scope.launch {
            // Media changes arrive in bursts (a copied album is dozens of events): wait for quiet.
            // MediaStore can notify before a new file's row is visible to queries, so check once
            // more shortly after. An unchanged library costs a single query, so this is cheap.
            observerEvents.consumeAsFlow().debounce(2_000).collectLatest {
                requests.trySend(false)
                delay(6_000)
                requests.trySend(false)
            }
        }
        context.contentResolver.registerContentObserver(source.collection, true, observer)
        // Catch changes made while Tune wasn't running: check whenever the app comes to the foreground
        // (this also runs the first scan at launch).
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(
                LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) requests.trySend(false) },
            )
        }
    }

    /** Re-check after the permission dialog or returning from system settings. */
    fun refreshPermission() {
        val granted = checkPermission()
        val was = _hasPermission.value
        _hasPermission.value = granted
        if (granted && !was) requests.trySend(false)
    }

    /** Manual Rescan in Settings: re-reads every file and cover. */
    fun rescan() { requests.trySend(true) }

    fun setFolderEnabled(path: String, enabled: Boolean) {
        scope.launch {
            db.folders().setEnabled(path, enabled)
            requests.trySend(false)
        }
    }

    private val observerEvents = Channel<Unit>(Channel.CONFLATED)
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { observerEvents.trySend(Unit) }
    }

    private fun checkPermission() =
        context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
}
