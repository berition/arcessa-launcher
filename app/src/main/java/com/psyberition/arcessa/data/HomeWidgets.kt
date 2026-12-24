package com.psyberition.arcessa.data

import kotlin.math.ceil
import kotlin.math.floor

/**
 * Which home a widget sits on. Only the Grid home has widgets: [Grid] widgets live on a Grid home page, next to
 * items the user placed. [History] is kept so widgets saved on the History home by 1.6.0-beta.1 still read back
 * (see [WidgetLayout.withoutLegacy]); they are dropped when the widgets are loaded, and nothing puts a widget
 * on History any more.
 */
enum class WidgetSurface(val id: String) {
    Grid("grid"),
    History("history"),
    ;

    companion object {
        fun fromId(id: String?): WidgetSurface? = entries.firstOrNull { it.id == id }
    }
}

/**
 * A rectangle of home grid cells: [column] 0 is the leftmost column and [row] 0 the bottom row (the same
 * cells as [HomeGrid.Cell]), so the rectangle is anchored at its bottom-left cell and spans [colSpan] columns
 * to the right and [rowSpan] rows up. Physical sides: switching hands does not move a widget.
 */
data class CellRect(val column: Int, val row: Int, val colSpan: Int, val rowSpan: Int) {
    val right: Int get() = column + colSpan
    val top: Int get() = row + rowSpan

    fun contains(cell: HomeGrid.Cell): Boolean = cell.column in column until right && cell.row in row until top

    fun overlaps(other: CellRect): Boolean =
        column < other.right && other.column < right && row < other.top && other.row < top

    fun fits(columns: Int, rows: Int): Boolean =
        column >= 0 && row >= 0 && colSpan >= 1 && rowSpan >= 1 && right <= columns && top <= rows

    fun cells(): List<HomeGrid.Cell> = buildList {
        for (r in row until top) for (c in column until right) add(HomeGrid.Cell(r, c))
    }
}

/**
 * A placed Android app widget: its [id] (the AppWidgetHost id), its [provider] (a flattened component
 * name), where it is ([surface], [page]) and the cells it covers ([rect]).
 */
data class HomeWidget(
    val id: Int,
    val provider: String,
    val surface: WidgetSurface,
    val page: Int,
    val rect: CellRect,
)

/** How far a widget may be resized, in cells. A direction it can't be resized in has min = max = its span. */
data class SpanLimits(val minColumns: Int, val minRows: Int, val maxColumns: Int, val maxRows: Int)

/**
 * The widget rules of the home grids (#139), as plain functions. Widgets reserve the cells they cover
 * (the mask); what fills a grid by itself (History) skips those cells in the one thumb-first order of
 * [HandOrder] ([fill]), and what the user placed (Grid) is moved out of a widget's way to the nearest free
 * cell ([place]). Nothing here touches the platform.
 */
object WidgetLayout {
    /** Widget sizes a few dp over a cell boundary still take only the cells below it (launcher cell padding). */
    private const val SLACK_DP = 8f

    /** How many cells of [cellDp] a size of [sizeDp] takes, at least 1 and at most [max]. */
    fun spanFor(sizeDp: Float, cellDp: Float, max: Int): Int {
        val top = max.coerceAtLeast(1)
        if (cellDp <= 0f || sizeDp <= 0f) return 1
        return ceil(((sizeDp - SLACK_DP) / cellDp).toDouble()).toInt().coerceIn(1, top)
    }

    /**
     * A new widget's span on a grid [columns] x [rows] with cells [cellWidthDp] x [cellHeightDp]: the
     * provider's target cells (API 31+) when it gives them, otherwise its minimum size in cells.
     */
    fun defaultSpan(
        minWidthDp: Float,
        minHeightDp: Float,
        targetColumns: Int?,
        targetRows: Int?,
        cellWidthDp: Float,
        cellHeightDp: Float,
        columns: Int,
        rows: Int,
    ): Pair<Int, Int> {
        val c = targetColumns?.takeIf { it > 0 }?.coerceIn(1, columns.coerceAtLeast(1)) ?: spanFor(minWidthDp, cellWidthDp, columns)
        val r = targetRows?.takeIf { it > 0 }?.coerceIn(1, rows.coerceAtLeast(1)) ?: spanFor(minHeightDp, cellHeightDp, rows)
        return c to r
    }

    /**
     * How far a widget spanning [current] cells may be resized: down to its minimum resize size (its minimum
     * size when it gives none), up to its maximum resize size (API 31+, 0 = none) or the whole grid. A
     * direction not in its resize mode stays as it is.
     */
    fun limits(
        current: CellRect,
        horizontal: Boolean,
        vertical: Boolean,
        minResizeWidthDp: Float,
        minResizeHeightDp: Float,
        maxResizeWidthDp: Float,
        maxResizeHeightDp: Float,
        cellWidthDp: Float,
        cellHeightDp: Float,
        columns: Int,
        rows: Int,
    ): SpanLimits {
        fun maxSpan(maxDp: Float, cellDp: Float, grid: Int, min: Int): Int =
            if (maxDp <= 0f || cellDp <= 0f) grid.coerceAtLeast(1)
            else floor(((maxDp + SLACK_DP) / cellDp).toDouble()).toInt().coerceIn(min, grid.coerceAtLeast(min))
        val minC = if (horizontal) minOf(spanFor(minResizeWidthDp, cellWidthDp, columns), current.colSpan) else current.colSpan
        val minR = if (vertical) minOf(spanFor(minResizeHeightDp, cellHeightDp, rows), current.rowSpan) else current.rowSpan
        val maxC = if (horizontal) maxOf(maxSpan(maxResizeWidthDp, cellWidthDp, columns, minC), current.colSpan) else current.colSpan
        val maxR = if (vertical) maxOf(maxSpan(maxResizeHeightDp, cellHeightDp, rows, minR), current.rowSpan) else current.rowSpan
        return SpanLimits(minC, minR, maxC, maxR)
    }

    /**
     * Extra fraction of a cell past the midpoint before a resize leaves its current snap (#165).
     * Without it the size flickers when the finger sits on a boundary; with a large value the first
     * snap asks for too much travel and later snaps feel slack.
     */
    const val RESIZE_HYSTERESIS = 0.12f

    /**
     * Whole-cell snap of [deltaPx] on cells [cellPx] wide, holding [heldSnap] until the finger is
     * clearly past the next midpoint. The first snap and every later one use the same threshold, so
     * one step does not ask for half a cell and the next for a whole cell (#165).
     */
    fun snapResize(deltaPx: Float, cellPx: Float, heldSnap: Int): Int {
        if (cellPx <= 0f) return heldSnap
        val raw = deltaPx / cellPx
        var snap = heldSnap
        val leave = 0.5f + RESIZE_HYSTERESIS
        while (raw >= snap + leave) snap++
        while (raw <= snap - leave) snap--
        return snap
    }

    /** How many cells [held] has already moved from [rect] on [edge]. */
    fun heldResizeSnap(rect: CellRect, held: CellRect, edge: Int): Int = when (edge) {
        0 -> held.column - rect.column
        1 -> held.colSpan - rect.colSpan
        2 -> rect.rowSpan - held.rowSpan
        else -> held.rowSpan - rect.rowSpan
    }

    /**
     * The rect a widget covering [rect] takes while the handle of [edge] (0 left, 1 right, 2 top, 3 bottom) has been
     * dragged by ([dx], [dy]) px, on cells [cellW] x [cellH] px: whole cells, within [limits] and the grid (#146).
     * Row 0 is the bottom row, so dragging the bottom edge down (positive [dy]) makes it taller.
     * [held] is the size currently previewed, so snapping uses hysteresis from that size (#165).
     */
    fun resizeDrag(
        rect: CellRect,
        edge: Int,
        dx: Float,
        dy: Float,
        cellW: Float,
        cellH: Float,
        limits: SpanLimits,
        columns: Int,
        rows: Int,
        held: CellRect = rect,
    ): CellRect {
        val dc = snapResize(dx, cellW, heldResizeSnap(rect, held, edge))
        val dr = snapResize(dy, cellH, heldResizeSnap(rect, held, edge))
        val wanted = when (edge) {
            0 -> rect.copy(column = rect.column + dc, colSpan = rect.colSpan - dc)
            1 -> rect.copy(colSpan = rect.colSpan + dc)
            2 -> rect.copy(rowSpan = rect.rowSpan - dr)
            else -> rect.copy(row = rect.row - dr, rowSpan = rect.rowSpan + dr)
        }
        return clampResize(rect, wanted, limits, columns, rows)
    }

    /**
     * [wanted] (a resize in progress) kept inside [limits] and the grid. The edge that is not being dragged
     * stays put: a span pulled past its limit stops there, and the rectangle never leaves the grid.
     */
    fun clampResize(current: CellRect, wanted: CellRect, limits: SpanLimits, columns: Int, rows: Int): CellRect {
        fun axis(start: Int, span: Int, curStart: Int, curSpan: Int, min: Int, max: Int, grid: Int): Pair<Int, Int> {
            val curEnd = curStart + curSpan
            val end = start + span
            val hi = minOf(max, grid).coerceAtLeast(1)
            val lo = min.coerceIn(1, hi)
            return if (start != curStart && end == curEnd) {
                // The start edge moved: the end edge stays.
                val s = span.coerceIn(lo, minOf(hi, curEnd))
                (curEnd - s) to s
            } else {
                val first = start.coerceIn(0, (grid - lo).coerceAtLeast(0))
                val s = span.coerceIn(lo, minOf(hi, grid - first))
                first to s
            }
        }
        val (c, cs) = axis(wanted.column, wanted.colSpan, current.column, current.colSpan, limits.minColumns, limits.maxColumns, columns)
        val (r, rs) = axis(wanted.row, wanted.rowSpan, current.row, current.rowSpan, limits.minRows, limits.maxRows, rows)
        return CellRect(c, r, cs, rs)
    }

    /** The slots (see [HomeGrid.cellOf]) of a grid [columns] x [rows] covered by [rects]: the cells nothing else may take. */
    fun mask(rects: List<CellRect>, columns: Int, rows: Int, leftHanded: Boolean): Set<Int> {
        val cols = columns.coerceAtLeast(1)
        val out = HashSet<Int>()
        for (rect in rects) for (cell in rect.cells()) {
            if (cell.column in 0 until cols && cell.row in 0 until rows) out += HomeGrid.indexOf(cell, cols, leftHanded)
        }
        return out
    }

    /**
     * The one auto-fill of a home grid around widgets: [items] in order, into the [capacity] slots that are
     * not in [blocked], slot 0 (the thumb corner) first, so the thumb-first order of [HandOrder] holds around
     * widgets wherever they are. Null where a slot is empty or reserved; items past the free slots are left out.
     */
    fun <T> fill(items: List<T>, blocked: Set<Int>, capacity: Int): List<T?> {
        val out = ArrayList<T?>(capacity.coerceAtLeast(0))
        var next = 0
        for (slot in 0 until capacity.coerceAtLeast(0)) {
            if (slot in blocked || next >= items.size) out += null else out += items[next++]
        }
        return out
    }

    /** How many of [items] [fill] shows: one per free slot. */
    fun shownCount(itemCount: Int, blocked: Set<Int>, capacity: Int): Int =
        minOf(itemCount, (capacity - blocked.count { it in 0 until capacity }).coerceAtLeast(0))

    private fun distance(a: HomeGrid.Cell, b: HomeGrid.Cell): Int {
        val dr = a.row - b.row
        val dc = a.column - b.column
        return dr * dr + dc * dc
    }

    /**
     * [slots] (a Grid page, slot 0 first, null = empty) with every item in [blocked] moved to the nearest
     * free slot that isn't (the #90 rule: one copy, the displaced item goes to the nearest empty cell; ties
     * go to the lower slot, nearer the thumb). Items with nowhere to go are returned apart, in slot order.
     */
    fun evict(slots: List<String?>, blocked: Set<Int>, columns: Int, leftHanded: Boolean): Pair<List<String?>, List<String>> {
        val out = slots.toMutableList()
        val overflow = ArrayList<String>()
        for (i in out.indices) {
            val key = out[i] ?: continue
            if (i !in blocked) continue
            out[i] = null
            val from = HomeGrid.cellOf(i, columns, leftHanded)
            val to = out.indices
                .filter { out[it] == null && it !in blocked }
                .minWithOrNull(compareBy<Int> { distance(HomeGrid.cellOf(it, columns, leftHanded), from) }.thenBy { it })
            if (to == null) overflow += key else out[to] = key
        }
        return out to overflow
    }

    /**
     * Puts a widget on [rect] of a Grid page ([slots] padded to the whole grid, [others] the other widgets
     * there): the items under it move to the nearest free cells. Null when it can't go there: off the grid,
     * over another widget, or not enough free cells for what it covers (a full page refuses the drop).
     */
    fun place(slots: List<String?>, others: List<CellRect>, rect: CellRect, columns: Int, rows: Int, leftHanded: Boolean): List<String?>? {
        if (!rect.fits(columns, rows) || others.any { it.overlaps(rect) }) return null
        val capacity = columns * rows
        val padded = List(capacity) { slots.getOrNull(it) }
        val (placed, overflow) = evict(padded, mask(others + rect, columns, rows, leftHanded), columns, leftHanded)
        return if (overflow.isEmpty()) placed else null
    }

    /**
     * Where a new widget of [colSpan] x [rowSpan] goes on a page: the first spot, top row first and from the
     * side away from the thumb, that covers no item and no widget; otherwise the first spot whose items can
     * move out of its way. Null when there is none.
     */
    fun firstFit(slots: List<String?>, others: List<CellRect>, colSpan: Int, rowSpan: Int, columns: Int, rows: Int, leftHanded: Boolean): CellRect? {
        if (colSpan > columns || rowSpan > rows || colSpan < 1 || rowSpan < 1) return null
        val candidates = buildList {
            for (row in rows - rowSpan downTo 0) {
                val cols = 0..(columns - colSpan)
                for (column in if (leftHanded) cols.reversed() else cols) add(CellRect(column, row, colSpan, rowSpan))
            }
        }
        val free = candidates.firstOrNull { rect ->
            others.none { it.overlaps(rect) } &&
                rect.cells().none { cell -> slots.getOrNull(HomeGrid.indexOf(cell, columns, leftHanded)) != null }
        }
        return free ?: candidates.firstOrNull { place(slots, others, it, columns, rows, leftHanded) != null }
    }

    /**
     * [widgets] on a grid that is now [columns] x [rows]: each keeps its place where it still fits, otherwise it
     * is shrunk to the grid and slid back inside; one that would then cover another moves to the nearest free
     * spot of its page (shrinking to fit if it has to), and only as a last resort is left overlapping. Nothing
     * is ever deleted. Widgets of other surfaces or pages are compared only with their own page.
     */
    fun clampToGrid(widgets: List<HomeWidget>, columns: Int, rows: Int): List<HomeWidget> {
        if (columns < 1 || rows < 1) return widgets
        val placed = ArrayList<HomeWidget>()
        for (w in widgets) {
            val cs = w.rect.colSpan.coerceIn(1, columns)
            val rs = w.rect.rowSpan.coerceIn(1, rows)
            val clamped = CellRect(w.rect.column.coerceIn(0, columns - cs), w.rect.row.coerceIn(0, rows - rs), cs, rs)
            val taken = placed.filter { it.surface == w.surface && it.page == w.page }.map { it.rect }
            val rect = if (taken.none { it.overlaps(clamped) }) clamped else nearestFree(clamped, taken, columns, rows) ?: clamped
            placed += w.copy(rect = rect)
        }
        return placed
    }

    /** The free spot nearest [wanted] (same span first, then smaller ones) that covers none of [taken]. */
    fun nearestFree(wanted: CellRect, taken: List<CellRect>, columns: Int, rows: Int): CellRect? {
        for (cs in wanted.colSpan downTo 1) for (rs in wanted.rowSpan downTo 1) {
            if (cs > columns || rs > rows) continue
            var best: CellRect? = null
            var bestD = Int.MAX_VALUE
            for (row in 0..(rows - rs)) for (column in 0..(columns - cs)) {
                val rect = CellRect(column, row, cs, rs)
                if (taken.any { it.overlaps(rect) }) continue
                val d = (row - wanted.row) * (row - wanted.row) + (column - wanted.column) * (column - wanted.column)
                if (d < bestD) { bestD = d; best = rect }
            }
            if (best != null) return best
        }
        return null
    }

    /** The snapped cell rectangle under a dragged widget: its bottom-left cell nearest where it is drawn, kept on the grid. */
    fun snap(leftPx: Float, bottomFromGridBottomPx: Float, cellWidthPx: Float, cellHeightPx: Float, colSpan: Int, rowSpan: Int, columns: Int, rows: Int): CellRect {
        val column = if (cellWidthPx <= 0f) 0 else Math.round(leftPx / cellWidthPx)
        val row = if (cellHeightPx <= 0f) 0 else Math.round(bottomFromGridBottomPx / cellHeightPx)
        val cs = colSpan.coerceIn(1, columns.coerceAtLeast(1))
        val rs = rowSpan.coerceIn(1, rows.coerceAtLeast(1))
        return CellRect(column.coerceIn(0, columns - cs), row.coerceIn(0, rows - rs), cs, rs)
    }

    /** Pages after page [removed] was taken away: widgets past it move down one. Widgets on it are not in the result. */
    fun afterPageRemoved(widgets: List<HomeWidget>, removed: Int): List<HomeWidget> = widgets.mapNotNull { w ->
        when {
            w.surface != WidgetSurface.Grid -> w
            w.page == removed -> null
            w.page > removed -> w.copy(page = w.page - 1)
            else -> w
        }
    }

    /** Pages after an empty page was put in at [at]: widgets from it on move up one. */
    fun afterPageAdded(widgets: List<HomeWidget>, at: Int): List<HomeWidget> = widgets.map { w ->
        if (w.surface == WidgetSurface.Grid && w.page >= at) w.copy(page = w.page + 1) else w
    }

    /** Pages after page [from] moved to [to] (the same as [HomeLayout.movePage]). */
    fun afterPageMoved(widgets: List<HomeWidget>, from: Int, to: Int): List<HomeWidget> = widgets.map { w ->
        if (w.surface != WidgetSurface.Grid) return@map w
        val p = w.page
        val next = when {
            p == from -> to
            from < to && p in (from + 1)..to -> p - 1
            to < from && p in to until from -> p + 1
            else -> p
        }
        if (next == p) w else w.copy(page = next)
    }

    /** One widget per line: id|provider|surface|page|column|row|colSpan|rowSpan. */
    fun encode(widgets: List<HomeWidget>): String = widgets.joinToString("\n") { w ->
        listOf(w.id, w.provider, w.surface.id, w.page, w.rect.column, w.rect.row, w.rect.colSpan, w.rect.rowSpan).joinToString("|")
    }

    /**
     * [widgets] without the ones saved on a home other than Grid (History widgets of 1.6.0-beta.1), which
     * widgets being Grid-only leaves nowhere to show.
     */
    fun withoutLegacy(widgets: List<HomeWidget>): List<HomeWidget> = widgets.filter { it.surface == WidgetSurface.Grid }

    /** The widgets stored by [encode]; a line that can't be read is skipped, and an id is kept once. */
    fun decode(text: String?): List<HomeWidget> {
        if (text.isNullOrBlank()) return emptyList()
        val seen = HashSet<Int>()
        return text.lineSequence().mapNotNull { line ->
            val p = line.split('|')
            if (p.size != 8) return@mapNotNull null
            val id = p[0].toIntOrNull() ?: return@mapNotNull null
            val surface = WidgetSurface.fromId(p[2]) ?: return@mapNotNull null
            val n = p.drop(3).map { it.toIntOrNull() ?: return@mapNotNull null }
            if (p[1].isBlank() || n[0] < 0 || n[1] < 0 || n[2] < 0 || n[3] < 1 || n[4] < 1 || !seen.add(id)) return@mapNotNull null
            HomeWidget(id, p[1], surface, n[0], CellRect(n[1], n[2], n[3], n[4]))
        }.toList()
    }
}
