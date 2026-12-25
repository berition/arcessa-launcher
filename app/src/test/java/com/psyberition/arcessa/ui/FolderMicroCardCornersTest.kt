package com.psyberition.arcessa.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.FolderMicroCards
import com.psyberition.arcessa.data.FolderMicroCards.Cell
import org.junit.Assert.assertEquals
import org.junit.Test

/** Folder micro cards inherit the slot's grouped outer corners (#173). */
class FolderMicroCardCornersTest {
    private val large = CardCornerRadius
    private val grouped = CardInnerCornerRadius
    private val inner = 4.dp

    /** Every combination of the slot's four corners. */
    private val allSlots: List<CardCorners> = (0 until 16).map { m ->
        CardCorners(topLeft = m and 1 != 0, topRight = m and 2 != 0, bottomLeft = m and 4 != 0, bottomRight = m and 8 != 0)
    }

    private fun microCorners(layout: FolderMicroCards.Layout, cell: Cell) = cardCorners(
        above = FolderMicroCards.touches(layout, cell, 0),
        below = FolderMicroCards.touches(layout, cell, 1),
        left = FolderMicroCards.touches(layout, cell, 2),
        right = FolderMicroCards.touches(layout, cell, 3),
    )

    private fun radii(count: Int, left: Boolean, wide: Boolean, slot: CardCorners) =
        FolderMicroCards.layout(count, left, wide).let { l -> l.cells.sortedBy { it.appIndex }.map { microCardCornerRadii(microCorners(l, it), slot) } }

    private fun r(topLeft: Dp, topRight: Dp, bottomLeft: Dp, bottomRight: Dp) = MicroCardCornerRadii(topLeft, topRight, bottomLeft, bottomRight)

    @Test fun loneSlotKeepsLargeOuterCornersAsBefore() {
        // One app: the single micro card is the whole slot.
        assertEquals(listOf(r(large, large, large, large)), radii(1, false, false, CardCorners.All))
        // Two apps stacked: top card owns the top corners, bottom card the bottom ones.
        val stacked = radii(2, false, false, CardCorners.All)
        val top = FolderMicroCards.layout(2, false, false).cells.first { it.appIndex == 1 }
        assertEquals(0, top.row)
        assertEquals(r(large, large, inner, inner), stacked[1])
        assertEquals(r(inner, inner, large, large), stacked[0])
        // Four apps: each micro card has exactly one outer corner, the slot's corner on its side.
        for (left in listOf(false, true)) {
            val l = FolderMicroCards.layout(4, left, false)
            for (cell in l.cells) {
                val got = microCardCornerRadii(microCorners(l, cell), CardCorners.All)
                val flags = listOf(got.topLeft, got.topRight, got.bottomLeft, got.bottomRight)
                assertEquals(1, flags.count { it == large })
                assertEquals(3, flags.count { it == inner })
            }
        }
    }

    @Test fun oneAppTakesEverySlotCorner() {
        for (left in listOf(false, true)) for (wide in listOf(false, true)) for (slot in allSlots) {
            fun s(b: Boolean) = if (b) large else grouped
            assertEquals(listOf(r(s(slot.topLeft), s(slot.topRight), s(slot.bottomLeft), s(slot.bottomRight))), radii(1, left, wide, slot))
        }
    }

    @Test fun everyOuterCornerFollowsTheSlotsCornerOnItsSide() {
        for (count in 1..6) for (left in listOf(false, true)) for (wide in listOf(false, true)) for (slot in allSlots) {
            val l = FolderMicroCards.layout(count, left, wide)
            for (cell in l.cells) {
                val got = microCardCornerRadii(microCorners(l, cell), slot)
                val onTop = cell.row == 0
                val onBottom = cell.row + cell.rowSpan == l.rows
                val onLeft = cell.column == 0
                val onRight = cell.column + cell.columnSpan == l.columns
                fun expected(gridOuter: Boolean, slotLarge: Boolean) = when {
                    !gridOuter -> inner
                    slotLarge -> large
                    else -> grouped
                }
                val where = "count=$count left=$left wide=$wide slot=$slot cell=$cell"
                assertEquals(where, expected(onTop && onLeft, slot.topLeft), got.topLeft)
                assertEquals(where, expected(onTop && onRight, slot.topRight), got.topRight)
                assertEquals(where, expected(onBottom && onLeft, slot.bottomLeft), got.bottomLeft)
                assertEquals(where, expected(onBottom && onRight, slot.bottomRight), got.bottomRight)
            }
        }
    }

    @Test fun fullyGroupedSlotMakesEveryCornerSmall() {
        val none = CardCorners(false, false, false, false)
        for (count in 1..6) for (left in listOf(false, true)) for (wide in listOf(false, true)) {
            for (got in radii(count, left, wide, none)) {
                for (v in listOf(got.topLeft, got.topRight, got.bottomLeft, got.bottomRight)) {
                    assertEquals(if (v == inner) inner else grouped, v)
                }
            }
        }
        // Inner corners never change with the slot.
        for (slot in allSlots) {
            val four = radii(4, false, false, slot)
            val l = FolderMicroCards.layout(4, false, false)
            for ((i, cell) in l.cells.sortedBy { it.appIndex }.withIndex()) {
                val m = microCorners(l, cell)
                if (!m.topLeft) assertEquals(inner, four[i].topLeft)
                if (!m.topRight) assertEquals(inner, four[i].topRight)
                if (!m.bottomLeft) assertEquals(inner, four[i].bottomLeft)
                if (!m.bottomRight) assertEquals(inner, four[i].bottomRight)
            }
        }
    }

    @Test fun rowAndColumnGroupedSlots() {
        // Top row of a block: bottom corners grouped.
        val topRow = CardCorners(topLeft = true, topRight = true, bottomLeft = false, bottomRight = false)
        // Left card of a side-by-side pair: right corners grouped.
        val leftOfPair = CardCorners(topLeft = true, topRight = false, bottomLeft = true, bottomRight = false)
        // Middle of a column: only... none large.
        // Two apps side by side on a wide card, in a slot at the left of a pair.
        val side = FolderMicroCards.layout(2, leftHanded = true, wide = true)
        val leftCell = side.cells.first { it.column == 0 }
        val rightCell = side.cells.first { it.column == 1 }
        assertEquals(r(large, inner, large, inner), microCardCornerRadii(microCorners(side, leftCell), leftOfPair))
        assertEquals(r(inner, grouped, inner, grouped), microCardCornerRadii(microCorners(side, rightCell), leftOfPair))
        // Three apps in a top-row slot: the lone top card spans the width and owns both top corners.
        val three = FolderMicroCards.layout(3, leftHanded = false, wide = false)
        val topCard = three.cells.first { it.appIndex == 2 }
        assertEquals(r(large, large, inner, inner), microCardCornerRadii(microCorners(three, topCard), topRow))
        for (cell in three.cells.filter { it.appIndex != 2 }) {
            val got = microCardCornerRadii(microCorners(three, cell), topRow)
            assertEquals(grouped, if (cell.column == 0) got.bottomLeft else got.bottomRight)
        }
        // Single large corners.
        val onlyTopLeft = CardCorners(topLeft = true, topRight = false, bottomLeft = false, bottomRight = false)
        val four = FolderMicroCards.layout(4, true, false)
        val tl = four.cells.first { it.row == 0 && it.column == 0 }
        assertEquals(r(large, inner, inner, inner), microCardCornerRadii(microCorners(four, tl), onlyTopLeft))
        val br = four.cells.first { it.row == 1 && it.column == 1 }
        assertEquals(r(inner, inner, inner, grouped), microCardCornerRadii(microCorners(four, br), onlyTopLeft))
    }
}
