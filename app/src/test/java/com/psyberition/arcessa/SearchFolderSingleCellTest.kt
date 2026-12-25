package com.psyberition.arcessa

import com.psyberition.arcessa.ui.CardCorners
import com.psyberition.arcessa.ui.GridRow
import com.psyberition.arcessa.ui.gridCorners
import com.psyberition.arcessa.ui.gridRows
import com.psyberition.arcessa.ui.pairCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Search results (#178): a folder tile stays one cell wide whatever the result count, while a lone app in a
 * two-column row still takes the whole row. Results are modelled as names; "F" marks the folder.
 */
class SearchFolderSingleCellTest {
    private val folder: (String) -> Boolean = { it.startsWith("F") }

    /** [count] results whose last one is the folder, as search lists folders after the other matches. */
    private fun results(count: Int) = (1 until count).map { "a$it" } + "F"

    private fun rows(items: List<String>, columns: Int, lock: Boolean = true) =
        gridRows(items, { false }, columns, singleCell = if (lock) folder else { _ -> false })

    @Test fun loneFolderInTwoColumnsStaysOneCellForEveryResultCount() {
        for (count in 1..6) {
            val r = rows(results(count), columns = 2)
            val last = r.last()
            if (count % 2 == 1) {
                assertEquals("count $count", GridRow.Pair("F", null), last)
            } else {
                assertTrue("count $count: $last", last is GridRow.Pair && (last as GridRow.Pair).second == "F")
            }
            assertTrue("count $count", r.none { it is GridRow.Single })
        }
    }

    @Test fun loneAppInTwoColumnsStillTakesTheWholeRow() {
        assertEquals(listOf(GridRow.Single("a1")), rows(listOf("a1"), columns = 2))
        assertEquals(listOf(GridRow.Pair("a1", "F"), GridRow.Single("a2")), rows(listOf("a1", "F", "a2"), columns = 2))
        // Without the lock (history, the drawer) a lone folder keeps the old full-width row.
        assertEquals(listOf(GridRow.Single("F")), rows(listOf("F"), columns = 2, lock = false))
    }

    @Test fun oneColumnKeepsEveryCardOnItsOwnFullWidthRow() {
        for (count in 1..4) {
            assertEquals(results(count).map { GridRow.Single(it) }, rows(results(count), columns = 1))
        }
    }

    @Test fun threeOrMoreColumnsKeepFoldersInTheirColumn() {
        for (columns in 3..5) {
            for (count in 1..6) {
                val items = results(count)
                val r = rows(items, columns)
                assertEquals("columns $columns count $count", rows(items, columns, lock = false), r)
                assertTrue(r.all { it is GridRow.Tiles })
                assertEquals(items, r.flatMap { (it as GridRow.Tiles).items })
                assertTrue(r.all { (it as GridRow.Tiles).items.size <= columns })
            }
        }
    }

    @Test fun folderAloneBeforeAFullWidthItemStaysOneCell() {
        val r = gridRows(listOf("a1", "F", "H", "a2"), { it == "H" }, 2, singleCell = folder)
        assertEquals(listOf(GridRow.Pair("a1", "F"), GridRow.Full("H"), GridRow.Single("a2")), r)
        val s = gridRows(listOf("F", "H"), { it == "H" }, 2, singleCell = folder)
        assertEquals(listOf(GridRow.Pair("F", null), GridRow.Full("H")), s)
    }

    @Test fun loneFolderSitsInTheThumbColumnForBothHands() {
        val r = rows(results(3), columns = 2)
        val corners = gridCorners(r, 1)
        val right = pairCells(r[1] as GridRow.Pair<String>, corners, leftHanded = false)
        assertNull(right[0])
        assertEquals("F", right[1]!!.item)
        assertTrue(right[1]!!.iconOnRight)
        val left = pairCells(r[1] as GridRow.Pair<String>, corners, leftHanded = true)
        assertEquals("F", left[0]!!.item)
        assertNull(left[1])
        assertTrue(!left[0]!!.iconOnRight)
    }

    @Test fun loneFolderOnTopOfAPairKeepsGroupedCorners() {
        val r = rows(results(3), columns = 2)
        // The folder is alone in the top row: its top corners are large, its bottom corners touch the card below.
        assertEquals(CardCorners(topLeft = true, topRight = true, bottomLeft = false, bottomRight = false), gridCorners(r, 1).right)
        assertNull(gridCorners(r, 1).left)
        // Below, the card under the folder joins it; the other card has nothing above, so its top corners are large.
        val below = gridCorners(r, 0)
        assertEquals(CardCorners(topLeft = false, topRight = false, bottomLeft = false, bottomRight = true), below.right)
        assertEquals(CardCorners(topLeft = true, topRight = false, bottomLeft = true, bottomRight = false), below.left)
    }

    @Test fun onlyFolderResultHasAllCornersLarge() {
        val r = rows(results(1), columns = 2)
        assertEquals(listOf(GridRow.Pair("F", null)), r)
        assertEquals(CardCorners.All, gridCorners(r, 0).right)
    }
}
