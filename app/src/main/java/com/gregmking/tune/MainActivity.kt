package com.gregmking.tune

import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.activity.compose.LocalActivity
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
            TuneTheme(theme) {
                CompositionLocalProvider(LocalAlbumColorsEnabled provides albumColors) {
                    DebugDisplayOverride { AppShell() }
                }
            }
        }
    }
}

/**
 * Debug builds only: render at another font scale or screen width without touching the phone's
 * own settings, for the large-text and small-screen checks (03 §7). For example:
 *   adb shell am start -n com.gregmking.tune/.MainActivity --ef fontScale 2.0 --ei widthDp 360
 */
@Composable
private fun DebugDisplayOverride(content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    val base = LocalDensity.current
    if (!BuildConfig.DEBUG || activity == null) return content()
    val fontScale = activity.intent.getFloatExtra("fontScale", base.fontScale)
    val widthDp = activity.intent.getIntExtra("widthDp", 0)
    val widthPx = LocalWindowInfo.current.containerSize.width
    val density = if (widthDp > 0 && widthPx > 0) widthPx.toFloat() / widthDp else base.density
    CompositionLocalProvider(LocalDensity provides Density(density, fontScale), content = content)
}
