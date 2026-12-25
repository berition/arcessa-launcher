package com.psyberition.arcessa.data

/**
 * The swipe-up app history sheet (#169), shared by every home mode that has the slider (Minimal and
 * Grid, see [MinimalHome.hasSlider]). The sheet follows the finger: its progress runs from 0 (closed,
 * below the screen) to 1 (open), and when the finger lifts it settles open or closed. Kept free of
 * Compose so the rules can be unit tested.
 */
object HistorySheet {
    /** How far (dp) the sheet must be dragged away from where the drag started to settle at the other end. */
    const val SETTLE_DISTANCE_DP = 56f

    /** A fling at least this fast (dp per second) settles the sheet in the fling's direction. */
    const val FLING_DP_PER_SECOND = 125f

    /** Whether [mode] opens its history as this swipe-up sheet. History mode always shows its list. */
    fun usesSheet(mode: HomeMode): Boolean = MinimalHome.hasSlider(mode)

    /** [progress] kept within 0 (closed) to 1 (open). */
    fun clamp(progress: Float): Float = when {
        progress.isNaN() -> 0f
        else -> progress.coerceIn(0f, 1f)
    }

    /**
     * The sheet's progress after the finger moved [dragUpPx] up (up is positive) since the drag began,
     * from [startProgress]. [travelPx] is the distance the sheet travels between closed and open.
     * Dragging up from closed opens it, dragging down from open closes it; both stop at the ends.
     */
    fun progressAfterDrag(startProgress: Float, dragUpPx: Float, travelPx: Float): Float {
        val start = clamp(startProgress)
        if (travelPx <= 0f || dragUpPx.isNaN()) return start
        return clamp(start + dragUpPx / travelPx)
    }

    /**
     * Where the sheet settles when the finger lifts.
     *
     * @param progress the sheet's progress when the finger lifted.
     * @param startProgress the progress when the drag began (0 closed, 1 open, or in between mid-settle).
     * @param velocityUpPxPerSecond the finger's speed when it lifted, up positive.
     * @param travelPx the distance between closed and open.
     * @param distanceThresholdPx [SETTLE_DISTANCE_DP] in pixels.
     * @param flingThresholdPxPerSecond [FLING_DP_PER_SECOND] in pixels.
     * @param cancelled the gesture was cancelled or taken over by something else: back to where it began.
     * @return true to settle open, false to settle closed.
     *
     * Reduced motion does not change where the sheet settles, only that it gets there without animating.
     */
    fun settlesOpen(
        progress: Float,
        startProgress: Float,
        velocityUpPxPerSecond: Float,
        travelPx: Float,
        distanceThresholdPx: Float,
        flingThresholdPxPerSecond: Float,
        cancelled: Boolean = false,
    ): Boolean {
        val startedOpen = clamp(startProgress) >= 0.5f
        if (cancelled) return startedOpen
        if (flingThresholdPxPerSecond > 0f && !velocityUpPxPerSecond.isNaN()) {
            if (velocityUpPxPerSecond >= flingThresholdPxPerSecond) return true
            if (velocityUpPxPerSecond <= -flingThresholdPxPerSecond) return false
        }
        val movedPx = (clamp(progress) - clamp(startProgress)) * travelPx.coerceAtLeast(0f)
        return if (startedOpen) {
            // Dragged down from open: closes once it came down far enough.
            -movedPx < distanceThresholdPx
        } else {
            // Dragged up from closed: opens once it came up far enough.
            movedPx >= distanceThresholdPx && travelPx > 0f
        }
    }

    /** Whether settling animates: not when the system removed animations, and not for a hide made out of sight. */
    fun animatesSettle(animationsEnabled: Boolean, animateHide: Boolean, settlingOpen: Boolean): Boolean =
        animationsEnabled && (settlingOpen || animateHide)
}
