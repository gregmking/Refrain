package com.gregmking.tune.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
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

    private companion object {
        val LAST_SYNCED = longPreferencesKey("last_synced_at")
        val ALBUMS_GRID = booleanPreferencesKey("albums_grid")
    }
}
