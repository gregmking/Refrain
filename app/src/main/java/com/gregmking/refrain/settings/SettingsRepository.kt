package com.gregmking.refrain.settings

import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.di.DeviceState
import com.gregmking.refrain.library.model.AlbumSort
import com.gregmking.refrain.library.scan.PendingFolderChoices
import com.gregmking.refrain.library.model.ArtistSort
import com.gregmking.refrain.library.model.SongSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The longest crossfade offered in Settings, in seconds. */
const val MAX_CROSSFADE_SECONDS = 12

/**
 * App settings. Every flow here emits only when its own value changes: the store's data changes
 * whenever any setting is written (the playback position is saved every few seconds), and a
 * repeat of an unchanged value would restart whatever collects it.
 *
 * Two stores: [store] holds the user's choices, which Android backs up and restores on a new
 * phone (see data_extraction_rules.xml); [device] holds what only makes sense on this phone (the
 * first run being done, the last scan, where playback was in this phone's media index), so a
 * restored phone still sets itself up.
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<Preferences>,
    @param:DeviceState private val device: DataStore<Preferences>,
) : PendingFolderChoices {
    /** Keeps restored folder switches for folders not on this phone yet; see [PendingFolderChoices]. */
    suspend fun addPendingFolders(choices: Map<String, Boolean>) {
        if (choices.isEmpty()) return
        device.edit { prefs ->
            val on = prefs[PENDING_FOLDERS_ON].orEmpty() - choices.keys + choices.filterValues { it }.keys
            val off = prefs[PENDING_FOLDERS_OFF].orEmpty() - choices.keys + choices.filterValues { !it }.keys
            prefs[PENDING_FOLDERS_ON] = on
            prefs[PENDING_FOLDERS_OFF] = off
        }
    }

    override suspend fun pendingFolders(): Map<String, Boolean> {
        val prefs = device.data.first()
        return prefs[PENDING_FOLDERS_OFF].orEmpty().associateWith { false } + prefs[PENDING_FOLDERS_ON].orEmpty().associateWith { true }
    }

    override suspend fun forgetPendingFolders(paths: Set<String>) {
        device.edit { prefs ->
            prefs[PENDING_FOLDERS_ON] = prefs[PENDING_FOLDERS_ON].orEmpty() - paths
            prefs[PENDING_FOLDERS_OFF] = prefs[PENDING_FOLDERS_OFF].orEmpty() - paths
        }
    }


    /** Epoch millis of the last completed scan, or null if never. */
    val lastSyncedAt: Flow<Long?> = device.data.map { it[LAST_SYNCED] }.distinctUntilChanged()

    suspend fun setLastSyncedAt(millis: Long) {
        device.edit { it[LAST_SYNCED] = millis }
    }

    /** Albums tab layout: grid of covers (default) or a compact list. */
    val albumsAsGrid: Flow<Boolean> = store.data.map { it[ALBUMS_GRID] ?: true }.distinctUntilChanged()

    suspend fun setAlbumsAsGrid(grid: Boolean) {
        store.edit { it[ALBUMS_GRID] = grid }
    }

    val themeMode: Flow<ThemeMode> = store.data.map { prefs ->
        prefs[THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.System
    }.distinctUntilChanged()

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME] = mode.name }
    }

    /**
     * When off (default), Now Playing takes its colors from the album cover while staying dark or
     * light to match the app's theme. When on, light or dark covers decide Now Playing's brightness.
     */
    val matchCoverBrightness: Flow<Boolean> = store.data.map { it[MATCH_COVER_BRIGHTNESS] ?: false }.distinctUntilChanged()

    suspend fun setMatchCoverBrightness(on: Boolean) {
        store.edit { it[MATCH_COVER_BRIGHTNESS] = on }
    }

    /** Volume normalization: every song played at a similar loudness. Off until turned on. */
    val normalizeVolume: Flow<Boolean> = store.data.map { it[NORMALIZE] ?: false }.distinctUntilChanged()

    suspend fun setNormalizeVolume(on: Boolean) {
        store.edit { it[NORMALIZE] = on }
    }

    /** Seconds of overlap between songs; 0 is off. */
    val crossfadeSeconds: Flow<Int> = store.data.map { it[CROSSFADE] ?: 0 }.distinctUntilChanged()

    suspend fun setCrossfadeSeconds(seconds: Int) {
        store.edit { it[CROSSFADE] = seconds.coerceIn(0, MAX_CROSSFADE_SECONDS) }
    }

    /** Lyrics lookups on LRCLIB. On by default; off keeps Refrain fully offline (embedded lyrics still show). */
    val lyricsOnline: Flow<Boolean> = store.data.map { it[LYRICS_ONLINE] ?: true }.distinctUntilChanged()

    suspend fun setLyricsOnline(on: Boolean) {
        store.edit { it[LYRICS_ONLINE] = on }
    }

    /** True once the first-run flow (welcome, folders, first scan) has finished. */
    val onboarded: Flow<Boolean> = device.data.map { it[ONBOARDED] ?: false }.distinctUntilChanged()

    suspend fun setOnboarded() {
        device.edit { it[ONBOARDED] = true }
    }

    /** How each library tab is ordered. */
    val artistSort: Flow<ArtistSort> = store.data.map { enumOr(it[ARTIST_SORT], ArtistSort.Name) }.distinctUntilChanged()
    val albumSort: Flow<AlbumSort> = store.data.map { enumOr(it[ALBUM_SORT], AlbumSort.Title) }.distinctUntilChanged()
    val songSort: Flow<SongSort> = store.data.map { enumOr(it[SONG_SORT], SongSort.Title) }.distinctUntilChanged()

    suspend fun setArtistSort(sort: ArtistSort) { store.edit { it[ARTIST_SORT] = sort.name } }
    suspend fun setAlbumSort(sort: AlbumSort) { store.edit { it[ALBUM_SORT] = sort.name } }
    suspend fun setSongSort(sort: SongSort) { store.edit { it[SONG_SORT] = sort.name } }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default

    /** Repeat off, all or one (Player.REPEAT_MODE_*), kept across restarts like any player setting. */
    val repeatMode: Flow<Int> = store.data.map { it[REPEAT_MODE] ?: 0 }.distinctUntilChanged()

    suspend fun setRepeatMode(mode: Int) {
        store.edit { it[REPEAT_MODE] = mode }
    }

    /** Where playback was, so it can resume after the app or phone restarts. */
    val lastSession: Flow<LastSession?> = device.data.map { prefs ->
        val kind = prefs[LAST_KIND] ?: return@map null
        LastSession(
            contextKind = kind,
            contextId = prefs[LAST_CONTEXT_ID] ?: 0,
            songId = prefs[LAST_SONG] ?: return@map null,
            positionMs = prefs[LAST_POSITION] ?: 0,
            shuffle = prefs[LAST_SHUFFLE] ?: false,
        )
    }.distinctUntilChanged()

    suspend fun setLastSession(session: LastSession) {
        device.edit {
            it[LAST_KIND] = session.contextKind
            it[LAST_CONTEXT_ID] = session.contextId
            it[LAST_SONG] = session.songId
            it[LAST_POSITION] = session.positionMs
            it[LAST_SHUFFLE] = session.shuffle
        }
    }

    /**
     * The user's choices, by their key's name, for a backup file: everything in [store] this
     * version knows. Booleans, numbers and text only.
     */
    suspend fun choices(): Map<String, Any> {
        val prefs = store.data.first()
        return buildMap {
            for (key in BOOLEAN_CHOICES) prefs[key]?.let { put(key.name, it) }
            for (key in INT_CHOICES) prefs[key]?.let { put(key.name, it) }
            for (key in STRING_CHOICES) prefs[key]?.let { put(key.name, it) }
        }
    }

    /**
     * Puts back choices from a backup file. Only the keys this version knows, with a value of the
     * right kind, are taken; the rest of [values] is left alone, and a setting the file doesn't
     * name keeps its value here.
     */
    suspend fun restoreChoices(values: Map<String, Any?>) {
        store.edit { prefs ->
            for (key in BOOLEAN_CHOICES) (values[key.name] as? Boolean)?.let { prefs[key] = it }
            for (key in INT_CHOICES) (values[key.name] as? Number)?.toLong()?.let { n ->
                if (n in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) prefs[key] = n.toInt()
            }
            for (key in STRING_CHOICES) (values[key.name] as? String)?.let { prefs[key] = it }
            prefs[CROSSFADE]?.let { prefs[CROSSFADE] = it.coerceIn(0, MAX_CROSSFADE_SECONDS) }
            // Player.REPEAT_MODE_OFF, ONE or ALL; the player throws on anything else.
            if (prefs[REPEAT_MODE]?.let { it in 0..2 } == false) prefs.remove(REPEAT_MODE)
        }
    }

    companion object {
        /**
         * Moves the keys that now live in the device store out of [settings], where earlier
         * versions kept everything: once, on the device store's first read.
         */
        fun deviceStateMigration(settings: DataStore<Preferences>) = object : DataMigration<Preferences> {
            override suspend fun shouldMigrate(currentData: Preferences) =
                settings.data.first().asMap().keys.any { it in DEVICE_KEYS }

            override suspend fun migrate(currentData: Preferences): Preferences {
                val old = settings.data.first().asMap()
                return currentData.toMutablePreferences().apply {
                    @Suppress("UNCHECKED_CAST")
                    for ((key, value) in old) if (key in DEVICE_KEYS) set(key as Preferences.Key<Any>, value)
                }.toPreferences()
            }

            override suspend fun cleanUp() {
                settings.edit { prefs -> DEVICE_KEYS.forEach { prefs.remove(it) } }
            }
        }

        private val THEME = stringPreferencesKey("theme")
        private val MATCH_COVER_BRIGHTNESS = booleanPreferencesKey("match_cover_brightness")
        private val ONBOARDED = booleanPreferencesKey("onboarded")
        private val LAST_SYNCED = longPreferencesKey("last_synced_at")
        private val ALBUMS_GRID = booleanPreferencesKey("albums_grid")
        private val NORMALIZE = booleanPreferencesKey("normalize_volume")
        private val LYRICS_ONLINE = booleanPreferencesKey("lyrics_online")
        private val LAST_KIND = stringPreferencesKey("last_context_kind")
        private val LAST_CONTEXT_ID = longPreferencesKey("last_context_id")
        private val LAST_SONG = longPreferencesKey("last_song")
        private val LAST_POSITION = longPreferencesKey("last_position")
        private val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
        private val REPEAT_MODE = intPreferencesKey("repeat_mode")
        private val CROSSFADE = intPreferencesKey("crossfade_seconds")
        private val ARTIST_SORT = stringPreferencesKey("sort_artists")
        private val ALBUM_SORT = stringPreferencesKey("sort_albums")
        private val SONG_SORT = stringPreferencesKey("sort_songs")
        private val PENDING_FOLDERS_ON = stringSetPreferencesKey("pending_folders_on")
        private val PENDING_FOLDERS_OFF = stringSetPreferencesKey("pending_folders_off")

        /** What a backup file carries: every key of [store]. A new setting must be added here too. */
        private val BOOLEAN_CHOICES = listOf(ALBUMS_GRID, MATCH_COVER_BRIGHTNESS, NORMALIZE, LYRICS_ONLINE)
        private val INT_CHOICES = listOf(REPEAT_MODE, CROSSFADE)
        private val STRING_CHOICES = listOf(THEME, ARTIST_SORT, ALBUM_SORT, SONG_SORT)

        /** Kept in [device]: true of this phone only. */
        private val DEVICE_KEYS: Set<Preferences.Key<*>> =
            setOf(ONBOARDED, LAST_SYNCED, LAST_KIND, LAST_CONTEXT_ID, LAST_SONG, LAST_POSITION, LAST_SHUFFLE)
    }
}

data class LastSession(
    val contextKind: String,
    val contextId: Long,
    val songId: Long,
    val positionMs: Long,
    val shuffle: Boolean,
)
