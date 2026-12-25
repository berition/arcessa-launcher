package com.psyberition.arcessa

import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.MinimalHome
import com.psyberition.arcessa.ui.CardCornerRadius
import com.psyberition.arcessa.ui.GrabberTap
import com.psyberition.arcessa.ui.HomePageDotHit
import com.psyberition.arcessa.ui.HomePageDotSize
import com.psyberition.arcessa.ui.IndicatorItem
import com.psyberition.arcessa.ui.IndicatorMark
import com.psyberition.arcessa.ui.PageIndicatorSideIndent
import com.psyberition.arcessa.ui.SearchBarSideMargin
import com.psyberition.arcessa.ui.grabberDragReveals
import com.psyberition.arcessa.ui.grabberTap
import com.psyberition.arcessa.ui.indicatorSidePadding
import com.psyberition.arcessa.ui.pageIndicatorOnLeft
import com.psyberition.arcessa.ui.thumbSideItem
import com.psyberition.arcessa.ui.unifiedIndicatorItems
import com.psyberition.arcessa.ui.unifiedIndicatorShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedPageIndicatorTest {
    private fun marks(items: List<IndicatorItem>) = items.map { it.mark }
    private fun active(items: List<IndicatorItem>) = items.map { it.active }

    @Test fun primaryHomepageIsTheWiderPillAndOtherPagesAreDotsInPageOrder() {
        val items = unifiedIndicatorItems(pageCount = 4, primary = 1, current = 1)
        assertEquals(listOf(0, 1, 2, 3), items.map { it.page })
        assertEquals(listOf(IndicatorMark.Dot, IndicatorMark.Pill, IndicatorMark.Dot, IndicatorMark.Dot), marks(items))
        assertEquals(1, items.count { it.mark == IndicatorMark.Pill })
    }

    @Test fun primaryDefaultsToTheFirstPageWhenNoPageIsMarked() {
        val items = unifiedIndicatorItems(pageCount = 3, primary = 0, current = 2)
        assertEquals(IndicatorMark.Pill, items[0].mark)
        assertEquals(listOf(false, false, true), active(items))
    }

    @Test fun activeStateShowsOnThePillAndOnExtraPageDots() {
        assertEquals(listOf(true, false, false), active(unifiedIndicatorItems(3, primary = 0, current = 0)))
        assertEquals(listOf(false, true, false), active(unifiedIndicatorItems(3, primary = 0, current = 1)))
        val moved = unifiedIndicatorItems(3, primary = 2, current = 2)
        assertEquals(IndicatorMark.Pill, moved[2].mark)
        assertTrue(moved[2].active)
    }

    @Test fun singlePageIsJustTheGrabberPill() {
        val items = unifiedIndicatorItems(pageCount = 1, primary = 0, current = 0)
        assertEquals(listOf(IndicatorItem(0, IndicatorMark.Pill, active = true)), items)
        // No pages yet still draws the one pill.
        assertEquals(1, unifiedIndicatorItems(pageCount = 0, primary = 0, current = 0).size)
    }

    @Test fun indicatorIsAlignedToTheThumbSide() {
        assertFalse(pageIndicatorOnLeft(leftHanded = false))
        assertTrue(pageIndicatorOnLeft(leftHanded = true))
    }

    @Test fun thumbSideMarkIsTheEndNearestTheThumb() {
        val items = unifiedIndicatorItems(pageCount = 3, primary = 2, current = 0)
        // Right-handed: the row ends at the right, so the last page is nearest the thumb.
        assertEquals(items[2], thumbSideItem(items, leftHanded = false))
        assertEquals(IndicatorMark.Pill, thumbSideItem(items, leftHanded = false)?.mark)
        // Lefty Mode: the row starts at the left, so the first page is nearest the thumb.
        assertEquals(items[0], thumbSideItem(items, leftHanded = true))
        assertEquals(IndicatorMark.Dot, thumbSideItem(items, leftHanded = true)?.mark)
    }

    @Test fun marksStartIndentedToTheEndOfTheDrawerButtonCornerRounding() {
        assertEquals(SearchBarSideMargin + CardCornerRadius, PageIndicatorSideIndent)
        // The pill and a dot both sit 6 dp inside their item box, so the row padding leaves out that inset
        // and the visible outer edge of either mark lands at PageIndicatorSideIndent (32 dp).
        val inset = (HomePageDotHit - HomePageDotSize) / 2
        assertEquals(PageIndicatorSideIndent - inset, indicatorSidePadding())
        assertEquals(26.dp, indicatorSidePadding())
        assertEquals(PageIndicatorSideIndent, indicatorSidePadding() + inset)
        assertEquals(32.dp, indicatorSidePadding() + inset)
    }

    @Test fun tappingThePillGoesHomeFromAnotherPageAndShowsHistoryOnTheHomePage() {
        assertEquals(GrabberTap.GoToPrimary, grabberTap(current = 2, primary = 0))
        assertEquals(GrabberTap.ShowHistory, grabberTap(current = 0, primary = 0))
        assertEquals(GrabberTap.ShowHistory, grabberTap(current = 1, primary = 1))
    }

    @Test fun swipingOrDraggingThePillUpShowsHistory() {
        assertTrue(grabberDragReveals(-MinimalHome.SWIPE_UP_DP))
        assertTrue(grabberDragReveals(-120f))
        assertFalse(grabberDragReveals(-MinimalHome.SWIPE_UP_DP + 1f))
        assertFalse(grabberDragReveals(80f))
    }

    @Test fun oneIndicatorReplacesTheSeparateHistoryPill() {
        // Grid home on screen, one page or more.
        assertTrue(unifiedIndicatorShown(gridHomeShown = true, minimalGrabberShown = false))
        // Minimal home while its history is hidden.
        assertTrue(unifiedIndicatorShown(gridHomeShown = false, minimalGrabberShown = true))
        // History mode, search, or the history open: no indicator.
        assertFalse(unifiedIndicatorShown(gridHomeShown = false, minimalGrabberShown = false))
    }
}
