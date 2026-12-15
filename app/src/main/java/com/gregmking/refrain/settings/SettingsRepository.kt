package com.gregmking.refrain.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.library.model.AlbumSort
import com.gregmking.refrain.library.model.ArtistSort
import com.gregmking.refrain.library.model.SongSort
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** The longest crossfade offered in Settings, in seconds. */
const val MAX_CROSSFADE_SECONDS = 12

/**
 * App settings. Every flow here emits only when its own value changes: the store's data changes
 * whenever any setting is written (the playback position is saved every few seconds), and a
 * repeat of an unchanged value would restart whatever collects it.
 */
@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {

    /** Epoch millis of the last completed scan, or null if never. */
    val lastSyncedAt: Flow<Long?> = store.data.map { it[LAST_SYNCED] }.distinctUntilChanged()

    suspend fun setLastSyncedAt(millis: Long) {
        store.edit { it[LAST_SYNCED] = millis }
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
    val onboarded: Flow<Boolean> = store.data.map { it[ONBOARDED] ?: false }.distinctUntilChanged()

    suspend fun setOnboarded() {
        store.edit { it[ONBOARDED] = true }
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
    val lastSession: Flow<LastSession?> = store.data.map { prefs ->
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
        store.edit {
            it[LAST_KIND] = session.contextKind
            it[LAST_CONTEXT_ID] = session.contextId
            it[LAST_SONG] = session.songId
            it[LAST_POSITION] = session.positionMs
            it[LAST_SHUFFLE] = session.shuffle
        }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val MATCH_COVER_BRIGHTNESS = booleanPreferencesKey("match_cover_brightness")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val LAST_SYNCED = longPreferencesKey("last_synced_at")
        val ALBUMS_GRID = booleanPreferencesKey("albums_grid")
        val NORMALIZE = booleanPreferencesKey("normalize_volume")
        val LYRICS_ONLINE = booleanPreferencesKey("lyrics_online")
        val LAST_KIND = stringPreferencesKey("last_context_kind")
        val LAST_CONTEXT_ID = longPreferencesKey("last_context_id")
        val LAST_SONG = longPreferencesKey("last_song")
        val LAST_POSITION = longPreferencesKey("last_position")
        val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
        val REPEAT_MODE = intPreferencesKey("repeat_mode")
        val CROSSFADE = intPreferencesKey("crossfade_seconds")
        val ARTIST_SORT = stringPreferencesKey("sort_artists")
        val ALBUM_SORT = stringPreferencesKey("sort_albums")
        val SONG_SORT = stringPreferencesKey("sort_songs")
    }
}

data class LastSession(
    val contextKind: String,
    val contextId: Long,
    val songId: Long,
    val positionMs: Long,
    val shuffle: Boolean,
)
