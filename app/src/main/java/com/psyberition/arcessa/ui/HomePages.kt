package com.psyberition.arcessa.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.HomeLayout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Several free-arranged home pages, swiped sideways (Settings > Home mode > Free arrange). The dock
 * and the search bar sit outside, so they stay put while the pages move. Pages run left to right in
 * either hand, as everywhere on Android; only the page dots lean to the thumb's side.
 *
 * Swiping is on only with more than one page and never while something is being dragged. A dragged
 * item resting on a side edge is carried to the page next door (a new page is made past the last one).
 * The page menu (press and hold on an empty spot or on the dots) adds, moves and removes pages.
 */

/** What a home page asks of the pages around it. */
@Stable
class HomePagesControl internal constructor(
    /** A drag on [page] rests on its left ([side] -1) or right (+1) edge. */
    val onEdge: (page: Int, side: Int, state: ReorderState<String>) -> Unit,
    /** Whether something is being dragged on the page on screen. */
    val onDragging: (Boolean) -> Unit,
    /** Opens the menu of [page]. */
    val onPageMenu: (page: Int) -> Unit,
    /** Moves an item to another page without dragging (the screen reader's actions). */
    val onMoveToPage: (key: String, label: String, page: Int) -> Unit,
)

/** What the home pages need from the screen around them, beyond a single page's [HomePageActions]. */
@Stable
class HomePagesActions(
    /** The pager settled on a page. */
    val onPageSettled: (Int) -> Unit,
    /** Adds an empty page at the end for an item carried past the last page; its index, or null when there can't be more. */
    val onAddPage: () -> Int?,
    val onMoveToPage: (key: String, label: String, page: Int) -> Unit,
    val onPageMenu: (page: Int) -> Unit,
    /** The page asked for by [request] was shown. */
    val onRequestHandled: () -> Unit,
)

/** Height of the strip with the page dots, in the gap between the dock and the search bar (#149). */
internal val HomePageDotsHeight = CardSpacing * 2

/**
 * The free-arranged home: [pages] of items, each a [FreeArrangeHome], in a sideways pager with page
 * dots once there is more than one page. [pagerState] is kept by the screen around it, so the page
 * stays where it was while search results cover the pages for a moment. [request] asks for a page to
 * be shown (a page added or moved).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FreeArrangePages(
    pages: List<List<HomeItem?>>,
    actions: ResultActions,
    homeActions: HomePageActions,
    pagesActions: HomePagesActions,
    dragSource: HomeDragSource,
    iconSize: Dp,
    iconEpoch: Int,
    leftHanded: Boolean,
    contentPadding: PaddingValues,
    undo: HomeUndo?,
    selectedKey: String?,
    request: Int?,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
    fixedColumns: Int? = null,
    labels: Boolean = true,
    fixedRows: Int? = null,
    /** The Grid home's widgets (#139), each on its page. */
    widgets: List<com.psyberition.arcessa.data.HomeWidget> = emptyList(),
    widgetActions: WidgetActions? = null,
    resizingWidget: Int? = null,
) {
    val pageCount = pages.size.coerceAtLeast(1)
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    val currentPages by rememberUpdatedState(pages)
    val callbacks by rememberUpdatedState(pagesActions)
    // A widget being dragged holds the pager still, like any other Home item.
    val pageWidgetActions = remember(widgetActions) {
        widgetActions?.let { a -> WidgetActions(a.onMenu, a.onMove, a.onResize, a.onRemove, a.onEdge, a.onGrid, a.onResizeDone, onDragging = { dragging = it }) }
    }

    LaunchedEffect(pagerState) { snapshotFlow { pagerState.settledPage }.collect { callbacks.onPageSettled(it) } }
    LaunchedEffect(request) {
        val target = request ?: return@LaunchedEffect
        showPage(pagerState, target)
        callbacks.onRequestHandled()
    }

    val control = remember(pagerState, dragSource) {
        HomePagesControl(
            onEdge = { page, side, state ->
                val all = currentPages
                val target = page + side
                val key = state.liftedKey
                val external = state.isExternalDrag
                val onPage = all.getOrNull(page).orEmpty().filterNotNull()
                val item = onPage.firstOrNull { dragSource.key(it) == key }
                val canGoOn = when {
                    key == null || target < 0 -> false
                    target < all.size -> true
                    // Past the last page: only when something stays behind, so no empty page is left in the middle.
                    external -> onPage.isNotEmpty()
                    else -> onPage.size > 1
                }
                if (canGoOn && (external || item != null)) {
                    val point = state.dragPoint?.let(state::toWindow)
                    val made = if (target >= all.size) callbacks.onAddPage() != null else true
                    if (made && (external || point != null)) {
                        if (!external && item != null && point != null) {
                            // The page next door picks the item up where the finger is; dropped there, it moves pages.
                            state.handOff(move = dragSource::move, end = { cancel -> dragSource.end(cancel) })
                            dragSource.startFromHome(item, point)
                        }
                        scope.launch { showPage(pagerState, target) }
                    }
                }
            },
            onDragging = { dragging = it },
            onPageMenu = { page -> callbacks.onPageMenu(page) },
            onMoveToPage = { key, label, page -> callbacks.onMoveToPage(key, label, page) },
        )
    }

    val carrying = dragSource.item != null
    BoxWithConstraints(modifier.fillMaxSize()) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // While something is carried across pages, every page stays laid out so the drag is never cut short.
            // Every page stays laid out, so no page is disposed or re-attached when a drag or a carry (a dock
            // favorite on its way to Home) starts: that kept the Home target of a dock drag attached (#90).
            beyondViewportPageCount = pageCount,
            userScrollEnabled = pageCount > 1 && !dragging && !carrying,
            key = { it },
        ) { page ->
            val isCurrent = page == pagerState.currentPage
            FreeArrangeHome(
                items = pages.getOrNull(page).orEmpty(),
                actions = actions,
                homeActions = homeActions,
                dragSource = dragSource,
                iconSize = iconSize,
                iconEpoch = iconEpoch,
                leftHanded = leftHanded,
                contentPadding = contentPadding,
                selectedKey = selectedKey,
                fixedColumns = fixedColumns,
                labels = labels,
                fixedRows = fixedRows,
                page = page,
                pageCount = pageCount,
                isCurrent = isCurrent,
                pages = control,
                homeEmpty = pages.all { p -> p.all { it == null } } && widgets.isEmpty(),
                widgets = widgets.filter { it.page == page },
                widgetActions = pageWidgetActions,
                resizingWidget = resizingWidget,
            )
        }
        // One Undo offer for all pages, outside the pager, so it stays put while pages swipe and its
        // timeout isn't restarted by a page change (#148).
        if (undo != null) {
            UndoBar(
                undo = undo,
                onUndo = homeActions.onUndo,
                onTimeout = { homeActions.onDismissRemoval(undo.id) },
                // Above the bottom row, on the thumb's side, so it never covers a Home card.
                modifier = Modifier
                    .align(if (leftHanded) Alignment.BottomStart else Alignment.BottomEnd)
                    .padding(
                        bottom = contentPadding.calculateBottomPadding() + gridHomeCellHeight(
                            maxWidth = maxWidth,
                            maxHeight = maxHeight,
                            contentPadding = contentPadding,
                            iconSize = iconSize,
                            fixedColumns = fixedColumns,
                            fixedRows = fixedRows,
                            labels = labels,
                        ) + 8.dp,
                    ),
            )
        }
    }
}

/** Shows [page] once the pager has it (a page just added appears a moment later). */
private suspend fun showPage(pagerState: PagerState, page: Int) {
    val target = page.coerceAtLeast(0)
    snapshotFlow { pagerState.pageCount }.first { it > target }
    pagerState.animateScrollToPage(target)
}

/**
 * The page dots, in the gap between the dock and the search bar on the thumb's side: the current page is the bright one.
 * Tapping a dot goes to its page and holding one opens that page's menu; screen readers hear
 * "Page 2 of 3" and get the same through their actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomePageDots(
    count: Int,
    current: Int,
    leftHanded: Boolean,
    onGo: (Int) -> Unit,
    onMenu: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * These share the strip with the favorites dock's page dots, beside them on the thumb's side, so the row is
     * only as wide as its dots and the strip places both sets (#182).
     */
    besideDockDots: Boolean = false,
) {
    Row(
        if (besideDockDots) modifier.height(HomePageDotsHeight)
        else modifier
            .fillMaxWidth()
            .height(HomePageDotsHeight)
            .padding(horizontal = SearchBarSideMargin + 8.dp),
        horizontalArrangement = if (pageIndicatorOnLeft(leftHanded)) Arrangement.Start else Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (page in 0 until count) {
            val selected = page == current
            Box(
                Modifier
                    .width(18.dp)
                    .height(HomePageDotsHeight)
                    .combinedClickable(onClick = { onGo(page) }, onLongClick = { onMenu(page) })
                    .semantics {
                        contentDescription = "Page ${page + 1} of $count"
                        stateDescription = if (selected) "Current page" else ""
                        this.selected = selected
                        role = Role.Tab
                        onClick("Go to page") { onGo(page); true }
                        onLongClick("Page options") { onMenu(page); true }
                        customActions = listOf(CustomAccessibilityAction("Page options") { onMenu(page); true })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(if (selected) 7.dp else 6.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (selected) 1f else 0.45f)),
                )
            }
        }
    }
}
