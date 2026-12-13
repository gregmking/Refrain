package com.gregmking.refrain.core.motion

import android.annotation.SuppressLint
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * Fades out the page you leave, and lets touches through it once it has faded.
 *
 * Going back, Navigation 3 keeps the page you left on top until its transition ends. Faded
 * out but still there, it would take every touch meant for the page underneath. Here the page
 * does its exit fade itself, and once fully faded it clips to nothing, which also takes it
 * out of touch handling, so no page transition ever holds up scrolling or taps.
 *
 * Use this instead of a fadeOut in NavDisplay's transition specs.
 */
@SuppressLint("RestrictedApi") // Transition.isSeeking, below
@Composable
fun <T : Any> rememberExitFadeNavEntryDecorator(
    fade: FiniteAnimationSpec<Float>,
    predictiveFade: FiniteAnimationSpec<Float>,
): NavEntryDecorator<T> = remember(fade, predictiveFade) {
    NavEntryDecorator { entry ->
        val transition = LocalNavAnimatedContentScope.current.transition
        val alpha by transition.animateFloat(
            // A predictive back gesture seeks the transition, so its fade follows the finger.
            // isSeeking is library-internal but has no public equivalent; the library ships
            // inside the app, so it can only break at build time, on an update.
            transitionSpec = { if (transition.isSeeking) predictiveFade else fade },
            label = "exit-fade",
        ) { if (it == EnterExitState.PostExit) 0f else 1f }
        Box(
            Modifier.graphicsLayer {
                this.alpha = alpha
                if (alpha < 0.01f) {
                    clip = true
                    shape = Nothing
                }
            },
            propagateMinConstraints = true,
        ) { entry.Content() }
    }
}

/** An empty outline: a layer clipped to it draws nothing and takes no touches. */
private val Nothing = GenericShape { _, _ -> }
