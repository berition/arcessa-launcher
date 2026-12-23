package com.psyberition.arcessa

import com.psyberition.arcessa.ui.CardCorners
import com.psyberition.arcessa.ui.dockPageCorners
import org.junit.Assert.assertEquals
import org.junit.Test

class DockPageCornersTest {
    /** [l] / [r]: the left / right corners are large (no neighbour on that side). */
    private fun c(l: Boolean, r: Boolean) = CardCorners(topLeft = l, topRight = r, bottomLeft = l, bottomRight = r)
    private val all = c(true, true)
    private val none = c(false, false)
    private val leftOnly = c(true, false)
    private val rightOnly = c(false, true)

    private fun page(counts: List<Int>, slots: Int, page: Int, left: Boolean, group: Boolean) =
        dockPageCorners(counts, slots, page, left, group)

    @Test fun groupedAcrossPagesKeepsBoundaryCornersSmallWhenOn() {
        // Right-handed, 5 + 4: page 1 is drawn left to right, its last card faces page 0 on the right.
        assertEquals(listOf(leftOnly, none, none, none, rightOnly), page(listOf(5, 4), 5, 0, left = false, group = false))
        assertEquals(listOf(none, none, none, none, rightOnly), page(listOf(5, 4), 5, 0, left = false, group = true))
        assertEquals(listOf(leftOnly, none, none, rightOnly), page(listOf(5, 4), 5, 1, left = false, group = false))
        assertEquals(listOf(leftOnly, none, none, none), page(listOf(5, 4), 5, 1, left = false, group = true))
    }

    @Test fun leftHandedMirrorsTheBoundary() {
        // Left-handed, page 0 is drawn on the left; page 1's cards pack to the left.
        assertEquals(listOf(leftOnly, none, none, none, rightOnly), page(listOf(5, 4), 5, 0, left = true, group = false))
        assertEquals(listOf(leftOnly, none, none, none, none), page(listOf(5, 4), 5, 0, left = true, group = true))
        assertEquals(listOf(leftOnly, none, none, rightOnly), page(listOf(5, 4), 5, 1, left = true, group = false))
        assertEquals(listOf(none, none, none, rightOnly), page(listOf(5, 4), 5, 1, left = true, group = true))
    }

    @Test fun outerEndsOfTheFirstAndLastPageStayLarge() {
        // Three full pages: the middle page groups on both sides when on, the outer ends never do.
        assertEquals(listOf(none, none, rightOnly), page(listOf(3, 3, 3), 3, 0, left = false, group = true))
        assertEquals(listOf(none, none, none), page(listOf(3, 3, 3), 3, 1, left = false, group = true))
        assertEquals(listOf(leftOnly, none, none), page(listOf(3, 3, 3), 3, 2, left = false, group = true))
        assertEquals(listOf(leftOnly, none, rightOnly), page(listOf(3, 3, 3), 3, 1, left = false, group = false))
    }

    @Test fun aSinglePageIsGroupedLikeADockRow() {
        assertEquals(listOf(leftOnly, none, rightOnly), page(listOf(3), 3, 0, left = false, group = true))
        assertEquals(listOf(leftOnly, none, rightOnly), page(listOf(3), 3, 0, left = false, group = false))
        assertEquals(listOf(all), page(listOf(1), 5, 0, left = true, group = true))
    }

    @Test fun singleSlotPagesGroupOnlyWhenOn() {
        assertEquals(listOf(all), page(listOf(1, 1), 1, 0, left = false, group = false))
        assertEquals(listOf(rightOnly), page(listOf(1, 1), 1, 0, left = false, group = true))
        assertEquals(emptyList<CardCorners>(), page(listOf(5, 0), 5, 1, left = false, group = true))
    }
}
