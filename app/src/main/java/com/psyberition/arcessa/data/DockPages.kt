package com.psyberition.arcessa.data

/**
 * The favorites dock split into swipeable pages (#182, #193), the way the Settings category dock pages (#164).
 * With Dynamic on, the selected dock grid size is the maximum for a page: favorites past columns x rows go
 * onto further pages, and cards still size themselves within that maximum. With Dynamic off, overflow stays
 * the earlier non-paged behavior: the top row scrolls sideways.
 */
object DockPages {
    /**
     * How many dock pages adding a favorite may fill while Dynamic is on. Matches Home's page cap
     * so a paged dock can grow past one page without being unbounded.
     */
    const val MAX_PAGES = 10

    /** How many slots one page holds: the dock's [columns] x [rows]. */
    fun pageSize(columns: Int, rows: Int): Int = columns.coerceAtLeast(1) * rows.coerceAtLeast(1)

    /**
     * How many favorites adding may place. With Dynamic off this is one page ([pageSize]). With
     * Dynamic on, a favorite past one page goes onto another page, up to [MAX_PAGES].
     */
    fun addCapacity(pageSize: Int, dynamic: Boolean): Int {
        val size = pageSize.coerceAtLeast(1)
        return if (dynamic) size * MAX_PAGES else size
    }

    /** Whether a dock of [slotCount] slots is split into pages (more slots than one page holds). */
    fun paged(slotCount: Int, pageSize: Int): Boolean = slotCount > pageSize.coerceAtLeast(1)

    /**
     * Whether the dock is drawn as pages: Dynamic ([dynamic]) is on and the slots overflow one page (#193).
     */
    fun paged(dynamic: Boolean, slotCount: Int, pageSize: Int): Boolean = dynamic && paged(slotCount, pageSize)

    /** How many pages [slotCount] slots make, at least one. */
    fun pageCount(slotCount: Int, pageSize: Int): Int {
        val size = pageSize.coerceAtLeast(1)
        return if (slotCount <= 0) 1 else (slotCount + size - 1) / size
    }

    /** The page slot [index] is on. */
    fun pageOf(index: Int, pageSize: Int): Int = (index / pageSize.coerceAtLeast(1)).coerceAtLeast(0)

    /** The slots of [page], as indices into the dock's slots (the last page may be short). */
    fun slotsOf(page: Int, slotCount: Int, pageSize: Int): IntRange {
        val size = pageSize.coerceAtLeast(1)
        val start = (page * size).coerceIn(0, slotCount.coerceAtLeast(0))
        val end = minOf(start + size, slotCount.coerceAtLeast(0))
        return start until end
    }

    /**
     * Where [index] goes when moved to the page [delta] pages away (the screen reader's "Move to next page"):
     * the same place on that page, or that page's last slot when it is shorter. Null when there is no such page.
     */
    fun samePlaceOnPage(index: Int, delta: Int, slotCount: Int, pageSize: Int): Int? {
        val size = pageSize.coerceAtLeast(1)
        val target = pageOf(index, size) + delta
        if (target < 0 || target >= pageCount(slotCount, size) || slotCount <= 0) return null
        val slots = slotsOf(target, slotCount, size)
        if (slots.isEmpty()) return null
        return (target * size + index % size).coerceAtMost(slots.last)
    }

    /**
     * The page a drag on [page] goes to when the finger rests on the left ([side] -1) or right (+1) edge of the
     * dock: the next page is on the side away from the thumb, as the pages are swiped. Null at the ends.
     * With [allowTempPage], an edge past either end returns the temporary page that hold should open (#192):
     * [pageCount] after the last page, or -1 before the first, unless the dock already has [MAX_PAGES] pages.
     */
    fun edgeTarget(
        page: Int,
        side: Int,
        pageCount: Int,
        leftHanded: Boolean,
        allowTempPage: Boolean = false,
        maxPages: Int = MAX_PAGES,
    ): Int? {
        if (side == 0) return null
        val delta = if (leftHanded) side else -side
        val next = page + delta
        if (next in 0 until pageCount) return next
        if (!allowTempPage || pageCount >= maxPages.coerceAtLeast(1)) return null
        if (next == pageCount) return next
        if (next < 0 && page == 0) return -1
        return null
    }

    /**
     * Slots to save after a Dynamic placement. A single page still packs. When the last favorite sits on a
     * later page, the slots stay as placed so that page is kept even if the packed count would fit earlier (#192).
     */
    fun <T : Any> keepPlacedPages(slots: List<T?>, pageSize: Int): List<T?> {
        val trimmed = slots.take(slots.indexOfLast { it != null } + 1)
        return if (trimmed.size <= pageSize.coerceAtLeast(1)) trimmed.filterNotNull() else trimmed
    }

    /** How many slots to draw when a temporary extra page is open: enough to fill every page, including the new one. */
    fun slotCountWithTempPage(slotCount: Int, pageSize: Int): Int {
        val size = pageSize.coerceAtLeast(1)
        val pages = pageCount(slotCount, size)
        return (pages + 1) * size
    }
}
