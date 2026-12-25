package com.psyberition.arcessa.data

/**
 * The zoomed-out Page Manager (#168): the rules behind its page previews, drag-to-reorder, removing a page,
 * marking the favorite (primary) homepage and adding a page. Kept free of Compose so they can be tested.
 * The pages themselves stay [HomeLayout]'s, so the manager changes them exactly as the page menu did.
 */
object PageManager {
    /** One page as the manager shows it. [index] is its place in page order (left to right). */
    data class Entry(val index: Int, val primary: Boolean, val canRemove: Boolean)

    /** The manager's pages, in order, with the primary homepage marked. */
    fun entries(pages: HomePages): List<Entry> {
        val count = pages.size.coerceAtLeast(1)
        val primary = HomeLayout.landingPage(pages).coerceIn(0, count - 1)
        return List(count) { Entry(it, primary = it == primary, canRemove = count > 1) }
    }

    /** Whether a page can be removed: never the only page left. */
    fun canRemove(pages: HomePages): Boolean = pages.size > 1

    /** Whether a page can be added: fewer than [HomeLayout.MAX_PAGES]. */
    fun canAdd(pages: HomePages): Boolean = pages.size.coerceAtLeast(1) < HomeLayout.MAX_PAGES

    /**
     * Pages after the preview of page [from] is dragged to where page [to] is. The primary homepage mark
     * travels with its page, and every item and kept mark stays on its own page.
     */
    fun reorder(pages: HomePages, from: Int, to: Int): HomePages = HomeLayout.movePage(pages, from, to)

    /**
     * Where page [from] ends up when the preview under the finger is page [over]: [over] itself, clamped to
     * the pages there are. Null when nothing would move.
     */
    fun dropTarget(count: Int, from: Int, over: Int): Int? {
        if (count <= 1 || from !in 0 until count) return null
        val to = over.coerceIn(0, count - 1)
        return to.takeIf { it != from }
    }

    /**
     * [pages] with page [page] as the favorite (primary) homepage, the one returning to the launcher lands on.
     * Any earlier mark is cleared, so exactly one page is marked. Unchanged for a page that doesn't exist.
     */
    fun setPrimary(pages: HomePages, page: Int): HomePages {
        val current = pages.ifEmpty { listOf(emptyList()) }
        if (page !in current.indices) return current
        if (current.indices.all { HomeLayout.isHome(current[it]) == (it == page) }) return current
        return current.mapIndexed { i, p -> HomeLayout.withHome(p, i == page) }
    }

    /**
     * [pages] with an empty page added at the end, kept like one added from the page menu so it stays when left
     * empty. Unchanged at [HomeLayout.MAX_PAGES]. The primary homepage stays the same page.
     */
    fun addPage(pages: HomePages): HomePages = HomeLayout.addPage(pages, at = null, kept = true)

    /** The index of the page [addPage] adds, or null when there can't be more. */
    fun addedIndex(pages: HomePages): Int? = if (canAdd(pages)) pages.size.coerceAtLeast(1) else null

    /**
     * How many preview columns fit a manager [widthDp] wide: two on a phone, three when wider, and never more
     * columns than there are pages (a lone page is shown larger).
     */
    fun previewColumns(widthDp: Float, count: Int): Int {
        val byWidth = if (widthDp >= 520f) 3 else 2
        return minOf(byWidth, count.coerceAtLeast(1)).coerceAtLeast(1)
    }

    /**
     * The preview under ([x], [y]) in a grid of [columns] previews, each [cellWidth] x [cellHeight] with [gap]
     * between them, in a grid laid out left to right and top to bottom. Clamped to the [count] pages.
     */
    fun previewAt(
        x: Float,
        y: Float,
        cellWidth: Float,
        cellHeight: Float,
        gap: Float,
        columns: Int,
        count: Int,
    ): Int {
        if (count <= 0) return 0
        val cols = columns.coerceAtLeast(1)
        val stepX = (cellWidth + gap).coerceAtLeast(1f)
        val stepY = (cellHeight + gap).coerceAtLeast(1f)
        val col = kotlin.math.floor(x / stepX).toInt().coerceIn(0, cols - 1)
        val row = kotlin.math.floor(y / stepY).toInt().coerceAtLeast(0)
        return (row * cols + col).coerceIn(0, count - 1)
    }

    /**
     * The grid a page preview draws: [columns] wide (the Home grid's columns, or [fallbackColumns] for Auto)
     * and enough rows for the slots on the page, at least [rows] when the Home grid has a set row count.
     */
    fun previewGrid(slotCount: Int, columns: Int?, rows: Int?, fallbackColumns: Int = 4): PreviewGrid {
        val cols = (columns ?: fallbackColumns).coerceAtLeast(1)
        val needed = ((slotCount.coerceAtLeast(0) + cols - 1) / cols).coerceAtLeast(1)
        return PreviewGrid(cols, maxOf(needed, rows?.coerceAtLeast(1) ?: 1))
    }

    data class PreviewGrid(val columns: Int, val rows: Int) {
        val capacity: Int get() = columns * rows
    }
}
