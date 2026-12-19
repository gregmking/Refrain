package com.gregmking.refrain.di

import android.content.ContentResolver
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.gregmking.refrain.library.db.RefrainDatabase
import com.gregmking.refrain.library.scan.PendingFolderChoices
import com.gregmking.refrain.settings.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** The settings store for what belongs to this phone only, kept out of backups (see SettingsRepository). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DeviceState

/** A scope that lives as long as the app process, for work that must outlive any screen. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    fun contentResolver(@ApplicationContext context: Context): ContentResolver = context.contentResolver

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): RefrainDatabase =
        Room.databaseBuilder(context, RefrainDatabase::class.java, "refrain.db")
            // Upgrades always migrate (see RefrainDatabase), so the folder choices survive. Only a
            // downgrade, which a release never does, starts over with an empty database.
            .addMigrations(*RefrainDatabase.MIGRATIONS)
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()

    @Provides
    fun pendingFolderChoices(settings: SettingsRepository): PendingFolderChoices = settings

    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            // A damaged settings file starts over with the defaults instead of crashing every launch.
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        ) { context.preferencesDataStoreFile("settings") }

    @Provides @Singleton @DeviceState
    fun deviceStateStore(@ApplicationContext context: Context, settings: DataStore<Preferences>): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            migrations = listOf(SettingsRepository.deviceStateMigration(settings)),
        ) { context.preferencesDataStoreFile("device_state") }
}
