package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorySheetTest {
    private val travel = 1000f
    private val distance = 56f
    private val fling = 125f

    private fun settle(
        progress: Float,
        start: Float,
        velocityUp: Float = 0f,
        cancelled: Boolean = false,
    ) = HistorySheet.settlesOpen(progress, start, velocityUp, travel, distance, fling, cancelled)

    @Test fun progressFollowsTheFingerAndStaysBetweenClosedAndOpen() {
        assertEquals(0f, HistorySheet.progressAfterDrag(0f, 0f, travel), 0f)
        assertEquals(0.3f, HistorySheet.progressAfterDrag(0f, 300f, travel), 0.0001f)
        assertEquals(1f, HistorySheet.progressAfterDrag(0f, 1500f, travel), 0f)
        // Dragging back down while opening returns toward closed, never below it.
        assertEquals(0.1f, HistorySheet.progressAfterDrag(0f, 100f, travel), 0.0001f)
        assertEquals(0f, HistorySheet.progressAfterDrag(0f, -200f, travel), 0f)
    }

    @Test fun draggingDownFromOpenClosesWithTheFinger() {
        assertEquals(0.7f, HistorySheet.progressAfterDrag(1f, -300f, travel), 0.0001f)
        assertEquals(0f, HistorySheet.progressAfterDrag(1f, -1400f, travel), 0f)
        assertEquals(1f, HistorySheet.progressAfterDrag(1f, 200f, travel), 0f)
        assertEquals(0.5f, HistorySheet.clamp(0.5f), 0f)
        assertEquals(1f, HistorySheet.clamp(4f), 0f)
        assertEquals(0f, HistorySheet.clamp(-1f), 0f)
        assertEquals(0.4f, HistorySheet.progressAfterDrag(0.4f, 100f, 0f), 0.0001f)
    }

    @Test fun fromClosedItOpensOnceDraggedFarEnough() {
        assertTrue(settle(progress = 0.056f, start = 0f))
        assertTrue(settle(progress = 0.4f, start = 0f))
        assertFalse(settle(progress = 0.055f, start = 0f))
        assertFalse(settle(progress = 0f, start = 0f))
    }

    @Test fun fromOpenItClosesOncePulledFarEnough() {
        assertFalse(settle(progress = 0.943f, start = 1f))
        assertFalse(settle(progress = 0.5f, start = 1f))
        assertTrue(settle(progress = 0.95f, start = 1f))
        assertTrue(settle(progress = 1f, start = 1f))
    }

    @Test fun aFlingSettlesInItsDirectionEvenAfterAShortDrag() {
        assertTrue(settle(progress = 0.02f, start = 0f, velocityUp = fling))
        assertFalse(settle(progress = 0.2f, start = 0f, velocityUp = -fling))
        assertFalse(settle(progress = 0.98f, start = 1f, velocityUp = -fling))
        assertTrue(settle(progress = 0.8f, start = 1f, velocityUp = fling))
        // Slower than a fling: the distance decides.
        assertFalse(settle(progress = 0.02f, start = 0f, velocityUp = fling - 1f))
        assertTrue(settle(progress = 0.98f, start = 1f, velocityUp = -(fling - 1f)))
    }

    @Test fun aCancelledDragGoesBackToWhereItBegan() {
        assertFalse(settle(progress = 0.9f, start = 0f, velocityUp = 2000f, cancelled = true))
        assertTrue(settle(progress = 0.1f, start = 1f, velocityUp = -2000f, cancelled = true))
    }

    @Test fun reducedMotionKeepsTheSameSettleAndOnlySkipsTheAnimation() {
        // The settle decision takes no motion flag: reduced motion changes only whether it animates.
        assertTrue(HistorySheet.animatesSettle(animationsEnabled = true, animateHide = true, settlingOpen = true))
        assertFalse(HistorySheet.animatesSettle(animationsEnabled = false, animateHide = true, settlingOpen = true))
        assertFalse(HistorySheet.animatesSettle(animationsEnabled = false, animateHide = true, settlingOpen = false))
        // A hide made while the launcher is out of sight is not animated (#39).
        assertFalse(HistorySheet.animatesSettle(animationsEnabled = true, animateHide = false, settlingOpen = false))
        assertTrue(HistorySheet.animatesSettle(animationsEnabled = true, animateHide = false, settlingOpen = true))
    }

    @Test fun minimalAndGridShareTheSheetAndHistoryModeHasNone() {
        assertTrue(HistorySheet.usesSheet(HomeMode.Minimal))
        assertTrue(HistorySheet.usesSheet(HomeMode.Grid))
        assertFalse(HistorySheet.usesSheet(HomeMode.History))
        for (mode in HomeMode.entries) assertEquals(MinimalHome.hasSlider(mode), HistorySheet.usesSheet(mode))
    }
}
