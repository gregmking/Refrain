package com.gregmking.refrain.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.gregmking.refrain.core.design.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(private val store: DataStore<Preferences>) {

    /** Epoch millis of the last completed scan, or null if never. */
    val lastSyncedAt: Flow<Long?> = store.data.map { it[LAST_SYNCED] }

    suspend fun setLastSyncedAt(millis: Long) {
        store.edit { it[LAST_SYNCED] = millis }
    }

    /** Albums tab layout: grid of covers (default) or a compact list. */
    val albumsAsGrid: Flow<Boolean> = store.data.map { it[ALBUMS_GRID] ?: true }

    suspend fun setAlbumsAsGrid(grid: Boolean) {
        store.edit { it[ALBUMS_GRID] = grid }
    }

    val themeMode: Flow<ThemeMode> = store.data.map { prefs ->
        prefs[THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.System
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME] = mode.name }
    }

    /** Volume normalization: every song played at a similar loudness. Off until turned on. */
    val normalizeVolume: Flow<Boolean> = store.data.map { it[NORMALIZE] ?: false }

    suspend fun setNormalizeVolume(on: Boolean) {
        store.edit { it[NORMALIZE] = on }
    }

    /** True once the first-run flow (welcome, folders, first scan) has finished. */
    val onboarded: Flow<Boolean> = store.data.map { it[ONBOARDED] ?: false }

    suspend fun setOnboarded() {
        store.edit { it[ONBOARDED] = true }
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
    }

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
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val LAST_SYNCED = longPreferencesKey("last_synced_at")
        val ALBUMS_GRID = booleanPreferencesKey("albums_grid")
        val NORMALIZE = booleanPreferencesKey("normalize_volume")
        val LAST_KIND = stringPreferencesKey("last_context_kind")
        val LAST_CONTEXT_ID = longPreferencesKey("last_context_id")
        val LAST_SONG = longPreferencesKey("last_song")
        val LAST_POSITION = longPreferencesKey("last_position")
        val LAST_SHUFFLE = booleanPreferencesKey("last_shuffle")
    }
}

data class LastSession(
    val contextKind: String,
    val contextId: Long,
    val songId: Long,
    val positionMs: Long,
    val shuffle: Boolean,
)
