package com.gregmking.tune.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.gregmking.tune.core.design.ThemeMode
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

    /** Tint Now Playing and album pages with colors from the artwork (applied from M4). */
    val albumColors: Flow<Boolean> = store.data.map { it[ALBUM_COLORS] ?: true }

    suspend fun setAlbumColors(on: Boolean) {
        store.edit { it[ALBUM_COLORS] = on }
    }

    /** True once the first-run flow (welcome, folders, first scan) has finished. */
    val onboarded: Flow<Boolean> = store.data.map { it[ONBOARDED] ?: false }

    suspend fun setOnboarded() {
        store.edit { it[ONBOARDED] = true }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val ALBUM_COLORS = booleanPreferencesKey("album_colors")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val LAST_SYNCED = longPreferencesKey("last_synced_at")
        val ALBUMS_GRID = booleanPreferencesKey("albums_grid")
    }
}
