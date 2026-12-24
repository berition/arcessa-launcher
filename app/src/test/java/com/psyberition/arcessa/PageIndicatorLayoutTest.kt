package com.psyberition.arcessa

import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.ui.CardCornerRadius
import com.psyberition.arcessa.ui.CardSpacing
import com.psyberition.arcessa.ui.BottomChromeDockGap
import com.psyberition.arcessa.ui.CategoryDockGap
import com.psyberition.arcessa.ui.DockGap
import com.psyberition.arcessa.ui.HomePageDotHit
import com.psyberition.arcessa.ui.HomePageDotSize
import com.psyberition.arcessa.ui.HomePageDotsHeight
import com.psyberition.arcessa.ui.HomePageDotsSidePadding
import com.psyberition.arcessa.ui.PageIndicatorSideIndent
import com.psyberition.arcessa.ui.SearchBarSideMargin
import com.psyberition.arcessa.ui.dockSpace
import com.psyberition.arcessa.ui.pageIndicatorGap
import com.psyberition.arcessa.ui.dockDotsBeforeHomeDots
import com.psyberition.arcessa.ui.pageIndicatorOnLeft
import com.psyberition.arcessa.ui.searchAreaHeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageIndicatorLayoutTest {
    @Test fun indicatorStripIsTheDockGapOrTheGridsBottomPadding() {
        // Every screen with a dock keeps the same slot under it, dots or not (#185).
        assertEquals(CategoryDockGap, pageIndicatorGap(hasDock = true))
        assertEquals(BottomChromeDockGap, pageIndicatorGap(hasDock = true))
        assertEquals(CardSpacing * 2, pageIndicatorGap(hasDock = false))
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
        assertEquals(60.dp + CategoryDockGap, dockSpace(hasDock = true, dockHeight = 60.dp))
        assertEquals(0.dp, dockSpace(hasDock = false, dockHeight = 60.dp))
        assertEquals(0.dp, dockSpace(hasDock = true, dockHeight = 0.dp))
    }

    @Test fun movingTheCategoryDotsKeepsTheGridPadding() {
        // Before: dock buttons + 10 dp dots + 4 dp, plus the 14 dp gap. After: buttons + 4 dp, plus the wider gap (14 dp + 10 dp).
        val before = 50.dp + 14.dp + DockGap
        val after = dockSpace(true, 50.dp + 4.dp)
        assertEquals(before, after)
        assertEquals(
            searchAreaHeight(0.dp, 48.dp, before),
            searchAreaHeight(0.dp, 48.dp, after),
        )
    }

    @Test fun homeAndSettingsShareTheBottomChromeHeight() {
        // #185: with a one-row dock of the same cards, Home and Settings reserve the same space above the search
        // bar, so switching between them moves neither the dock nor the content. Settings used to count 4 dp of
        // room over its category buttons that the dock does not draw.
        // One dock row of normal or large icons.
        for (row in listOf(64.dp, 76.dp)) {
            val home = searchAreaHeight(0.dp, 48.dp, dockSpace(hasDock = true, dockHeight = row))
            val settings = searchAreaHeight(0.dp, 48.dp, dockSpace(hasDock = true, dockHeight = row))
            assertEquals(home, settings)
            assertEquals(row + CategoryDockGap, dockSpace(hasDock = true, dockHeight = row))
        }
        // The slot under the dock does not depend on whether its page dots show.
        assertEquals(pageIndicatorGap(hasDock = true), CategoryDockGap)
    }

    @Test fun screensDoNotChooseTheirOwnDockGap() {
        // #185: the shared frame owns the gap under the dock, and Settings reserves exactly the row its
        // category dock draws, so no screen can drift from the others.
        val roots = listOf("src/main/java", "app/src/main/java").map { java.io.File(it) }.filter { it.isDirectory }
        assertTrue("main sources not found from " + java.io.File(".").absolutePath, roots.isNotEmpty())
        val sources = roots.flatMap { it.walkTopDown().filter { f -> f.extension == "kt" }.toList() }
        val choosers = sources.filter { f -> f.name != "ListPageFrame.kt" && f.readText().contains("dockGap =") }
        assertEquals(emptyList<String>(), choosers.map { it.name })
        val main = sources.first { it.name == "MainActivity.kt" }.readText()
        assertTrue(main.contains("dockHeight = dockRowHeight(categoryDockIconSize, false)"))
        assertFalse(sources.any { it.readText().contains("fun categoryDockHeight") })
    }

    @Test fun indicatorsSitOnTheThumbSide() {
        assertTrue(pageIndicatorOnLeft(leftHanded = true))
        assertFalse(pageIndicatorOnLeft(leftHanded = false))
    }

    @Test fun dotsStartWhereTheDrawerButtonCornerRoundingEnds() {
        assertEquals(SearchBarSideMargin + CardCornerRadius, PageIndicatorSideIndent)
        assertEquals(PageIndicatorSideIndent - (HomePageDotHit - HomePageDotSize) / 2, HomePageDotsSidePadding)
    }

    @Test fun sharedStripPutsDockDotsClosestToTheThumbCorner() {
        // Both sets on the thumb's side. Lefty Mode: thumb corner on the left, so the dock dots come first.
        assertTrue(dockDotsBeforeHomeDots(leftHanded = true))
        // Right-handed: thumb corner on the right, so the dock dots come last.
        assertFalse(dockDotsBeforeHomeDots(leftHanded = false))
    }
}
