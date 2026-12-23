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

    private fun page(counts: List<Int>, slots: Int, page: Int, left: Boolean) =
        dockPageCorners(counts, slots, page, left)

    @Test fun eachPageKeepsItsOwnLargeCornersAtThePageBoundary() {
        // Right-handed, 5 + 4: page 1 is drawn left to right, its last card faces page 0 on the right.
        assertEquals(listOf(leftOnly, none, none, none, rightOnly), page(listOf(5, 4), 5, 0, left = false))
        assertEquals(listOf(leftOnly, none, none, rightOnly), page(listOf(5, 4), 5, 1, left = false))
    }

    @Test fun leftHandedKeepsTheBoundaryCornersLargeToo() {
        // Left-handed, page 0 is drawn on the left; page 1's cards pack to the left.
        assertEquals(listOf(leftOnly, none, none, none, rightOnly), page(listOf(5, 4), 5, 0, left = true))
        assertEquals(listOf(leftOnly, none, none, rightOnly), page(listOf(5, 4), 5, 1, left = true))
    }

    @Test fun aMiddlePageKeepsLargeCornersOnBothSides() {
        assertEquals(listOf(leftOnly, none, rightOnly), page(listOf(3, 3, 3), 3, 1, left = false))
    }

    @Test fun aSinglePageIsGroupedLikeADockRow() {
        assertEquals(listOf(leftOnly, none, rightOnly), page(listOf(3), 3, 0, left = false))
        assertEquals(listOf(all), page(listOf(1), 5, 0, left = true))
    }

    @Test fun singleSlotPagesStaySeparateAndAnEmptyPageHasNoCorners() {
        assertEquals(listOf(all), page(listOf(1, 1), 1, 0, left = false))
        assertEquals(emptyList<CardCorners>(), page(listOf(5, 0), 5, 1, left = false))
    }
}
