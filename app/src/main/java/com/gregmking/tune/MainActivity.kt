package com.gregmking.tune

import com.gregmking.tune.core.design.ThemeRevealHost
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.CompositionLocalProvider
import com.gregmking.tune.core.design.LocalAlbumColorsEnabled
import com.gregmking.tune.core.design.TuneTheme
import com.gregmking.tune.navigation.AppShell
import com.gregmking.tune.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Read the theme once up front (a few ms) so the first frame is already in the right theme.
        val initialTheme = runBlocking { settings.themeMode.first() }
        setContent {
            val theme by settings.themeMode.collectAsStateWithLifecycle(initialTheme)
            val albumColors by settings.albumColors.collectAsStateWithLifecycle(true)
            ThemeRevealHost(theme) { applied ->
                TuneTheme(applied) {
                    CompositionLocalProvider(LocalAlbumColorsEnabled provides albumColors) {
                        AppShell()
                    }
                }
            }
        }
    }
}
