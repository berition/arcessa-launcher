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
    ) = dockGridPageCorners(occupied, cols, rows, page, left)

    private fun full(n: Int) = List(n) { true }

    @Test fun aSinglePageMatchesTheDockThatFits() {
        for (left in listOf(false, true)) {
            val occ = listOf(true, true, false, true, true, true, true)
            assertEquals(dockSlotCorners(occ, 4, 2, left), page(occ, 4, 2, 0, left))
        }
    }

    @Test fun oneRowPagesKeepTheirOwnLargeCornersAtTheBoundary() {
        // 1 row, 3 columns, 6 slots: right-handed, slot 0 is the rightmost, and page 1 is drawn to the left.
        val p0 = page(full(6), 3, 1, 0, left = false)
        val p1 = page(full(6), 3, 1, 1, left = false)
        // Page 0 slot 2 is its leftmost card, facing page 1.
        assertEquals(true, p0[2].topLeft)
        assertEquals(true, p0[0].topRight)
        // Page 1 slot 0 is its rightmost card, facing page 0.
        assertEquals(true, p1[0].topRight)
        assertEquals(true, p1[2].topLeft)
        // Within a page, neighbouring cards still share small corners.
        assertEquals(false, p0[1].topLeft)
        assertEquals(false, p0[1].topRight)
    }

    @Test fun leftHandedKeepsTheBoundaryCornersLargeToo() {
        val p0 = page(full(6), 3, 1, 0, left = true)
        val p1 = page(full(6), 3, 1, 1, left = true)
        assertEquals(true, p0[2].topRight)
        assertEquals(true, p0[0].topLeft)
        assertEquals(true, p1[0].topLeft)
        assertEquals(true, p1[2].topRight)
    }

    @Test fun multiRowPagesGroupByRowWithinThePageAndAnEmptySlotBreaksTheGroup() {
        // 2 columns x 2 rows, 8 slots: two pages. Right-handed: local 0 is bottom-right, 1 bottom-left, 2 top-right,
        // 3 top-left, and page 1 is drawn to the left, so page 0's left column (local 1 and 3) faces page 1.
        val occ = full(8).toMutableList()
        val p0 = page(occ, 2, 2, 0, left = false)
        assertEquals(true, p0[3].topLeft)
        assertEquals(true, p0[1].bottomLeft)
        // The two rows of a column group with each other.
        assertEquals(false, p0[1].topLeft)
        // An empty slot breaks the group beside it, and gets all large corners itself.
        occ[0] = false
        val broken = page(occ, 2, 2, 0, left = false)
        assertEquals(true, broken[1].bottomRight)
        assertEquals(all, broken[0])
    }

    @Test fun aShortLastPageHasOnlyItsSlots() {
        assertEquals(2, page(full(6), 2, 2, 1, left = false).size)
        assertEquals(0, page(full(4), 2, 2, 1, left = false).size)
    }
}
