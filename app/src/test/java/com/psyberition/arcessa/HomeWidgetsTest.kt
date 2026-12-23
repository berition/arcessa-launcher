package com.psyberition.arcessa

import com.psyberition.arcessa.data.CellRect
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.HomeWidget
import com.psyberition.arcessa.data.SpanLimits
import com.psyberition.arcessa.data.WidgetLayout
import com.psyberition.arcessa.data.WidgetSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home screen widgets (#139): spans, the reserved-cell mask, the shared auto-fill, placement, resize and storage. */
class HomeWidgetsTest {
    private val cols = 4
    private val rows = 5

    private fun cellOf(slot: Int, left: Boolean = false) = HomeGrid.cellOf(slot, cols, left)
    private fun slotOf(row: Int, column: Int, left: Boolean = false) = HomeGrid.indexOf(HomeGrid.Cell(row, column), cols, left)

    // ---- spans ----

    @Test
    fun defaultSpanFromMinSize() {
        // 80 dp cells: a 110 x 40 dp widget takes 2 x 1, a tiny one 1 x 1, a huge one is capped at the grid.
        assertEquals(2 to 1, WidgetLayout.defaultSpan(110f, 40f, null, null, 80f, 80f, cols, rows))
        assertEquals(1 to 1, WidgetLayout.defaultSpan(1f, 1f, null, null, 80f, 80f, cols, rows))
        assertEquals(4 to 5, WidgetLayout.defaultSpan(2000f, 2000f, null, null, 80f, 80f, cols, rows))
        // A few dp over a cell still fits in it (cell padding).
        assertEquals(1 to 1, WidgetLayout.defaultSpan(84f, 84f, null, null, 80f, 80f, cols, rows))
    }

    @Test
    fun defaultSpanPrefersTargetCells() {
        assertEquals(3 to 2, WidgetLayout.defaultSpan(40f, 40f, 3, 2, 80f, 80f, cols, rows))
        assertEquals(4 to 2, WidgetLayout.defaultSpan(40f, 40f, 9, 2, 80f, 80f, cols, rows))
        assertEquals(1 to 1, WidgetLayout.defaultSpan(40f, 40f, 0, 0, 80f, 80f, cols, rows))
    }

    // ---- mask and the shared auto-fill (History) ----

    @Test
    fun maskCoversTheWidgetsCellsOnly() {
        val top = CellRect(0, 3, 4, 2) // the top two rows
        val mask = WidgetLayout.mask(listOf(top), cols, rows, leftHanded = false)
        assertEquals(8, mask.size)
        for (slot in mask) assertTrue(top.contains(cellOf(slot)))
        // Cells off the grid are ignored.
        assertEquals(4, WidgetLayout.mask(listOf(CellRect(0, 4, 4, 3)), cols, rows, false).size)
    }

    @Test
    fun fillStartsInTheThumbCornerAroundAWidgetAtTheTop() {
        val items = (1..30).map { "i$it" }
        val mask = WidgetLayout.mask(listOf(CellRect(0, 3, 4, 2)), cols, rows, false)
        val slots = WidgetLayout.fill(items, mask, cols * rows)
        // The first item is in the thumb corner (bottom right for the right hand), as without widgets.
        assertEquals("i1", slots[0])
        assertEquals(HomeGrid.Cell(0, cols - 1), cellOf(0))
        // Only the free cells take items, in slot order; the reserved ones stay empty.
        assertEquals(12, slots.count { it != null })
        for (slot in mask) assertNull(slots[slot])
        assertEquals((1..12).map { "i$it" }, slots.filterNotNull())
        assertEquals(12, WidgetLayout.shownCount(items.size, mask, cols * rows))
    }

    @Test
    fun fillSkipsAWidgetAtTheBottom() {
        val items = (1..5).map { "i$it" }
        val widget = CellRect(0, 0, 4, 1) // the whole bottom row
        val mask = WidgetLayout.mask(listOf(widget), cols, rows, false)
        val slots = WidgetLayout.fill(items, mask, cols * rows)
        // The bottom row is the widget's, so the first item starts the row above, still on the thumb's side.
        val first = slots.indexOf("i1")
        assertEquals(HomeGrid.Cell(1, cols - 1), cellOf(first))
        assertEquals(cols, first)
        assertTrue(slots.take(cols).all { it == null })
    }

    @Test
    fun fillFollowsTheLeftHand() {
        val mask = WidgetLayout.mask(listOf(CellRect(2, 0, 2, 2)), cols, rows, leftHanded = true)
        val slots = WidgetLayout.fill(listOf("a", "b", "c"), mask, cols * rows)
        assertEquals(HomeGrid.Cell(0, 0), cellOf(slots.indexOf("a"), left = true))
        assertEquals(HomeGrid.Cell(0, 1), cellOf(slots.indexOf("b"), left = true))
        // The widget covers the right half of the bottom two rows: the third item goes up a row on the left.
        assertEquals(HomeGrid.Cell(1, 0), cellOf(slots.indexOf("c"), left = true))
    }

    @Test
    fun fillReflowsAfterResizeAndRemove() {
        val items = (1..20).map { "i$it" }
        val small = CellRect(0, 0, 2, 1)
        val before = WidgetLayout.fill(items, WidgetLayout.mask(listOf(small), cols, rows, false), cols * rows)
        assertEquals(18, before.count { it != null })
        // Resized to 2 x 2: two more cells reserved, the fill moves on and two fewer items show.
        val big = small.copy(rowSpan = 2)
        val resized = WidgetLayout.fill(items, WidgetLayout.mask(listOf(big), cols, rows, false), cols * rows)
        assertEquals(16, resized.count { it != null })
        for (cell in big.cells()) assertNull(resized[HomeGrid.indexOf(cell, cols, false)])
        // Removed: every cell fills again, in plain thumb-first order.
        val removed = WidgetLayout.fill(items, emptySet(), cols * rows)
        assertEquals(items, removed)
    }

    // ---- Grid placement and collisions ----

    @Test
    fun placeMovesCoveredItemsToTheNearestFreeCell() {
        val slots = MutableList<String?>(cols * rows) { null }
        val under = slotOf(4, 0)
        slots[under] = "app"
        val placed = WidgetLayout.place(slots, emptyList(), CellRect(0, 3, 2, 2), cols, rows, false)
        assertNotNull(placed)
        placed!!
        assertEquals(1, placed.count { it == "app" })
        val now = cellOf(placed.indexOf("app"))
        // Nearest free cells to (4, 0) outside the widget are (4, 2) and (2, 0); the tie goes to the lower slot.
        assertEquals(HomeGrid.Cell(2, 0), now)
    }

    @Test
    fun placeRefusesOverlapOffGridAndFullPage() {
        val empty = List<String?>(cols * rows) { null }
        val other = CellRect(0, 0, 2, 2)
        assertNull(WidgetLayout.place(empty, listOf(other), CellRect(1, 1, 2, 2), cols, rows, false))
        assertNull(WidgetLayout.place(empty, emptyList(), CellRect(3, 0, 2, 1), cols, rows, false))
        val full = List<String?>(cols * rows) { "k$it" }
        assertNull(WidgetLayout.place(full, emptyList(), CellRect(0, 0, 1, 1), cols, rows, false))
        // One free cell is room for exactly one displaced item.
        val almost = full.toMutableList().also { it[slotOf(0, 0)] = null }
        val ok = WidgetLayout.place(almost, emptyList(), CellRect(3, 4, 1, 1), cols, rows, false)
        assertNotNull(ok)
        assertEquals(cols * rows - 1, ok!!.count { it != null })
        assertNull(ok[slotOf(4, 3)])
    }

    @Test
    fun firstFitPrefersAnEmptySpotAtTheTop() {
        val slots = MutableList<String?>(cols * rows) { null }
        slots[0] = "a"
        val rect = WidgetLayout.firstFit(slots, emptyList(), 2, 2, cols, rows, false)
        assertEquals(CellRect(0, 3, 2, 2), rect)
        assertEquals(CellRect(2, 3, 2, 2), WidgetLayout.firstFit(slots, emptyList(), 2, 2, cols, rows, true))
        // Taken top: the next free spot down.
        assertEquals(CellRect(2, 3, 2, 2), WidgetLayout.firstFit(slots, listOf(CellRect(0, 3, 2, 2)), 2, 2, cols, rows, false))
        assertNull(WidgetLayout.firstFit(slots, emptyList(), 5, 1, cols, rows, false))
    }

    @Test
    fun evictReturnsWhatHasNoRoom() {
        val slots = List<String?>(4) { "k$it" }
        val (out, overflow) = WidgetLayout.evict(slots, setOf(0), 2, false)
        assertNull(out[0])
        assertEquals(listOf("k0"), overflow)
    }

    // ---- resize ----

    @Test
    fun limitsFollowResizeModeAndMinMax() {
        val cur = CellRect(0, 0, 2, 2)
        val l = WidgetLayout.limits(cur, horizontal = true, vertical = false, 40f, 40f, 0f, 0f, 80f, 80f, cols, rows)
        assertEquals(SpanLimits(1, 2, 4, 2), l)
        val m = WidgetLayout.limits(cur, true, true, 150f, 40f, 250f, 0f, 80f, 80f, cols, rows)
        assertEquals(2, m.minColumns)
        assertEquals(3, m.maxColumns)
        assertEquals(1, m.minRows)
        assertEquals(rows, m.maxRows)
    }

    @Test
    fun clampResizeKeepsTheFixedEdgeAndTheGrid() {
        val cur = CellRect(1, 1, 2, 2)
        val limits = SpanLimits(1, 1, 3, 3)
        // Right edge pulled far out: stops at the max span.
        assertEquals(CellRect(1, 1, 3, 2), WidgetLayout.clampResize(cur, CellRect(1, 1, 9, 2), limits, cols, rows))
        // Left edge pulled out past the grid: right edge stays, start stops at column 0.
        assertEquals(CellRect(0, 1, 3, 2), WidgetLayout.clampResize(cur, CellRect(-2, 1, 5, 2), limits, cols, rows))
        // Pushed below the minimum: stays at 1.
        assertEquals(CellRect(1, 1, 1, 2), WidgetLayout.clampResize(cur, CellRect(1, 1, 0, 2), limits, cols, rows))
        // Top edge up past the grid (5 rows): stops at the grid.
        val tall = WidgetLayout.clampResize(CellRect(0, 3, 1, 1), CellRect(0, 3, 1, 4), SpanLimits(1, 1, 4, 5), cols, rows)
        assertEquals(CellRect(0, 3, 1, 2), tall)
    }

    @Test
    fun resizeDragSnapsToWholeCellsOnEachEdge() {
        val cur = CellRect(1, 1, 2, 2)
        val limits = SpanLimits(1, 1, 4, 5)
        fun drag(edge: Int, dx: Float, dy: Float) = WidgetLayout.resizeDrag(cur, edge, dx, dy, 80f, 100f, limits, cols, rows)
        // Less than the snap threshold: no change yet.
        assertEquals(cur, drag(1, 30f, 0f))
        // Right edge one cell out, left edge stays.
        assertEquals(CellRect(1, 1, 3, 2), drag(1, 80f, 0f))
        // Left edge one cell out: start moves left, right edge stays.
        assertEquals(CellRect(0, 1, 3, 2), drag(0, -75f, 0f))
        // Left edge pushed in: narrower.
        assertEquals(CellRect(2, 1, 1, 2), drag(0, 80f, 0f))
        // Bottom edge down (positive dy, row 0 at the bottom): taller, top stays.
        assertEquals(CellRect(1, 0, 2, 3), drag(3, 0f, 100f))
        // Top edge up (negative dy): taller, bottom stays.
        assertEquals(CellRect(1, 1, 2, 3), drag(2, 0f, -100f))
        // Top edge down: shorter.
        assertEquals(CellRect(1, 1, 2, 1), drag(2, 0f, 100f))
    }

    @Test
    fun resizeDragIsClampedToTheLimitsAndTheGrid() {
        val cur = CellRect(1, 1, 2, 2)
        val limits = SpanLimits(1, 1, 3, 3)
        // Right edge pulled far out: stops at the max span.
        assertEquals(CellRect(1, 1, 3, 2), WidgetLayout.resizeDrag(cur, 1, 800f, 0f, 80f, 80f, limits, cols, rows))
        // Left edge pulled out past the grid: stops at column 0.
        assertEquals(CellRect(0, 1, 3, 2), WidgetLayout.resizeDrag(cur, 0, -800f, 0f, 80f, 80f, limits, cols, rows))
        // Pushed below the minimum span: stays at 1.
        assertEquals(CellRect(1, 1, 1, 2), WidgetLayout.resizeDrag(cur, 1, -800f, 0f, 80f, 80f, limits, cols, rows))
        assertEquals(CellRect(2, 1, 1, 2), WidgetLayout.resizeDrag(cur, 0, 800f, 0f, 80f, 80f, limits, cols, rows))
        // Bottom edge down past the grid: stops at row 0.
        assertEquals(CellRect(1, 0, 2, 3), WidgetLayout.resizeDrag(cur, 3, 0f, 800f, 80f, 80f, limits, cols, rows))
        // Top edge up past the max rows: stops at 3.
        assertEquals(CellRect(1, 1, 2, 3), WidgetLayout.resizeDrag(cur, 2, 0f, -800f, 80f, 80f, limits, cols, rows))
        // Same result as clamping the same wanted rect directly.
        assertEquals(
            WidgetLayout.clampResize(cur, cur.copy(colSpan = cur.colSpan + 2), limits, cols, rows),
            WidgetLayout.resizeDrag(cur, 1, 160f, 0f, 80f, 80f, limits, cols, rows),
        )
    }

    @Test
    fun resizeSnapUsesTheSameThresholdOnEveryStep() {
        // From rest, a little past halfway plus hysteresis snaps; the next step needs the same extra travel.
        assertEquals(0, WidgetLayout.snapResize(40f, 80f, 0))
        assertEquals(1, WidgetLayout.snapResize(50f, 80f, 0))
        assertEquals(1, WidgetLayout.snapResize(90f, 80f, 1))
        assertEquals(2, WidgetLayout.snapResize(130f, 80f, 1))
        // Holding the current snap: a small retreat does not immediately snap back.
        assertEquals(1, WidgetLayout.snapResize(70f, 80f, 1))
        assertEquals(0, WidgetLayout.snapResize(30f, 80f, 1))
    }

    @Test
    fun resizeDragHysteresisHoldsThePreviewedSize() {
        val cur = CellRect(1, 1, 2, 2)
        val held = CellRect(1, 1, 3, 2)
        val limits = SpanLimits(1, 1, 4, 5)
        // Already previewing one cell wider: 70 px is past the old midpoint but not enough to leave the held snap.
        assertEquals(held, WidgetLayout.resizeDrag(cur, 1, 70f, 0f, 80f, 80f, limits, cols, rows, held))
        // Far enough back: returns to the original width.
        assertEquals(cur, WidgetLayout.resizeDrag(cur, 1, 20f, 0f, 80f, 80f, limits, cols, rows, held))
    }

    // ---- grid size changes ----

    @Test
    fun clampToGridShrinksAndSlidesWithoutDeleting() {
        val w = listOf(
            HomeWidget(1, "p/.A", WidgetSurface.Grid, 0, CellRect(2, 3, 2, 2)),
            HomeWidget(2, "p/.B", WidgetSurface.Grid, 0, CellRect(0, 0, 4, 1)),
        )
        val out = WidgetLayout.clampToGrid(w, 3, 3)
        assertEquals(2, out.size)
        for (x in out) assertTrue(x.rect.fits(3, 3))
        assertEquals(CellRect(1, 1, 2, 2), out[0].rect)
        assertEquals(CellRect(0, 0, 3, 1), out[1].rect)
        assertFalse(out[0].rect.overlaps(out[1].rect))
    }

    @Test
    fun clampToGridMovesAnOverlapToTheNearestFreeSpot() {
        val w = listOf(
            HomeWidget(1, "p/.A", WidgetSurface.Grid, 0, CellRect(0, 0, 2, 2)),
            HomeWidget(2, "p/.B", WidgetSurface.Grid, 0, CellRect(3, 0, 2, 2)),
            HomeWidget(3, "p/.C", WidgetSurface.Grid, 1, CellRect(3, 0, 2, 2)),
        )
        val out = WidgetLayout.clampToGrid(w, 4, 4)
        assertFalse(out[0].rect.overlaps(out[1].rect))
        assertEquals(CellRect(2, 0, 2, 2), out[1].rect)
        // Another page is not compared.
        assertEquals(CellRect(2, 0, 2, 2), out[2].rect)
        assertEquals(listOf(1, 2, 3), out.map { it.id })
    }

    @Test
    fun snapRoundsToTheNearestCell() {
        assertEquals(CellRect(1, 2, 2, 1), WidgetLayout.snap(110f, 190f, 100f, 100f, 2, 1, cols, rows))
        assertEquals(CellRect(2, 0, 2, 1), WidgetLayout.snap(900f, -50f, 100f, 100f, 2, 1, cols, rows))
    }

    // ---- pages and storage ----

    @Test
    fun pageChangesCarryGridWidgets() {
        val w = listOf(
            HomeWidget(1, "p/.A", WidgetSurface.Grid, 0, CellRect(0, 0, 1, 1)),
            HomeWidget(2, "p/.B", WidgetSurface.Grid, 2, CellRect(0, 0, 1, 1)),
            HomeWidget(3, "p/.C", WidgetSurface.History, 0, CellRect(0, 0, 1, 1)),
        )
        assertEquals(listOf(1, 3), WidgetLayout.afterPageRemoved(w, 2).map { it.id })
        assertEquals(listOf(0, 1, 0), WidgetLayout.afterPageRemoved(w, 1).map { it.page })
        assertEquals(listOf(0, 3, 0), WidgetLayout.afterPageAdded(w, 1).map { it.page })
        assertEquals(listOf(2, 1, 0), WidgetLayout.afterPageMoved(w, 0, 2).map { it.page })
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val w = listOf(
            HomeWidget(12, "com.example/.ClockWidget", WidgetSurface.Grid, 3, CellRect(1, 2, 3, 2)),
            HomeWidget(13, "com.example/com.example.Notes", WidgetSurface.History, 0, CellRect(0, 4, 4, 1)),
        )
        assertEquals(w, WidgetLayout.decode(WidgetLayout.encode(w)))
        assertEquals(emptyList<HomeWidget>(), WidgetLayout.decode(null))
        // Bad lines are skipped and a repeated id is kept once.
        val text = WidgetLayout.encode(w) + "\nnot|a|widget\n12|x/.Y|grid|0|0|0|1|1\n14|x/.Y|nowhere|0|0|0|1|1\n15|x/.Y|grid|0|0|0|0|1"
        assertEquals(w, WidgetLayout.decode(text))
    }

    // ---- widgets Grid-only ----

    @Test
    fun legacyHistoryWidgetsSavedByBeta1AreDroppedOnLoad() {
        // As 1.6.0-beta.1 stored them: Grid widgets on pages, History widgets on the History home.
        val stored = listOf(
            "12|com.example/.ClockWidget|grid|3|1|2|3|2",
            "13|com.example/com.example.Notes|history|0|0|4|4|1",
            "14|com.example/.Weather|grid|0|0|0|2|2",
            "15|com.example/.Calendar|history|0|2|0|2|1",
        ).joinToString("\n")
        val decoded = WidgetLayout.decode(stored)
        assertEquals(listOf(12, 13, 14, 15), decoded.map { it.id })
        val kept = WidgetLayout.withoutLegacy(decoded)
        assertEquals(listOf(12, 14), kept.map { it.id })
        assertTrue(kept.all { it.surface == WidgetSurface.Grid })
        // What is written back holds only the Grid widgets, and reads back the same.
        assertEquals(kept, WidgetLayout.decode(WidgetLayout.encode(kept)))
    }

    @Test
    fun legacySavedWidgetsNeverFailToLoad() {
        val odd = listOf(
            "",
            "13|com.example/.Notes|history|0|0|4|4|1",
            "garbage\n16|x/.Y|minimal|0|0|0|1|1\n17|x/.Z|history|-1|0|0|1|1",
            "18|x/.W|HISTORY|0|0|0|1|1\n19|x/.V|history",
        )
        for (text in odd) assertEquals(text, emptyList<HomeWidget>(), WidgetLayout.withoutLegacy(WidgetLayout.decode(text)))
        assertEquals(emptyList<HomeWidget>(), WidgetLayout.withoutLegacy(WidgetLayout.decode(null)))
        val grid = listOf(HomeWidget(1, "p/.A", WidgetSurface.Grid, 0, CellRect(0, 0, 1, 1)))
        assertEquals(grid, WidgetLayout.withoutLegacy(grid))
    }

}
