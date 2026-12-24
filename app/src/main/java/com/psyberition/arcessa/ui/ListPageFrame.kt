package com.psyberition.arcessa.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The bottom chrome every screen with a search bar shares (#185): the search bar, the optional dock above it,
 * the page-indicator slot between them, and the content gap above that. [ListPageFrame] lays it out, and these
 * metrics size it, so no screen picks its own dock gap.
 *
 * The slot under a dock is always [CategoryDockGap], whether or not page dots show in it, so the dock and the
 * content above it sit at the same height on Home (History and Grid), Settings, and the other pages.
 */
internal val BottomChromeDockGap: Dp get() = CategoryDockGap

/** Height the optional dock takes above the search pill, including the page-indicator slot under it. */
internal fun dockSpace(hasDock: Boolean, dockHeight: Dp): Dp =
    if (hasDock && dockHeight > 0.dp) dockHeight + BottomChromeDockGap else 0.dp

/**
 * The strip between the search bar and what is above it: the [DockGap] under the dock, or with no dock the
 * [CardSpacing] * 2 the grid already keeps above the search bar. Always there, whether or not a page indicator
 * shows in it, so showing or hiding one never moves anything (#149).
 */
internal fun pageIndicatorGap(hasDock: Boolean): Dp =
    if (hasDock) BottomChromeDockGap else CardSpacing * 2

/**
 * Whether a page indicator (home or dock) sits at the left edge: on the thumb's side, so left in Lefty Mode and
 * right otherwise, like the home pages and the category dock (#149).
 */
internal fun pageIndicatorOnLeft(leftHanded: Boolean): Boolean = leftHanded

/**
 * How far the page dots sit in from the screen edge: the search bar's side margin plus the drawer
 * button's outer corner radius, so the first dot almost lines up with the end of that rounding (#167).
 */
internal val PageIndicatorSideIndent = SearchBarSideMargin + CardCornerRadius

/** Home page dots sit in an 18 dp hit box around a 6 dp dot; this padding puts the visible dot at [PageIndicatorSideIndent]. */
internal val HomePageDotHit = 18.dp
internal val HomePageDotSize = 6.dp
internal val HomePageDotsSidePadding = PageIndicatorSideIndent - (HomePageDotHit - HomePageDotSize) / 2

/**
 * When the Grid home's page dots and the favorites dock's page dots share the strip, both stay on the thumb's side,
 * next to each other: the dock dots closest to the thumb corner and the home dots beside them toward the middle.
 * True when the dock dots come first reading left to right, which is in Lefty Mode; otherwise they come last (#182).
 */
internal fun dockDotsBeforeHomeDots(leftHanded: Boolean): Boolean = pageIndicatorOnLeft(leftHanded)

/** From the screen bottom to the top of the search pill (and the dock above it): the grid's bottom padding. */
internal fun searchAreaHeight(bottomInset: Dp, searchBarHeight: Dp, dockSpace: Dp): Dp =
    bottomInset + SearchBarBottomMargin + searchBarHeight + dockSpace + CardSpacing * 2

/**
 * Shared frame of the apps and settings pages: a bottom-anchored grid under the top and bottom
 * edge frost, and the search bar row above the keyboard / navigation bar.
 *
 * [grid] receives the frost modifier and content padding to apply to its grid. The bottom padding
 * sits before the first (bottom) row and keeps it above the search pill; the top padding is at
 * the far end of the list, which scrolls under the top frost. The frost is drawn by the grid
 * itself (a blurred copy of its own content).
 *
 * The optional [dock] (of height [dockHeight]) sits directly above the search pill on the same
 * layer, outside the blurred grid, so it stays crisp; the grid's bottom padding clears it.
 */
@Composable
fun ListPageFrame(
    bottomBar: @Composable () -> Unit,
    dockHeight: Dp = 0.dp,
    dock: (@Composable () -> Unit)? = null,
    searchBarHeight: Dp = CompactSearchBarHeight,
    /**
     * Page indicator drawn centred vertically in the strip between the dock (or, with no dock, the grid) and the
     * search bar ([pageIndicatorGap]), which is always kept, so showing or hiding the indicator never moves the
     * dock, the grid or the search bar (#149).
     */
    pageIndicator: (@Composable () -> Unit)? = null,
    grid: @Composable (frost: Modifier, contentPadding: PaddingValues) -> Unit,
) {
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val bottomInset = WindowInsets.ime.union(WindowInsets.navigationBars)
        .asPaddingValues().calculateBottomPadding()

    // From the screen bottom to the top of the search pill.
    val dockSpace = dockSpace(dock != null, dockHeight)
    val searchAreaBottom = searchAreaHeight(bottomInset, searchBarHeight, dockSpace)

    CompositionLocalProvider(LocalSearchBarHeight provides searchBarHeight) {
    Box(Modifier.fillMaxSize()) {
        grid(
            Modifier.edgeFrost(
                topHeight = safe.calculateTopPadding() + TopFrostExtraHeight,
                bottomHeight = searchAreaBottom + BottomFrostExtraHeight,
                // #151: the frost ends where the cards rest, so a full page at rest stays crisp.
                topRestInset = safe.calculateTopPadding() + TopContentExtraPadding,
                bottomRestInset = searchAreaBottom,
            ),
            PaddingValues(
                top = safe.calculateTopPadding() + TopContentExtraPadding,
                bottom = searchAreaBottom,
            ),
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = bottomInset + SearchBarBottomMargin),
        ) {
            if (dockSpace > 0.dp) {
                dock?.invoke()
            }
            // With the dock, its gap; with no dock, the grid's bottom padding above the search bar (the strip is
            // drawn over the grid, which keeps clear of it).
            Box(
                Modifier.fillMaxWidth().height(pageIndicatorGap(dockSpace > 0.dp)),
                contentAlignment = Alignment.Center,
            ) {
                pageIndicator?.invoke()
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = SearchBarSideMargin)) { bottomBar() }
        }
    }
    }
}
