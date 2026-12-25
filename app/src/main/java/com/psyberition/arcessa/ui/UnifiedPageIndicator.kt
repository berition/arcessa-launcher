package com.psyberition.arcessa.ui

import com.psyberition.arcessa.data.MinimalHome

/** One mark of the unified page indicator (#167): a dot, or the wider pill that is also the history grabber. */
internal enum class IndicatorMark { Dot, Pill }

/** A mark of the unified page indicator, for home page [page]. */
internal data class IndicatorItem(val page: Int, val mark: IndicatorMark, val active: Boolean)

/** What a tap on the grabber pill does. */
internal enum class GrabberTap { GoToPrimary, ShowHistory }

/** The grabber pill, as the history panel indicator drew it: 36 x 4 dp. */
internal const val GRABBER_PILL_WIDTH_DP = 36f
internal const val GRABBER_PILL_HEIGHT_DP = 4f

/**
 * The unified page indicator (#167): the page set as the primary homepage ([primary]) is a wider pill, in place of
 * a dot, and that pill is the history grabber, replacing the separate history panel pill. Every other page is a
 * dot beside it. Marks stay in page order, left to right, as the home pages themselves run in either hand.
 * [active] is the page on screen, shown brighter, whether it is the pill or a dot.
 */
internal fun unifiedIndicatorItems(pageCount: Int, primary: Int, current: Int): List<IndicatorItem> {
    val count = pageCount.coerceAtLeast(1)
    val home = primary.coerceIn(0, count - 1)
    return (0 until count).map { page ->
        IndicatorItem(page, if (page == home) IndicatorMark.Pill else IndicatorMark.Dot, active = page == current)
    }
}

/**
 * The mark nearest the thumb corner, where the indicator starts: the first page in Lefty Mode, the last page
 * otherwise, since the row is aligned to the thumb's side.
 */
internal fun thumbSideItem(items: List<IndicatorItem>, leftHanded: Boolean): IndicatorItem? =
    if (pageIndicatorOnLeft(leftHanded)) items.firstOrNull() else items.lastOrNull()

/**
 * Tapping the grabber pill goes to the primary homepage when another page is showing; on the primary homepage
 * itself, the tap brings up the history, as the grabber does.
 */
internal fun grabberTap(current: Int, primary: Int): GrabberTap =
    if (current == primary) GrabberTap.ShowHistory else GrabberTap.GoToPrimary

/** A drag on the grabber pill brings up the history on the same upward swipe as the home screen does. */
internal fun grabberDragReveals(totalDragDp: Float): Boolean = MinimalHome.revealsOnSwipe(totalDragDp)

/**
 * Where the unified indicator shows: on the Grid home while it is on screen (one page or more, since the pill is
 * the grabber), and on the Minimal home while its history is hidden. Never a second, separate history pill.
 */
internal fun unifiedIndicatorShown(gridHomeShown: Boolean, minimalGrabberShown: Boolean): Boolean =
    gridHomeShown || minimalGrabberShown
