package com.psyberition.arcessa.data

/**
 * The favorites dock split into swipeable pages (#182), the way the Settings category dock pages (#164).
 * A dock with more slots than its columns x rows used to scroll its top row sideways; instead its slots are
 * cut into pages of columns x rows each, in slot order, so a page is the whole dock when it has several rows.
 * A dock that fits stays one page and looks as it did.
 */
object DockPages {
    /**
     * How many dock pages adding a favorite may fill while Dock pages is on. Matches Home's page cap
     * so a paged dock can grow past one page without being unbounded.
     */
    const val MAX_PAGES = 10

    /** How many slots one page holds: the dock's [columns] x [rows]. */
    fun pageSize(columns: Int, rows: Int): Int = columns.coerceAtLeast(1) * rows.coerceAtLeast(1)

    /**
     * How many favorites adding may place. With Dock pages off this is one page ([pageSize]). With
     * Dock pages on, a favorite past one page goes onto another page, up to [MAX_PAGES].
     */
    fun addCapacity(pageSize: Int, pagesEnabled: Boolean): Int {
        val size = pageSize.coerceAtLeast(1)
        return if (pagesEnabled) size * MAX_PAGES else size
    }

    /** Whether a dock of [slotCount] slots is split into pages (more slots than one page holds). */
    fun paged(slotCount: Int, pageSize: Int): Boolean = slotCount > pageSize.coerceAtLeast(1)

    /**
     * Whether the dock is drawn as pages: Dock pages ([pagesEnabled]) is on and the slots overflow one page.
     * Dynamic doesn't decide this, so with both on a Dynamic dock is paged too (#182).
     */
    fun paged(pagesEnabled: Boolean, slotCount: Int, pageSize: Int): Boolean = pagesEnabled && paged(slotCount, pageSize)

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
     */
    fun edgeTarget(page: Int, side: Int, pageCount: Int, leftHanded: Boolean): Int? {
        if (side == 0) return null
        val delta = if (leftHanded) side else -side
        return (page + delta).takeIf { it in 0 until pageCount }
    }
}
