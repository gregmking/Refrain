package com.gregmking.refrain.core.motion

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * Named motion tokens. Every animation in the app goes through one of these so the
 * feel can be tuned in one place (see docs/02-motion-and-haptics.md).
 *
 * Spatial specs (may overshoot) are for position, size and shape.
 * Effects specs (never overshoot) are for color and alpha.
 */
object Motion {
    /** Large surfaces: Now Playing sheet, screen transitions, container transforms. */
    @Composable fun <T> surface(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

    /** Small components: button shape morphs, toggles, nav indicator. */
    @Composable fun <T> component(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

    /** Color and fade changes: album-color transitions, content fades. */
    @Composable fun <T> color(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

    /** Quick fades for small elements. */
    @Composable fun <T> fade(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastEffectsSpec()
}
