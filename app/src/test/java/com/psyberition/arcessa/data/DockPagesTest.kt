package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DockPagesTest {
    @Test fun aPageHoldsColumnsTimesRows() {
        assertEquals(5, DockPages.pageSize(5, 1))
        assertEquals(8, DockPages.pageSize(4, 2))
        assertEquals(1, DockPages.pageSize(0, 0))
    }

    @Test fun aDockThatFitsStaysOnePage() {
        assertFalse(DockPages.paged(5, 5))
        assertFalse(DockPages.paged(3, 8))
        assertTrue(DockPages.paged(6, 5))
        assertEquals(1, DockPages.pageCount(5, 5))
        assertEquals(1, DockPages.pageCount(0, 5))
    }

    @Test fun slotsAreCutIntoPagesInSlotOrder() {
        assertEquals(3, DockPages.pageCount(11, 5))
        assertEquals(0 until 5, DockPages.slotsOf(0, 11, 5))
        assertEquals(5 until 10, DockPages.slotsOf(1, 11, 5))
        assertEquals(10 until 11, DockPages.slotsOf(2, 11, 5))
        assertEquals(0, DockPages.pageOf(4, 5))
        assertEquals(1, DockPages.pageOf(5, 5))
        assertEquals(2, DockPages.pageOf(10, 5))
    }

    @Test fun aPageMoveKeepsThePlaceOrTakesTheLastSlot() {
        // 11 slots, 5 a page: slot 7 (third on page 1) goes to slot 2 on page 0 and slot 10 on page 2.
        assertEquals(2, DockPages.samePlaceOnPage(7, -1, 11, 5))
        assertEquals(10, DockPages.samePlaceOnPage(7, 1, 11, 5))
        // Slot 9 (last on page 1) lands on the short last page's only slot.
        assertEquals(10, DockPages.samePlaceOnPage(9, 1, 11, 5))
        assertNull(DockPages.samePlaceOnPage(1, -1, 11, 5))
        assertNull(DockPages.samePlaceOnPage(10, 1, 11, 5))
    }

    @Test fun restingOnTheEdgeAwayFromTheThumbGoesToTheNextPage() {
        // Right-handed: the next page is on the left (side -1).
        assertEquals(1, DockPages.edgeTarget(0, -1, 3, leftHanded = false))
        assertEquals(0, DockPages.edgeTarget(1, 1, 3, leftHanded = false))
        assertNull(DockPages.edgeTarget(0, 1, 3, leftHanded = false))
        assertNull(DockPages.edgeTarget(2, -1, 3, leftHanded = false))
        // Left-handed: mirrored.
        assertEquals(1, DockPages.edgeTarget(0, 1, 3, leftHanded = true))
        assertEquals(0, DockPages.edgeTarget(1, -1, 3, leftHanded = true))
        assertNull(DockPages.edgeTarget(0, -1, 3, leftHanded = true))
        assertNull(DockPages.edgeTarget(1, 0, 3, leftHanded = true))
    }

    @Test fun holdingTheFarEdgeCanOpenATemporaryPage() {
        // A one-page dock: the edge away from the thumb opens page 1 when a temporary page is allowed (#192).
        assertNull(DockPages.edgeTarget(0, -1, 1, leftHanded = false))
        assertEquals(1, DockPages.edgeTarget(0, -1, 1, leftHanded = false, allowTempPage = true))
        assertEquals(-1, DockPages.edgeTarget(0, 1, 1, leftHanded = false, allowTempPage = true))
        assertEquals(1, DockPages.edgeTarget(0, 1, 1, leftHanded = true, allowTempPage = true))
        assertEquals(-1, DockPages.edgeTarget(0, -1, 1, leftHanded = true, allowTempPage = true))
        // Past the last existing page of a paged dock too.
        assertEquals(3, DockPages.edgeTarget(2, -1, 3, leftHanded = false, allowTempPage = true))
        // Not past the page cap.
        assertNull(DockPages.edgeTarget(9, -1, 10, leftHanded = false, allowTempPage = true))
        assertEquals(10, DockPages.slotCountWithTempPage(5, 5))
        assertEquals(15, DockPages.slotCountWithTempPage(7, 5))
    }

    @Test fun dynamicDecidesPagesFromTheSelectedGridMaximum() {
        // Dynamic on: an overflowing dock is paged at the selected grid size.
        assertTrue(DockPages.paged(dynamic = true, slotCount = 12, pageSize = 5))
        // Dynamic off: overflow stays the scrolling top row, not pages.
        assertFalse(DockPages.paged(dynamic = false, slotCount = 12, pageSize = 5))
        // A dock that fits stays one page either way.
        assertFalse(DockPages.paged(dynamic = true, slotCount = 5, pageSize = 5))
    }

    @Test fun dynamicRaisesTheAddLimitPastOnePage() {
        // One page of 5: Dynamic off, adding stops at 5. Dynamic on, another page can take more.
        assertEquals(5, DockPages.addCapacity(pageSize = 5, dynamic = false))
        assertEquals(5 * DockPages.MAX_PAGES, DockPages.addCapacity(pageSize = 5, dynamic = true))
        val onePageFull = (1..5).map { "app:a$it" }
        assertFalse(DockSlots.hasRoom(onePageFull, LinkState(), DockPages.addCapacity(5, dynamic = false)))
        assertTrue(DockSlots.hasRoom(onePageFull, LinkState(), DockPages.addCapacity(5, dynamic = true)))
        assertEquals(onePageFull + "app:new", Favorites.add(onePageFull, "app:new", LinkState()))
    }

    @Test fun placingOnATemporaryPageKeepsItWhenThePackedCountWouldFit() {
        // 3 favorites, page size 5: packing would fit one page. Placing on the temporary page must keep page 2.
        val placed = listOf("a", "b", "c", null, null, "new")
        assertEquals(4, placed.filterNotNull().size)
        assertTrue(DockPages.pageCount(placed.filterNotNull().size, 5) == 1)
        val kept = DockPages.keepPlacedPages(placed, 5)
        assertEquals(placed, kept)
        assertEquals(2, DockPages.pageCount(kept.size, 5))
        // A single page still packs.
        assertEquals(listOf("a", "b", "c"), DockPages.keepPlacedPages(listOf("a", null, "b", "c"), 5))
        // A page inserted before the first keeps the shifted favorites on the following page.
        val before = listOf("new", null, null, null, null, "a", "b", "c")
        assertEquals(before, DockPages.keepPlacedPages(before, 5))
        assertEquals(2, DockPages.pageCount(DockPages.keepPlacedPages(before, 5).size, 5))
    }
}
