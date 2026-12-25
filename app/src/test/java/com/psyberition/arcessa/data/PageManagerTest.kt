package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The zoomed-out Page Manager's reorder, remove, homepage and preview rules (#168). */
class PageManagerTest {
    private val H = HomeLayout.HOME_LINE
    private val K = HomeLayout.KEPT_LINE

    private fun pages(vararg pages: List<String>): HomePages = pages.toList()

    @Test fun entriesMarkTheLandingPageAndAllowRemoveOnlyWhenMoreThanOnePage() {
        val unmarked = pages(listOf("app:a"), listOf("app:b"))
        assertEquals(
            listOf(PageManager.Entry(0, primary = true, canRemove = true), PageManager.Entry(1, primary = false, canRemove = true)),
            PageManager.entries(unmarked),
        )
        val marked = pages(listOf("app:a"), listOf("app:b", H), listOf("app:c"))
        assertEquals(1, PageManager.entries(marked).indexOfFirst { it.primary })
        val lone = PageManager.entries(pages(listOf("app:a")))
        assertEquals(1, lone.size)
        assertTrue(lone[0].primary)
        assertFalse(lone[0].canRemove)
        assertFalse(PageManager.canRemove(pages(listOf("app:a"))))
    }

    @Test fun reorderMovesThePageAndKeepsThePrimaryMarkOnIt() {
        val start = pages(listOf("app:a"), listOf("app:b", H), listOf("app:c", K))
        val moved = PageManager.reorder(start, from = 1, to = 2)
        assertEquals(listOf(listOf("app:a"), listOf("app:c", K), listOf("app:b", H)), moved)
        assertEquals(2, HomeLayout.landingPage(moved))
        assertEquals(listOf("app:b"), HomeLayout.slotsOf(moved[2]))
    }

    @Test fun reorderKeepsItemsOnTheirOwnPages() {
        val start = pages(listOf("app:a", "app:b"), listOf("app:c"), listOf("app:d", "app:e"))
        val moved = PageManager.reorder(start, from = 0, to = 2)
        assertEquals(listOf(listOf("app:c"), listOf("app:d", "app:e"), listOf("app:a", "app:b")), moved)
    }

    @Test fun reorderOfTheUnmarkedFirstPageLeavesLandingOnPageZero() {
        val start = pages(listOf("app:a"), listOf("app:b"), listOf("app:c"))
        val moved = PageManager.reorder(start, from = 2, to = 0)
        assertEquals(listOf("app:c"), moved[0])
        assertEquals(0, HomeLayout.landingPage(moved))
    }

    @Test fun dropTargetIgnoresADropOnTheSamePageAndClamps() {
        assertNull(PageManager.dropTarget(3, from = 1, over = 1))
        assertEquals(2, PageManager.dropTarget(3, from = 0, over = 2))
        assertEquals(2, PageManager.dropTarget(3, from = 0, over = 9))
        assertNull(PageManager.dropTarget(1, from = 0, over = 0))
        assertNull(PageManager.dropTarget(3, from = 5, over = 1))
    }

    @Test fun removingAPageKeepsTheOtherPagesAndTheirItems() {
        val start = pages(listOf("app:a"), listOf("app:b", H), listOf("app:c"))
        val (next, removed) = HomeLayout.removePage(start, 2)
        assertEquals(listOf("app:c"), removed)
        assertEquals(listOf(listOf("app:a"), listOf("app:b", H)), next)
        assertEquals(1, HomeLayout.landingPage(next))
    }

    @Test fun removingThePrimaryPageMakesThePageThatTakesItsPlaceTheHomepage() {
        val start = pages(listOf("app:a"), listOf("app:b", H), listOf("app:c"))
        val (next, _) = HomeLayout.removePage(start, 1)
        assertEquals(2, next.size)
        assertEquals(1, HomeLayout.landingPage(next))
        assertEquals(listOf("app:c"), HomeLayout.slotsOf(next[HomeLayout.landingPage(next)]))
        assertTrue(HomeLayout.landingPage(next) in next.indices)
    }

    @Test fun removingTheOnlyPageEmptiesItInsteadAndKeepsOnePage() {
        val start = pages(listOf("app:a", "app:b", H))
        val (next, removed) = HomeLayout.removePage(start, 0)
        assertEquals(1, next.size)
        assertEquals(listOf("app:a", "app:b", H), removed)
        assertTrue(HomeLayout.slotsOf(next[0]).all { it == HomeLayout.EMPTY })
        assertEquals(0, HomeLayout.landingPage(next))
        assertFalse(PageManager.canRemove(start))
    }

    @Test fun removingAnEarlierPageShiftsThePrimaryIndexWithItsPage() {
        val start = pages(listOf("app:a"), listOf("app:b"), listOf("app:c", H))
        val (next, _) = HomeLayout.removePage(start, 0)
        assertEquals(1, HomeLayout.landingPage(next))
        assertEquals(listOf("app:c"), HomeLayout.slotsOf(next[1]))
    }

    @Test fun setPrimaryMarksExactlyOnePage() {
        val start = pages(listOf("app:a"), listOf("app:b"), listOf("app:c"))
        val marked = PageManager.setPrimary(start, 2)
        assertEquals(2, HomeLayout.landingPage(marked))
        assertEquals(1, marked.count { HomeLayout.isHome(it) })
        assertEquals(listOf("app:c"), HomeLayout.slotsOf(marked[2]))
        val moved = PageManager.setPrimary(marked, 0)
        assertEquals(0, HomeLayout.landingPage(moved))
        assertEquals(1, moved.count { HomeLayout.isHome(it) })
        assertFalse(HomeLayout.isHome(moved[2]))
        assertEquals(marked, PageManager.setPrimary(marked, 2))
        assertEquals(start, PageManager.setPrimary(start, 7))
    }

    @Test fun addPageAppendsAKeptPageAndLeavesTheHomepageWhereItIs() {
        val start = pages(listOf("app:a", H), listOf("app:b"))
        val next = PageManager.addPage(start)
        assertEquals(3, next.size)
        assertEquals(2, PageManager.addedIndex(start))
        assertTrue(HomeLayout.isKept(next[2]))
        assertEquals(0, HomeLayout.landingPage(next))
        assertEquals(listOf("app:a"), HomeLayout.slotsOf(next[0]))
    }

    @Test fun addPageStopsAtTheMaximum() {
        val full = List(HomeLayout.MAX_PAGES) { listOf("app:$it") }
        assertFalse(PageManager.canAdd(full))
        assertNull(PageManager.addedIndex(full))
        assertEquals(full, PageManager.addPage(full))
        assertTrue(PageManager.canAdd(full.dropLast(1)))
    }

    @Test fun previewColumnsAreTwoOnAPhoneAndNeverMoreThanThePages() {
        assertEquals(2, PageManager.previewColumns(360f, 5))
        assertEquals(3, PageManager.previewColumns(600f, 5))
        assertEquals(1, PageManager.previewColumns(360f, 1))
        assertEquals(2, PageManager.previewColumns(800f, 2))
    }

    @Test fun previewAtFindsThePreviewUnderThePoint() {
        // Two columns, cells 100 x 160, gap 10.
        assertEquals(0, PageManager.previewAt(10f, 10f, 100f, 160f, 10f, columns = 2, count = 4))
        assertEquals(1, PageManager.previewAt(120f, 10f, 100f, 160f, 10f, columns = 2, count = 4))
        assertEquals(2, PageManager.previewAt(10f, 180f, 100f, 160f, 10f, columns = 2, count = 4))
        assertEquals(3, PageManager.previewAt(150f, 200f, 100f, 160f, 10f, columns = 2, count = 4))
        assertEquals(3, PageManager.previewAt(400f, 900f, 100f, 160f, 10f, columns = 2, count = 4))
        assertEquals(0, PageManager.previewAt(-20f, -5f, 100f, 160f, 10f, columns = 2, count = 4))
    }

    @Test fun previewGridUsesTheHomeColumnsAndEnoughRowsForTheSlots() {
        assertEquals(PageManager.PreviewGrid(4, 2), PageManager.previewGrid(slotCount = 6, columns = 4, rows = null))
        assertEquals(PageManager.PreviewGrid(4, 5), PageManager.previewGrid(slotCount = 2, columns = 4, rows = 5))
        assertEquals(PageManager.PreviewGrid(3, 1), PageManager.previewGrid(slotCount = 0, columns = 3, rows = null))
        assertEquals(PageManager.PreviewGrid(4, 3), PageManager.previewGrid(slotCount = 9, columns = null, rows = null))
    }
}
