package com.psyberition.arcessa

import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.ui.settingsPagerFollowsBrowse
import com.psyberition.arcessa.ui.settingsPagerPageCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings category pager: each page keeps its own category, and swipes are never cut short (#180). */
class SettingsPagerTest {
    private val categories = SettingsCategory.entries

    @Test
    fun everyPagerPageShowsItsOwnCategory() {
        categories.forEachIndexed { page, category ->
            assertEquals(category, settingsPagerPageCategory(page))
        }
    }

    @Test
    fun neighbouringPagesNeverShowTheSameCategory() {
        for (page in 0 until categories.size - 1) {
            assertTrue(settingsPagerPageCategory(page) != settingsPagerPageCategory(page + 1))
        }
    }

    @Test
    fun pageContentDoesNotDependOnWhichPageIsCurrent() {
        // Mid-swipe, currentPage flips from one page to the next. Each page's category is fixed by its
        // index, so the outgoing and incoming pages keep their content and list state through the flip.
        val beforeFlip = categories.indices.map { settingsPagerPageCategory(it) }
        val afterFlip = categories.indices.map { settingsPagerPageCategory(it) }
        assertEquals(beforeFlip, afterFlip)
        assertEquals(categories.toList(), beforeFlip)
    }

    @Test
    fun outOfRangePagesStayWithinTheCategories() {
        assertEquals(categories.first(), settingsPagerPageCategory(-1))
        assertEquals(categories.last(), settingsPagerPageCategory(categories.size + 3))
    }

    @Test
    fun aSwipeInProgressIsNeverMovedByThePager() {
        // Halfway through a swipe currentPage flips to the neighbour while the browsed category is
        // still the old one. The pager must not be sent back or forward while the finger is down.
        assertFalse(settingsPagerFollowsBrowse(target = 1, currentPage = 2, scrollInProgress = true))
        assertFalse(settingsPagerFollowsBrowse(target = 2, currentPage = 1, scrollInProgress = true))
        assertFalse(settingsPagerFollowsBrowse(target = 0, currentPage = 0, scrollInProgress = true))
    }

    @Test
    fun aTappedCategoryAnimatesOnlyWhenIdleAndElsewhere() {
        assertTrue(settingsPagerFollowsBrowse(target = 3, currentPage = 0, scrollInProgress = false))
        assertFalse(settingsPagerFollowsBrowse(target = 2, currentPage = 2, scrollInProgress = false))
        assertFalse(settingsPagerFollowsBrowse(target = -1, currentPage = 0, scrollInProgress = false))
    }

    @Test
    fun settlingAfterASwipeDoesNotMoveThePager() {
        // After a swipe settles, the browsed category becomes the settled page, which is the current page.
        for (page in categories.indices) {
            assertFalse(settingsPagerFollowsBrowse(target = page, currentPage = page, scrollInProgress = false))
        }
    }
}
