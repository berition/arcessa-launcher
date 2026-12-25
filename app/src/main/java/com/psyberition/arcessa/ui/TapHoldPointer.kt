package com.psyberition.arcessa.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import com.psyberition.arcessa.data.TapHold
import com.psyberition.arcessa.data.TapHoldPress
import kotlinx.coroutines.withTimeoutOrNull

/** One pointer event as the tap/hold loop sees it, after every gesture has had its say (#203). */
internal class SeenChange(val change: PointerInputChange, val consumed: Boolean)

/**
 * The next event for [id]: read on the Main pass, then again on the Final pass, so a parent scroll or the
 * pager that takes the pointer on this event shows up as consumed (as Compose's own tap detection does).
 */
internal suspend fun AwaitPointerEventScope.awaitSeenChange(id: PointerId): SeenChange? {
    val main = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == id } ?: return null
    val mainConsumed = main.isConsumed
    val final = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == id } ?: main
    return SeenChange(final, mainConsumed || final.isConsumed)
}

/**
 * Follows a press on an item from just after the finger went down until it is a tap, a hold, or cancelled,
 * using the shared [TapHoldPress] rules (#203). [outsideItem] tells whether a position (in the loop's own
 * coordinates) has left the item. Returns [TapHoldPress.Step.TAP], [TapHoldPress.Step.HOLD] or
 * [TapHoldPress.Step.CANCEL]; on a tap the up event is consumed.
 */
internal suspend fun AwaitPointerEventScope.awaitTapOrHold(
    id: PointerId,
    start: Offset,
    outsideItem: (Offset) -> Boolean,
): TapHoldPress.Step {
    val press = TapHoldPress(viewConfiguration.touchSlop)
    fun feed(seen: SeenChange?): TapHoldPress.Step {
        if (seen == null) return press.lost()
        val change = seen.change
        val outside = outsideItem(change.position)
        return if (!change.pressed) {
            press.lifted(seen.consumed, outside).also { if (it == TapHoldPress.Step.TAP) change.consume() }
        } else {
            press.moved(seen.consumed, outside, (change.position - start).getDistance())
        }
    }
    val holdTime = TapHold.deliberateHoldTimeoutMillis(viewConfiguration.longPressTimeoutMillis)
    val beforeHold = withTimeoutOrNull(holdTime) {
        var step = TapHoldPress.Step.WAIT
        while (step == TapHoldPress.Step.WAIT) step = feed(awaitSeenChange(id))
        step
    }
    when (beforeHold) {
        TapHoldPress.Step.TAP, TapHoldPress.Step.CANCEL -> return beforeHold
        TapHoldPress.Step.HOLD -> return TapHoldPress.Step.HOLD
        // Null: the hold time passed. WAIT can't come out of the loop.
        else -> Unit
    }
    if (press.holdTimeReached() == TapHoldPress.Step.HOLD) return TapHoldPress.Step.HOLD
    // The finger drifted past the slop but stayed on the item: no hold; lifting on the item is still a tap.
    while (true) {
        val step = feed(awaitSeenChange(id))
        if (step != TapHoldPress.Step.WAIT) return step
    }
}
