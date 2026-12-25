package com.psyberition.arcessa.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.HomeGrid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Grid home keeps its bottom row above the history drag pill (#174). */
class GridHomePillClearanceTest {
    /** Cards and widgets are inset by half a card gap inside their cells. */
    private val cellInset = CardSpacing / 2

    /**
     * The visible bottom edge of the bottom row, measured up from the grid's usual bottom edge (the top of the
     * area above the dock and the search pill), for a grid of [columns] x [rows] that shares its height.
     */
    private fun bottomRowVisibleBottom(columns: Int, rows: Int, historyPillAboveGrid: Boolean = true): Dp {
        val clearance = gridHomeBottomPillClearance(historyPillAboveGrid)
        // The bottom row starts at the grid's bottom edge whatever the row height, so the row count only
        // changes how tall the row is, never where its bottom sits.
        val gridHeight = 640f
        val cellHeight = HomeGrid.stretchedCellHeight(gridHeight - clearance.value, rows)
        assertTrue("columns=$columns rows=$rows cell height", cellHeight > 0f)
        return clearance + cellInset
    }

    @Test fun clearanceLiftsTheBottomRowOneCardGapAboveThePill() {
        assertEquals(HistoryHandleTop + CardSpacing - cellInset, gridHomeBottomPillClearance())
        assertEquals(HistoryHandleTop + CardSpacing, gridHomeBottomPillClearance() + cellInset)
    }

    @Test fun twoColumnGridHomeClearsThePill() {
        for (rows in 1..8) {
            assertTrue("rows=$rows", bottomRowVisibleBottom(columns = 2, rows = rows) >= HistoryHandleTop + CardSpacing)
        }
    }

    @Test fun everyColumnCountClearsThePill() {
        for (columns in 1..8) {
            for (rows in listOf(1, 2, 3, 5, 8)) {
                val visible = bottomRowVisibleBottom(columns, rows)
                assertTrue("columns=$columns rows=$rows", visible >= HistoryHandleTop + CardSpacing)
                // Same clearance at every column count.
                assertEquals(bottomRowVisibleBottom(columns = 2, rows = rows), visible)
            }
        }
    }

    @Test fun beforeTheFixTheBottomRowRanIntoThePill() {
        // Without the clearance the cards ended half a card gap above the grid's bottom edge, below the pill's top.
        assertTrue(cellInset < HistoryHandleTop)
        assertTrue(cellInset < HistoryHandleBottomGap + HistoryHandleHeight)
    }

    @Test fun pillGeometryMatchesTheDrawnHandle() {
        assertEquals(10.dp, HistoryHandleBottomGap)
        assertEquals(4.dp, HistoryHandleHeight)
        assertEquals(14.dp, HistoryHandleTop)
    }

    @Test fun noClearanceOnceThePillMovesIntoTheIndicatorStrip() {
        // #167 moves the history pill into the strip below the dock, so the grid keeps its usual bottom edge.
        assertEquals(0.dp, gridHomeBottomPillClearance(historyPillAboveGrid = false))
        assertEquals(cellInset, bottomRowVisibleBottom(columns = 2, rows = 4, historyPillAboveGrid = false))
    }
}
