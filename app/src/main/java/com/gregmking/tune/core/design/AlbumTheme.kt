package com.gregmking.tune.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.gregmking.tune.core.motion.Motion

/** Settings › Album colors. Provided once at the top of the app. */
val LocalAlbumColorsEnabled = compositionLocalOf { true }

/**
 * Re-themes [content] from an album's seed color (Now Playing, album page, mini player).
 * With no seed, or Album colors off, it uses the app's own scheme. Changes between albums
 * animate every color role with the effects spring, never a hard cut (02 §3).
 */
@Composable
fun AlbumTheme(seed: Int?, content: @Composable () -> Unit) {
    val base = MaterialTheme.colorScheme
    val dark = base.isDark
    val enabled = LocalAlbumColorsEnabled.current
    val target = if (enabled && seed != null) remember(seed, dark) { AlbumColors.scheme(seed, dark) } else base
    // The first seed snaps in (a page opening already in its colors); later changes animate.
    var settled by remember { mutableStateOf(false) }
    if (seed != null) SideEffect { settled = true }
    MaterialExpressiveTheme(
        colorScheme = animateColorScheme(target, if (settled) Motion.color() else snap()),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
        motionScheme = MaterialTheme.motionScheme,
        content = content,
    )
}

@Composable
private fun animateColorScheme(target: ColorScheme, spec: AnimationSpec<Color>): ColorScheme {
    @Composable fun a(color: Color) = animateColorAsState(color, spec, label = "album-color").value
    return ColorScheme(
        primary = a(target.primary),
        onPrimary = a(target.onPrimary),
        primaryContainer = a(target.primaryContainer),
        onPrimaryContainer = a(target.onPrimaryContainer),
        inversePrimary = a(target.inversePrimary),
        secondary = a(target.secondary),
        onSecondary = a(target.onSecondary),
        secondaryContainer = a(target.secondaryContainer),
        onSecondaryContainer = a(target.onSecondaryContainer),
        tertiary = a(target.tertiary),
        onTertiary = a(target.onTertiary),
        tertiaryContainer = a(target.tertiaryContainer),
        onTertiaryContainer = a(target.onTertiaryContainer),
        background = a(target.background),
        onBackground = a(target.onBackground),
        surface = a(target.surface),
        onSurface = a(target.onSurface),
        surfaceVariant = a(target.surfaceVariant),
        onSurfaceVariant = a(target.onSurfaceVariant),
        surfaceTint = a(target.surfaceTint),
        inverseSurface = a(target.inverseSurface),
        inverseOnSurface = a(target.inverseOnSurface),
        error = a(target.error),
        onError = a(target.onError),
        errorContainer = a(target.errorContainer),
        onErrorContainer = a(target.onErrorContainer),
        outline = a(target.outline),
        outlineVariant = a(target.outlineVariant),
        scrim = a(target.scrim),
        surfaceBright = a(target.surfaceBright),
        surfaceDim = a(target.surfaceDim),
        surfaceContainer = a(target.surfaceContainer),
        surfaceContainerHigh = a(target.surfaceContainerHigh),
        surfaceContainerHighest = a(target.surfaceContainerHighest),
        surfaceContainerLow = a(target.surfaceContainerLow),
        surfaceContainerLowest = a(target.surfaceContainerLowest),
        primaryFixed = a(target.primaryFixed),
        primaryFixedDim = a(target.primaryFixedDim),
        onPrimaryFixed = a(target.onPrimaryFixed),
        onPrimaryFixedVariant = a(target.onPrimaryFixedVariant),
        secondaryFixed = a(target.secondaryFixed),
        secondaryFixedDim = a(target.secondaryFixedDim),
        onSecondaryFixed = a(target.onSecondaryFixed),
        onSecondaryFixedVariant = a(target.onSecondaryFixedVariant),
        tertiaryFixed = a(target.tertiaryFixed),
        tertiaryFixedDim = a(target.tertiaryFixedDim),
        onTertiaryFixed = a(target.onTertiaryFixed),
        onTertiaryFixedVariant = a(target.onTertiaryFixedVariant),
    )
}
