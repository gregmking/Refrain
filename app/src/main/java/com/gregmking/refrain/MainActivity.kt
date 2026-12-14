package com.gregmking.refrain

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.gregmking.refrain.core.design.RefrainTheme
import com.gregmking.refrain.core.design.ThemeMode
import com.gregmking.refrain.navigation.AppShell
import com.gregmking.refrain.playback.PlayerConnection
import com.gregmking.refrain.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var playback: PlayerConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The first frame waits (behind the system splash screen) until the saved theme is read,
        // a few milliseconds, so it's already in the right theme, without blocking the main thread.
        var initialTheme by mutableStateOf<ThemeMode?>(null)
        lifecycleScope.launch { initialTheme = settings.themeMode.first() }
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = initialTheme != null
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
        setContent {
            val first = initialTheme
            if (first != null) {
                val theme by settings.themeMode.collectAsStateWithLifecycle(first)
                RefrainTheme(theme) {
                    DebugDisplayOverride { AppShell() }
                }
            }
        }
        if (savedInstanceState == null) handleVoiceRequest(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleVoiceRequest(intent)
    }

    /** "Play … on Refrain" from the Assistant on the phone. */
    private fun handleVoiceRequest(intent: Intent?) {
        if (intent?.action != MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) return
        playback.playFromSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty(), intent.extras ?: Bundle())
        // Handled: recreating the activity (rotation) mustn't ask again.
        setIntent(Intent(intent).setAction(Intent.ACTION_MAIN))
    }
}

/**
 * Debug builds only: render at another font scale or screen width without touching the phone's
 * own settings, for the large-text and small-screen checks. For example:
 *   adb shell am start -n com.gregmking.refrain/.MainActivity --ef fontScale 2.0 --ei widthDp 360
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
