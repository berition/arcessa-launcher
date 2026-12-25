package com.psyberition.arcessa.data

import com.psyberition.arcessa.data.TapHoldPress.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #203: a tap on an app survives small finger movement on the item; a hold needs a deliberate press. */
class TapHoldTest {
    private val slop = 8f

    @Test fun aStillPressLiftedBeforeTheHoldIsATap() {
        val p = TapHoldPress(slop)
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = 1f))
        assertEquals(Step.TAP, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun driftPastTheSlopInsideTheItemStillTapsOnLift() {
        val p = TapHoldPress(slop)
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = slop + 4f))
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = slop * 3))
        assertEquals(Step.TAP, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun driftTakenByAParentScrollDoesNotTap() {
        val p = TapHoldPress(slop)
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = slop / 2))
        assertEquals(Step.CANCEL, p.moved(consumed = true, outsideItem = false, distance = slop + 4f))
        assertEquals(Step.CANCEL, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun anUpConsumedByAScrollDoesNotTap() {
        val p = TapHoldPress(slop)
        p.moved(consumed = false, outsideItem = false, distance = slop + 4f)
        assertEquals(Step.CANCEL, p.lifted(consumed = true, outsideItem = false))
    }

    @Test fun leavingTheItemBeforeTheLiftDoesNotTap() {
        val p = TapHoldPress(slop)
        assertEquals(Step.CANCEL, p.moved(consumed = false, outsideItem = true, distance = slop * 5))
        assertEquals(Step.CANCEL, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun liftingOutsideTheItemDoesNotTap() {
        val p = TapHoldPress(slop)
        assertEquals(Step.CANCEL, p.lifted(consumed = false, outsideItem = true))
    }

    @Test fun aLostPointerCancels() {
        val p = TapHoldPress(slop)
        assertEquals(Step.CANCEL, p.lost())
        assertEquals(Step.CANCEL, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun aSlightlySlowTapBeforeTheDeliberateHoldTimeIsATapNotAHold() {
        // The platform long-press time (400 ms) passes, but the deliberate hold time is later, so a lift at
        // 450 ms is still judged as a lift before the hold.
        val holdTime = TapHold.deliberateHoldTimeoutMillis(400L)
        assertTrue(450L > 400L && 450L < holdTime)
        val p = TapHoldPress(slop)
        assertEquals(Step.TAP, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun aDeliberateStillHoldStartsTheHoldAndTheLiftIsNotATap() {
        val p = TapHoldPress(slop)
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = 2f))
        assertEquals(Step.HOLD, p.holdTimeReached())
        assertEquals(Step.CANCEL, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun driftPastTheHoldSlopWhileWaitingMeansNoHoldButTheLiftStillTaps() {
        val p = TapHoldPress(slop)
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = slop + 1f))
        assertTrue(p.drifted)
        assertEquals(Step.WAIT, p.holdTimeReached())
        // Drifting back doesn't make it still again.
        assertEquals(Step.WAIT, p.moved(consumed = false, outsideItem = false, distance = 0f))
        assertEquals(Step.TAP, p.lifted(consumed = false, outsideItem = false))
    }

    @Test fun driftThenLeavingTheItemOrAScrollTakingOverCancels() {
        val left = TapHoldPress(slop)
        left.moved(consumed = false, outsideItem = false, distance = slop + 1f)
        left.holdTimeReached()
        assertEquals(Step.CANCEL, left.moved(consumed = false, outsideItem = true, distance = slop * 6))

        val scrolled = TapHoldPress(slop)
        scrolled.moved(consumed = false, outsideItem = false, distance = slop + 1f)
        scrolled.holdTimeReached()
        assertEquals(Step.CANCEL, scrolled.moved(consumed = true, outsideItem = false, distance = slop * 2))
        assertEquals(Step.CANCEL, scrolled.lifted(consumed = false, outsideItem = false))
    }

    @Test fun theDeliberateHoldTimeAddsAMarginToThePlatformTime() {
        assertEquals(600L, TapHold.deliberateHoldTimeoutMillis(400L))
        // A longer accessibility long-press setting is kept and still gets the margin.
        assertEquals(1200L, TapHold.deliberateHoldTimeoutMillis(1000L))
    }

    @Test fun theItemBoundsAllowTheExtraTouchMargin() {
        // Item 0..100 x 0..50, margin 10 x 6.
        assertFalse(TapHold.isOutsideItem(50f, 25f, 0f, 0f, 100f, 50f, 10f, 6f))
        assertFalse(TapHold.isOutsideItem(-9f, 55f, 0f, 0f, 100f, 50f, 10f, 6f))
        assertFalse(TapHold.isOutsideItem(110f, -6f, 0f, 0f, 100f, 50f, 10f, 6f))
        assertTrue(TapHold.isOutsideItem(-11f, 25f, 0f, 0f, 100f, 50f, 10f, 6f))
        assertTrue(TapHold.isOutsideItem(50f, 57f, 0f, 0f, 100f, 50f, 10f, 6f))
        // A slot placed away from the origin (reorder container coordinates).
        assertFalse(TapHold.isOutsideItem(215f, 310f, 200f, 300f, 260f, 360f, 0f, 0f))
        assertTrue(TapHold.isOutsideItem(265f, 310f, 200f, 300f, 260f, 360f, 0f, 0f))
    }
}
