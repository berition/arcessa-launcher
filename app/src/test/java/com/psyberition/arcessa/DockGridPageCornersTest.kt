package com.psyberition.arcessa

import com.psyberition.arcessa.ui.CardCorners
import com.psyberition.arcessa.ui.dockGridPageCorners
import com.psyberition.arcessa.ui.dockSlotCorners
import org.junit.Assert.assertEquals
import org.junit.Test

class DockGridPageCornersTest {
    private val all = CardCorners.All

    private fun page(
        occupied: List<Boolean>,
        cols: Int,
        rows: Int,
        page: Int,
        left: Boolean,
        group: Boolean,
    ) = dockGridPageCorners(occupied, cols, rows, page, left, group)

    private fun full(n: Int) = List(n) { true }

    @Test fun aSinglePageMatchesTheDockThatFits() {
        for (left in listOf(false, true)) {
            val occ = listOf(true, true, false, true, true, true, true)
            assertEquals(dockSlotCorners(occ, 4, 2, left), page(occ, 4, 2, 0, left, group = true))
        }
    }

    @Test fun oneRowPagesGroupAcrossTheBoundaryOnlyWhenOn() {
        // 1 row, 3 columns, 6 slots: right-handed, slot 0 is the rightmost, and page 1 is drawn to the left.
        val on0 = page(full(6), 3, 1, 0, left = false, group = true)
        val off0 = page(full(6), 3, 1, 0, left = false, group = false)
        val on1 = page(full(6), 3, 1, 1, left = false, group = true)
        val off1 = page(full(6), 3, 1, 1, left = false, group = false)
        // Page 0 slot 2 is its leftmost card, facing page 1.
        assertEquals(false, on0[2].topLeft)
        assertEquals(true, off0[2].topLeft)
        assertEquals(true, on0[0].topRight)
        // Page 1 slot 0 is its rightmost card, facing page 0.
        assertEquals(false, on1[0].topRight)
        assertEquals(true, off1[0].topRight)
        assertEquals(true, on1[2].topLeft)
    }

    @Test fun leftHandedMirrorsTheBoundary() {
        val on0 = page(full(6), 3, 1, 0, left = true, group = true)
        val off0 = page(full(6), 3, 1, 0, left = true, group = false)
        val on1 = page(full(6), 3, 1, 1, left = true, group = true)
        assertEquals(false, on0[2].topRight)
        assertEquals(true, off0[2].topRight)
        assertEquals(true, on0[0].topLeft)
        assertEquals(false, on1[0].topLeft)
        assertEquals(true, on1[2].topRight)
    }

    @Test fun multiRowPagesGroupByRowAndAnEmptySlotBreaksTheGroup() {
        // 2 columns x 2 rows, 8 slots: two pages. Right-handed: local 0 is bottom-right, 1 bottom-left, 2 top-right,
        // 3 top-left, and page 1 is drawn to the left, so page 0's left column (local 1 and 3) faces page 1.
        val occ = full(8).toMutableList()
        val on = page(occ, 2, 2, 0, left = false, group = true)
        assertEquals(false, on[3].topLeft)
        assertEquals(false, on[1].bottomLeft)
        assertEquals(false, on[1].topLeft)
        // Page 1's bottom-right card (global slot 4) faces page 0's bottom-left card: empty, that boundary corner
        // stays large, while the top row, whose facing card (global slot 6) is still there, stays grouped.
        occ[4] = false
        val broken = page(occ, 2, 2, 0, left = false, group = true)
        assertEquals(true, broken[1].bottomLeft)
        assertEquals(false, broken[3].topLeft)
        // An empty slot gets all large corners.
        assertEquals(all, page(occ, 2, 2, 1, left = false, group = true)[0])
        // Page 1's top-right card (global slot 6) faces page 0's top-left card.
        occ[4] = true
        occ[6] = false
        val topBroken = page(occ, 2, 2, 0, left = false, group = true)
        assertEquals(true, topBroken[3].topLeft)
        assertEquals(false, topBroken[1].bottomLeft)
    }

    @Test fun aShortLastPageHasOnlyItsSlots() {
        assertEquals(2, page(full(6), 2, 2, 1, left = false, group = true).size)
        assertEquals(0, page(full(4), 2, 2, 1, left = false, group = true).size)
    }
}
