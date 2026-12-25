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

    /**
     * How visible Grid home's pages (the underlay) are under the sheet at [progress]: fully shown while
     * the sheet is closed, fading out as it slides up, and gone once it is open, so the pages never show
     * through the open history list, which sits over the wallpaper.
     */
    fun underlayAlpha(progress: Float): Float = 1f - clamp(progress)

    /** Whether the underlay is composed at all: not once the sheet is fully open (nor drawn or hit-tested then). */
    fun underlayVisible(progress: Float): Boolean = underlayAlpha(progress) > 0f

    /**
     * Whether the underlay takes touches: only while the sheet is closed. While the sheet slides over it,
     * or is open, the pages underneath must not react to taps or drags.
     */
    fun underlayInteractive(progress: Float): Boolean = clamp(progress) <= 0f
}

/**
 * Pull-down-to-hide on a history list that scrolls (#169), read through nested scrolling, since a
 * scrollable list takes the vertical drags itself and the sheet's own drag detector never sees them.
 * Positive nested-scroll y is down (a pull toward the user), as the earlier pull-to-hide used it.
 *
 * - [onPostScroll]: what the list left over pulling down past its end moves the sheet down with the finger.
 * - [onPreScroll]: while the sheet is part way down from such a pull, an upward move pushes the sheet back
 *   up before the list scrolls.
 * - [onScrollStopped]: when the finger lifts, the sheet settles from the fling velocity.
 *
 * Only touched from the UI's nested-scroll callbacks.
 */
class HistorySheetNestedPull {
    /** A pull that started past the list's end is moving the sheet. */
    var pulling: Boolean = false
        private set

    /** Downward distance pulled since the pull began (negative if pushed back past where it began). */
    var pulledDownPx: Float = 0f
        private set

    /**
     * Leftover scroll after the list handled it. Returns the downward y the sheet takes (0 if none).
     * [userInput] is false for flings and animations, which never move the sheet.
     */
    fun onPostScroll(availableY: Float, userInput: Boolean, sheetShown: Boolean): Float {
        if (!userInput || availableY.isNaN() || availableY <= 0f) return 0f
        // Only an open sheet is pulled down; a closed one is not composed to be pulled.
        if (!pulling && !sheetShown) return 0f
        if (!pulling) {
            pulling = true
            pulledDownPx = 0f
        }
        pulledDownPx += availableY
        return availableY
    }

    /**
     * Scroll on its way to the list. While a pull holds the sheet part way down ([sheetProgress] below 1),
     * an upward move ([availableY] negative) goes to the sheet first. Returns the y the sheet takes.
     */
    fun onPreScroll(availableY: Float, userInput: Boolean, sheetProgress: Float): Float {
        if (!pulling || !userInput || availableY.isNaN() || availableY >= 0f) return 0f
        if (HistorySheet.clamp(sheetProgress) >= 1f) return 0f
        pulledDownPx += availableY
        return availableY
    }

    /** The finger lifted (or the gesture stopped). True if a pull was moving the sheet, which then settles. */
    fun onScrollStopped(): Boolean {
        val was = pulling
        pulling = false
        pulledDownPx = 0f
        return was
    }
}
