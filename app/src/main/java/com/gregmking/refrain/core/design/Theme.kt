package com.gregmking.refrain.core.design

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** The user's theme choice, from Settings. */
enum class ThemeMode { System, Light, Dark }

/**
 * App-wide theme: wallpaper-based dynamic color (always available on our minSdk 33),
 * Google Sans Flex type, and Material 3 Expressive's spring-based motion scheme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RefrainTheme(
    mode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val colors = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    // System bar icons follow the app's theme, which can differ from the phone's. Only when it
    // changes: Now Playing sets its own while it's open, which every recomposition would undo.
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(view, dark) {
            (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }?.run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            onDispose { }
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        typography = RefrainTypography,
        content = content,
    )
}
