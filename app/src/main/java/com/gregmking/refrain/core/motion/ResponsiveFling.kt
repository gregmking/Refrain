package com.gregmking.refrain.core.motion

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * A list's fling that ends once it has all but stopped.
 *
 * While a list is still scrolling, a tap only stops it: the item under the finger isn't
 * clicked. The standard fling (and a carousel's snap) eases out over a long, barely visible
 * tail, so a list that looked still would swallow the tap. This is the same spline fling,
 * cut off when it slows below [STOP_BELOW], where the remaining movement is a few pixels.
 * A fling that hits the end hands its leftover speed to the overscroll stretch, as usual.
 */
@Composable
fun rememberResponsiveFling(): TargetedFlingBehavior {
    val decay = rememberSplineBasedDecay<Float>()
    val stopBelow = with(LocalDensity.current) { STOP_BELOW.toPx() }
    return remember(decay, stopBelow) { ResponsiveFling(decay, stopBelow) }
}

private val STOP_BELOW = 60.dp // per second

private object FullSpeed : MotionDurationScale {
    override val scaleFactor = 1f
}

private class ResponsiveFling(
    private val decay: DecayAnimationSpec<Float>,
    private val stopBelow: Float,
) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(
        initialVelocity: Float,
        onRemainingDistanceUpdated: (Float) -> Unit,
    ): Float {
        if (abs(initialVelocity) < stopBelow) {
            onRemainingDistanceUpdated(0f)
            return 0f
        }
        var left = initialVelocity
        var last = 0f
        // A fling follows the finger's speed, so it isn't an animation Remove animations should
        // skip: at a duration scale of 0 the list would jump to where the fling ends. Compose's
        // own fling runs at full scale the same way.
        withContext(FullSpeed) {
            AnimationState(0f, initialVelocity).animateDecay(decay) {
                val delta = value - last
                val consumed = scrollBy(delta)
                last = value
                left = velocity
                when {
                    abs(delta - consumed) > 0.5f -> cancelAnimation() // hit the end: overscroll takes `left`
                    abs(velocity) < stopBelow -> { left = 0f; cancelAnimation() }
                }
            }
        }
        onRemainingDistanceUpdated(0f)
        return left
    }
}

/**
 * A snap or settle that ends when it looks still. A Float spring's default end point is a
 * hundredth of a pixel, so it keeps "moving" for a long, invisible tail, and anything still
 * moving takes a tap as "stop" rather than "click". This one ends within half a pixel.
 */
val QuickSettle = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium,
    visibilityThreshold = 0.5f,
)
