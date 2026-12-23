package com.psyberition.arcessa

import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.ui.CardSpacing
import com.psyberition.arcessa.ui.CategoryDockGap
import com.psyberition.arcessa.ui.DockGap
import com.psyberition.arcessa.ui.HomePageDotsHeight
import com.psyberition.arcessa.ui.dockSpace
import com.psyberition.arcessa.ui.pageIndicatorGap
import com.psyberition.arcessa.ui.homePageDotsOnLeft
import com.psyberition.arcessa.ui.pageIndicatorOnLeft
import com.psyberition.arcessa.ui.searchAreaHeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageIndicatorLayoutTest {
    @Test fun indicatorStripIsTheDockGapOrTheGridsBottomPadding() {
        assertEquals(DockGap, pageIndicatorGap(hasDock = true))
        assertEquals(CardSpacing * 2, pageIndicatorGap(hasDock = false))
        assertEquals(CategoryDockGap, pageIndicatorGap(hasDock = true, dockGap = CategoryDockGap))
    }

    @Test fun homeDotsFitInTheStrip() {
        assertTrue(HomePageDotsHeight <= pageIndicatorGap(hasDock = true))
        assertTrue(HomePageDotsHeight <= pageIndicatorGap(hasDock = false))
    }

    @Test fun categoryDockGapTakesOverTheStripItsDotsLeft() {
        // The dots' old strip was 10 dp plus 4 dp of room, so the buttons stay where they were.
        assertEquals(DockGap + 10.dp, CategoryDockGap)
    }

    @Test fun dockSpaceFollowsTheGap() {
        assertEquals(60.dp + DockGap, dockSpace(hasDock = true, dockHeight = 60.dp))
        assertEquals(60.dp + CategoryDockGap, dockSpace(hasDock = true, dockHeight = 60.dp, dockGap = CategoryDockGap))
        assertEquals(0.dp, dockSpace(hasDock = false, dockHeight = 60.dp))
        assertEquals(0.dp, dockSpace(hasDock = true, dockHeight = 0.dp))
    }

    @Test fun movingTheCategoryDotsKeepsTheGridPadding() {
        // Before: dock buttons + 10 dp dots + 4 dp, plus the 14 dp gap. After: buttons + 4 dp, plus the wider gap (14 dp + 10 dp).
        val before = dockSpace(true, 50.dp + 14.dp)
        val after = dockSpace(true, 50.dp + 4.dp, CategoryDockGap)
        assertEquals(before, after)
        assertEquals(
            searchAreaHeight(0.dp, 48.dp, before),
            searchAreaHeight(0.dp, 48.dp, after),
        )
    }

    @Test fun indicatorsSitOnTheThumbSide() {
        assertTrue(pageIndicatorOnLeft(leftHanded = true))
        assertFalse(pageIndicatorOnLeft(leftHanded = false))
    }

    @Test fun homeDotsMoveAwayFromTheThumbOnlyWhenDockDotsShareTheStrip() {
        // Only the home dots: on the thumb's side, as before.
        assertTrue(homePageDotsOnLeft(leftHanded = true, dockDotsShown = false))
        assertFalse(homePageDotsOnLeft(leftHanded = false, dockDotsShown = false))
        // Both sets: the home dots go to the other side, away from the dock dots on the thumb's side.
        assertFalse(homePageDotsOnLeft(leftHanded = true, dockDotsShown = true))
        assertTrue(homePageDotsOnLeft(leftHanded = false, dockDotsShown = true))
    }
}
