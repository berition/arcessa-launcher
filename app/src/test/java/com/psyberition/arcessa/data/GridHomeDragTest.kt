package com.psyberition.arcessa.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dragging from the history or the search results onto Grid home (#172). */
class GridHomeDragTest {
    @Test fun onlyGridHomeTakesDragsFromHistoryAndSearch() {
        assertTrue(GridHomeDrag.canDragToHome(HomeMode.Grid))
        assertFalse(GridHomeDrag.canDragToHome(HomeMode.Minimal))
        assertFalse(GridHomeDrag.canDragToHome(HomeMode.History))
    }

    @Test fun aDragFromTheHistoryOverGridHomeIsCarried() {
        // The history is up over Grid home (swiped up, or the search bar focused) and nothing is typed.
        assertTrue(GridHomeDrag.carryHistoryDrag(grid = true, historyOverHome = true, draggingIn = false))
    }

    @Test fun searchResultsKeepFollowingTheirCard() {
        // Searching: the history over Grid home is not showing, and the results stay composed during the drag.
        assertFalse(GridHomeDrag.carryHistoryDrag(grid = true, historyOverHome = false, draggingIn = false))
        assertFalse(GridHomeDrag.carrySearchDrag())
    }

    @Test fun nothingIsCarriedOutsideGridHome() {
        assertFalse(GridHomeDrag.carryHistoryDrag(grid = false, historyOverHome = true, draggingIn = false))
        assertFalse(GridHomeDrag.carryHistoryDrag(grid = false, historyOverHome = false, draggingIn = false))
    }

    @Test fun aDragAlreadyOnDoesNotChangeHowLaterCardsStart() {
        assertFalse(GridHomeDrag.carryHistoryDrag(grid = true, historyOverHome = true, draggingIn = true))
    }

    @Test fun aDropHidesTheHistorySoTheItemIsSeenWhereItLanded() {
        assertFalse(GridHomeDrag.historyRevealedAfterDrag(dropped = true, revealedBefore = true))
        assertFalse(GridHomeDrag.historyRevealedAfterDrag(dropped = true, revealedBefore = false))
    }

    @Test fun aDragLetGoElsewhereBringsBackTheHistoryThatWasShowing() {
        assertTrue(GridHomeDrag.historyRevealedAfterDrag(dropped = false, revealedBefore = true))
        assertFalse(GridHomeDrag.historyRevealedAfterDrag(dropped = false, revealedBefore = false))
    }
}
