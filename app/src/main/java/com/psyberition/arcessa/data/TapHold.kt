package com.psyberition.arcessa.data

/**
 * When a press on an app becomes a tap, a hold, or nothing (#203).
 *
 * Before #203 the tap/hold loops cancelled the tap as soon as the finger moved past the touch slop, even
 * when it stayed on the item and nothing scrolled, and the hold started right at the platform long-press
 * time (400 ms by default), so a slightly slow tap turned into a hold. Now, like a standard clickable:
 * - a tap is cancelled only when another gesture (a parent scroll or the pager) takes the pointer, or when
 *   the finger leaves the item (with the usual extra touch margin around it);
 * - moving past the touch slop while staying on the item only means the finger is no longer still: the
 *   hold won't start, but lifting the finger on the item is still a tap;
 * - the hold starts only after a deliberate press-and-hold: the platform long-press time plus
 *   [DELIBERATE_HOLD_MARGIN_MILLIS] (600 ms at the default 400 ms).
 * Pure, so it is unit tested; the pointer loops in Reorder, HomePage and HoldMenu feed it.
 */
object TapHold {
    /** Added to the platform long-press time before a hold starts (#203). */
    const val DELIBERATE_HOLD_MARGIN_MILLIS = 200L

    /** How long the finger must stay down before a hold (or lift) starts. */
    fun deliberateHoldTimeoutMillis(longPressTimeoutMillis: Long): Long =
        longPressTimeoutMillis + DELIBERATE_HOLD_MARGIN_MILLIS

    /**
     * Whether ([x], [y]) is outside the item [left]..[right], [top]..[bottom], allowing the extra margin
     * [padX], [padY] around it (Compose's extended touch padding).
     */
    fun isOutsideItem(
        x: Float,
        y: Float,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        padX: Float,
        padY: Float,
    ): Boolean = x < left - padX || x > right + padX || y < top - padY || y > bottom + padY
}

/** One press on an item, from the finger going down until it is a tap, a hold, or cancelled. */
class TapHoldPress(private val holdSlop: Float) {
    /** What the pointer loop does after feeding an event. */
    enum class Step {
        /** Keep waiting. */
        WAIT,
        /** The finger lifted on the item before a hold started: open the app. */
        TAP,
        /** The deliberate hold time passed with the finger still: the hold starts. */
        HOLD,
        /** Another gesture took the pointer, the finger left the item, or the pointer was lost: nothing. */
        CANCEL,
    }

    /** The finger moved past the touch slop while down: it isn't still, so no hold starts. */
    var drifted = false
        private set

    private var finished = false

    /**
     * The finger is still down, [distance] from where it went down. [consumed]: another gesture took the
     * pointer. [outsideItem]: the finger left the item.
     */
    fun moved(consumed: Boolean, outsideItem: Boolean, distance: Float): Step {
        if (finished) return Step.CANCEL
        if (consumed || outsideItem) {
            finished = true
            return Step.CANCEL
        }
        if (distance > holdSlop) drifted = true
        return Step.WAIT
    }

    /** The finger lifted, [consumed] or [outsideItem] as for [moved]. A tap unless the gesture was taken or left the item. */
    fun lifted(consumed: Boolean, outsideItem: Boolean): Step {
        if (finished) return Step.CANCEL
        finished = true
        return if (consumed || outsideItem) Step.CANCEL else Step.TAP
    }

    /** The pointer was lost. */
    fun lost(): Step {
        finished = true
        return Step.CANCEL
    }

    /**
     * The deliberate hold time passed. The hold starts if the finger stayed still; if it drifted, keep
     * waiting, and lifting on the item is still a tap.
     */
    fun holdTimeReached(): Step {
        if (finished) return Step.CANCEL
        if (drifted) return Step.WAIT
        finished = true
        return Step.HOLD
    }
}
