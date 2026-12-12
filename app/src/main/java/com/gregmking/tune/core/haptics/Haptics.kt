package com.gregmking.tune.core.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * The app's haptic vocabulary. Screens call these by meaning, never raw constants,
 * so the mapping in docs/02-motion-and-haptics.md lives in exactly one place.
 * All of these respect the system "Touch feedback" setting.
 */
class Haptics(private val feedback: HapticFeedback) {
    /** Stepping through discrete choices: fast-scroll letters, segmented buttons. */
    fun tick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)

    /** Rapid steps while scrubbing the seek bar. */
    fun scrubTick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)

    /** A switch or toggle changed state. */
    fun toggle(on: Boolean) = feedback.performHapticFeedback(
        if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
    )

    /** A drag crossed the point where releasing will commit it. */
    fun threshold() = feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)

    /** Something started or finished successfully (Shuffle, scan complete). */
    fun confirm() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)

    /** Play/pause: a crisp click (VIRTUAL_KEY maps to the CLICK effect on Pixel). */
    fun click() = feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)

    /** Next/previous: a light tick (CONTEXT_CLICK maps to the TICK effect). */
    fun lightTick() = feedback.performHapticFeedback(HapticFeedbackType.ContextClick)

    /** A drag ended (seek bar released). */
    fun gestureEnd() = feedback.performHapticFeedback(HapticFeedbackType.GestureEnd)

    /** The action can't happen (no next song). */
    fun reject() = feedback.performHapticFeedback(HapticFeedbackType.Reject)
}

@Composable
fun rememberHaptics(): Haptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Haptics(feedback) }
}
