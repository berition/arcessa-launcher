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

    @Test fun gridUnderlayIsShownWhileClosedAndFadesOutAsTheSheetOpens() {
        assertEquals(1f, HistorySheet.underlayAlpha(0f), 0f)
        assertEquals(0.75f, HistorySheet.underlayAlpha(0.25f), 0.0001f)
        assertEquals(0.5f, HistorySheet.underlayAlpha(0.5f), 0.0001f)
        assertEquals(0.1f, HistorySheet.underlayAlpha(0.9f), 0.0001f)
        assertTrue(HistorySheet.underlayVisible(0f))
        assertTrue(HistorySheet.underlayVisible(0.9f))
    }

    @Test fun gridUnderlayIsGoneOnceTheSheetIsOpen() {
        assertEquals(0f, HistorySheet.underlayAlpha(1f), 0f)
        assertFalse(HistorySheet.underlayVisible(1f))
        // Out-of-range progress is treated as the nearest end.
        assertFalse(HistorySheet.underlayVisible(1.5f))
        assertEquals(1f, HistorySheet.underlayAlpha(-0.5f), 0f)
        // Not-a-number progress counts as closed, like [HistorySheet.clamp].
        assertEquals(1f, HistorySheet.underlayAlpha(Float.NaN), 0f)
    }

    @Test fun gridUnderlayTakesTouchesOnlyWhileTheSheetIsClosed() {
        assertTrue(HistorySheet.underlayInteractive(0f))
        assertFalse(HistorySheet.underlayInteractive(0.01f))
        assertFalse(HistorySheet.underlayInteractive(0.5f))
        assertFalse(HistorySheet.underlayInteractive(1f))
    }

    @Test fun leftoverPullDownPastTheListEndMovesTheSheet() {
        val pull = HistorySheetNestedPull()
        // Nothing left over (the list scrolled it): the sheet stays put.
        assertEquals(0f, pull.onPostScroll(0f, userInput = true, sheetShown = true), 0f)
        // Upward leftovers never start a pull.
        assertEquals(0f, pull.onPostScroll(-20f, userInput = true, sheetShown = true), 0f)
        assertFalse(pull.pulling)
        assertEquals(12f, pull.onPostScroll(12f, userInput = true, sheetShown = true), 0f)
        assertTrue(pull.pulling)
        assertEquals(8f, pull.onPostScroll(8f, userInput = true, sheetShown = true), 0f)
        assertEquals(20f, pull.pulledDownPx, 0f)
    }

    @Test fun flingsAndAClosedSheetDoNotStartANestedPull() {
        val pull = HistorySheetNestedPull()
        assertEquals(0f, pull.onPostScroll(30f, userInput = false, sheetShown = true), 0f)
        assertEquals(0f, pull.onPostScroll(30f, userInput = true, sheetShown = false), 0f)
        assertEquals(0f, pull.onPostScroll(Float.NaN, userInput = true, sheetShown = true), 0f)
        assertFalse(pull.pulling)
    }

    @Test fun upwardMovesPushAPartlyPulledSheetBackUpBeforeTheListScrolls() {
        val pull = HistorySheetNestedPull()
        // Before any pull, upward moves go to the list.
        assertEquals(0f, pull.onPreScroll(-15f, userInput = true, sheetProgress = 1f), 0f)
        pull.onPostScroll(40f, userInput = true, sheetShown = true)
        // Sheet part way down: the upward move goes to the sheet.
        assertEquals(-15f, pull.onPreScroll(-15f, userInput = true, sheetProgress = 0.96f), 0f)
        assertEquals(25f, pull.pulledDownPx, 0f)
        // Downward moves are not taken before the list.
        assertEquals(0f, pull.onPreScroll(10f, userInput = true, sheetProgress = 0.96f), 0f)
        // Flings do not move the sheet.
        assertEquals(0f, pull.onPreScroll(-10f, userInput = false, sheetProgress = 0.96f), 0f)
        // Back at fully open: upward moves scroll the list again.
        assertEquals(0f, pull.onPreScroll(-10f, userInput = true, sheetProgress = 1f), 0f)
    }

    @Test fun stoppingTheScrollEndsThePullOnce() {
        val pull = HistorySheetNestedPull()
        assertFalse(pull.onScrollStopped())
        pull.onPostScroll(40f, userInput = true, sheetShown = true)
        assertTrue(pull.onScrollStopped())
        assertFalse(pull.pulling)
        assertEquals(0f, pull.pulledDownPx, 0f)
        assertFalse(pull.onScrollStopped())
    }
}
