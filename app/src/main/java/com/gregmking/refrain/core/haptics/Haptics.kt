package com.gregmking.refrain.core.haptics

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
    /** A button press: play/pause, skip, Play and Shuffle. */
    fun press() = feedback.performHapticFeedback(HapticFeedbackType.VirtualKey)

    /** Scrubbing the seek bar passed another step. */
    fun scrubTick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)

    /** A drag gesture (scrubbing) was let go. */
    fun release() = feedback.performHapticFeedback(HapticFeedbackType.GestureEnd)

    /** Stepping through discrete choices: fast-scroll letters, segmented buttons. */
    fun tick() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)

    /** A switch or toggle changed state. */
    fun toggle(on: Boolean) = feedback.performHapticFeedback(
        if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff,
    )

    /** A drag crossed the point where releasing will commit it. */
    fun threshold() = feedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)

    /** Something finished successfully (permission granted, scan complete). */
    fun confirm() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)

    /** The action can't happen (no next song). */
    fun reject() = feedback.performHapticFeedback(HapticFeedbackType.Reject)
}

@Composable
fun rememberHaptics(): Haptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { Haptics(feedback) }
}
