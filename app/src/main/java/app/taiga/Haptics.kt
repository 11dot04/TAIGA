package app.taiga

import androidx.compose.ui.hapticfeedback.HapticFeedbackType

/**
 * Every haptic in the app goes through these names, so the feel can be retuned in one place.
 * They use the finer Compose haptic types (API 34+ hardware; older phones get the closest basic buzz).
 */
object Hx {
    /** A light tick: selecting something, a button press. */
    val tick = HapticFeedbackType.SegmentTick

    /** A crisp confirm: opening something (a profile, a game). */
    val open = HapticFeedbackType.Confirm

    /** The wordmark crossing into or out of the dock. */
    val dock = HapticFeedbackType.GestureThresholdActivate

    /** The end of a gesture: a dot flight landing, a fling settling. */
    val land = HapticFeedbackType.GestureEnd

    /** A hard knock: a capture. */
    val hit = HapticFeedbackType.LongPress

    /** A move that goes nowhere: the die gives nothing to play. */
    val deny = HapticFeedbackType.Reject

    /** Kept for existing calls: the firmer of the two. */
    val thud = open
}
