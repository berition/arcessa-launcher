package com.psyberition.arcessa.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.psyberition.arcessa.data.HomeToDock
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.psyberition.arcessa.data.DockGrid
import com.psyberition.arcessa.data.DockPages
import com.psyberition.arcessa.data.DockRows
import com.psyberition.arcessa.data.DockSlots
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.NameTags
import com.psyberition.arcessa.data.ScreenMoves
import com.psyberition.arcessa.data.SearchApp
import com.psyberition.arcessa.data.SlotMetrics

/**
 * The favorites dock: icon-only items, one row or several, above the search pill and outside the blurred
 * grid, so it stays crisp. It is a slot grid like the Grid home, with the same free placement: the
 * [SharedSlotGrid] of the shared grid places every slot by [HandOrder] (bottom row first, from the thumb corner),
 * draws each favorite in the shared [GridSlot] and takes its corners from [dockSlotCorners]. A slot can be
 * empty and stays empty when a favorite is removed; a drag moves nothing else, and a drop onto a favorite swaps.
 *
 * [slotItems] are the slots in logical order (slot 0 first, null = empty). The grid is [DockGrid]: with several
 * rows or a chosen size it is columns x rows, and only the rows up to the last filled one are drawn (so a dock
 * looks as it did until it is arranged); while an item is dragged every row is there to drop on. One row on Auto has
 * as many columns as slots, as it always had.
 *
 * Default look: the first and last icons of a row sit exactly where the icons of the grid's outer
 * columns sit, with the rest spaced evenly between them; one item leans to the thumb's side.
 *
 * Card look: equally sized cards, filled by the card background choice, spanning the
 * width of the grid with the grid's gaps. Cards next to each other are one group, so corners shared with a card
 * beside, above or below are small and the outer corners large.
 *
 * A dock with more favorites than its columns x rows holds is split into swipeable pages (#182), the way the
 * Settings category dock is (#164): each page holds columns x rows slots, pages are [CardSpacing] apart, and the
 * page dots are drawn in the gap under the dock ([onPages]). Each page keeps its own large outer corners at the
 * page boundary. A dock that fits stays one page, as before.
 */
@Composable
fun FavoritesDock(
    slotItems: List<HomeItem?>,
    iconSize: Dp,
    actions: ResultActions,
    iconEpoch: Int,
    /** Drag-and-drop and the screen reader's Move actions work only when this is true (the Custom order). */
    reorderEnabled: Boolean,
    /** Every slot of the dock in its new places after a drag or a Move action (null = empty). */
    onReorder: (List<HomeItem?>) -> Unit,
    /** A drag was tried while [reorderEnabled] is false. */
    onReorderBlocked: () -> Unit,
    modifier: Modifier = Modifier,
    /** The dock's grid size (Settings > Grid size): null (Auto) spreads the items over the row as always. */
    slots: Int? = null,
    /** Name tags beside the icons (1 or 2 columns only, see [NameTags.visible]). */
    labels: Boolean = false,
    /** Rows (Settings > Grid size > Dock), already within what the screen allows. One is the classic dock. */
    rows: Int = 1,
    /** Positions in each row when [rows] is more than one: the grid size, or for Auto what fits. */
    perRow: Int = slots ?: slotItems.size,
    /**
     * Dock-to-Home drag (Grid home mode): told where the finger is (window coordinates) while a favorite is
     * dragged, and asked when it is let go whether Home took it. Null: a release away from the dock snaps back.
     */
    dockToHome: DockToHomeDrag? = null,
    /** The screen reader's "Move to Home" on a favorite (Grid home mode); null leaves it out. */
    onMoveToHome: ((HomeItem) -> Unit)? = null,
    /**
     * Dock > Grid size > Dynamic (#74): each row is sized on its own and fills the full width ([perRow] is what
     * fits a row). A single page packs; a kept later page keeps its slots so the page stays (#192).
     */
    dynamic: Boolean = false,
    /** Told whether a drag is on (from pickup until the drop has settled), so Home holds its size meanwhile (#91). */
    onDragActive: (Boolean) -> Unit = {},
    /** Home items dragged onto the dock (Grid home mode); null leaves the dock as a target out. */
    homeToDock: HomeToDockTarget? = null,
    /** An app let go over a folder in the dock (#143): the app is tagged with the folder's tag. */
    onDropIntoFolder: (app: HomeItem, folder: HomeItem) -> Unit = { _, _ -> },
    /**
     * How many favorites the dock holds (the same capacity adding a favorite checks). The slots drawn can be
     * fewer (a 1-row Auto dock and a Dynamic dock draw only their favorites), so they can't say whether it is full.
     */
    favoriteCapacity: Int = Int.MAX_VALUE,
    /** Gets the dock's page count and current page whenever they change, for the dots under the dock (#182). */
    onPages: (count: Int, current: Int) -> Unit = { _, _ -> },
    /**
     * Pages when Dynamic is on and the dock overflows the selected grid (#193). Each page holds [pageRows]
     * rows of Dynamic-sized cards, capped at that grid. Off, overflow scrolls the top row sideways.
     */
    pagesEnabled: Boolean = dynamic,
    /** The dock's rows (Settings > Grid size > Dock), which a page holds. For a Dynamic dock [rows] is what it draws. */
    pageRows: Int = rows,
) {
    val fromHome = homeToDock
    val content = remember(slotItems) { DockSlots.content(slotItems) }
    if (content.isEmpty()) {
        SideEffect { onPages(1, 0) }
        return
    }
    val leftHanded = LocalHandedness.current == Handedness.Left
    val grid = remember(content.size, slots, perRow, rows, dynamic) {
        if (dynamic) DockGrid.dynamic(content.size, perRow) else DockGrid.of(content.size, slots, perRow, rows)
    }
    val byKey = remember(content) { content.filterNotNull().associateBy { it.key } }
    // Pages (#182, #192): a temporary extra page can open while a drag rests on either edge, even from one page.
    val rowsPerPage = if (dynamic) pageRows else rows
    val pageSize = DockPages.pageSize(if (dynamic) perRow else grid.columns, rowsPerPage)
    // 0 none, 1 after the last page, -1 before the first page (#192).
    var tempPage by remember { mutableStateOf(0) }
    val slotCount = when (tempPage) {
        1 -> DockPages.slotCountWithTempPage(grid.slotCount, pageSize)
        -1 -> grid.slotCount + pageSize
        else -> grid.slotCount
    }
    // Every slot of the grid has a key; an empty one has a placeholder that is never an item.
    val keys = remember(content, slotCount, tempPage, pageSize) {
        val base = List(grid.slotCount) { content.getOrNull(it)?.key ?: dockEmptyKey(it) }
        when (tempPage) {
            -1 -> List(pageSize) { dockEmptyKey(-1 - it) } + base
            1 -> base + List((slotCount - grid.slotCount).coerceAtLeast(0)) { dockEmptyKey(grid.slotCount + it) }
            else -> base
        }
    }
    val reorder = rememberReorderState(
        keys = keys,
        enabled = reorderEnabled,
        onReorder = { newKeys ->
            newKeys.map { byKey[it] }.let { items ->
                onReorder(if (dynamic) DockPages.keepPlacedPages(items, pageSize) else items)
            }
        },
        onClick = { key -> byKey[key]?.let(actions.onClick) },
        onLongClick = { key -> byKey[key]?.let(actions.onLongClick) },
        onBlocked = onReorderBlocked,
    )
    reorder.free = FreeDockSlots
    // Hovering over a favorite inserts the dragged one there and shifts the ones between, as the drop does (#126).
    reorder.previewSwap = true
    // Folders in the dock (#143 review): an app let go over a dock folder goes into it, with the ring as on Home.
    reorder.canDropOnto = { dragged, onto -> byKey[dragged] is AppItem && byKey[onto] is FolderItem }
    reorder.onDropOnto = { dragged, onto ->
        val app = byKey[dragged] as? AppItem
        val folder = byKey[onto] as? FolderItem
        if (app != null && folder != null) onDropIntoFolder(app, folder)
    }
    reorder.onMenuInterrupted = actions.onMenuInterrupted
    // A sorted dock can't be rearranged, but in Grid home mode its favorites can still be dragged out to Home (#90).
    reorder.dragOutWhenDisabled = dockToHome != null
    reorder.allowSingle = true
    val toHome by rememberUpdatedState(dockToHome)
    val draggedItem = remember { arrayOfNulls<HomeItem>(1) }
    reorder.onDragMoved = { window ->
        val out = toHome
        val key = reorder.liftedKey
        val item = key?.let { byKey[it] } ?: draggedItem[0]
        if (out != null && item != null) {
            draggedItem[0] = item
            out.moved(item, window)
        }
    }
    reorder.outsideAccepted = { toHome?.overHome() == true }
    reorder.onDragReleased = { cancel ->
        val out = toHome
        draggedItem[0] = null
        val key = reorder.liftedKey
        out != null && key != null && out.released(cancel, overDock = !reorder.isDraggingOutside)
    }
    val busyNow = reorder.isBusy
    SideEffect { onDragActive(busyNow) }
    val incoming = fromHome?.hover
    val incomingSlot = incoming?.slot
    val incomingPreview = remember(incoming, incomingSlot, keys, dynamic, reorderEnabled, favoriteCapacity) {
        incoming?.let { HomeToDock.drop(keys.map { k -> k.takeUnless(::isDockEmptyKey) }, it.key, incomingSlot, reorderEnabled, dynamic, favoriteCapacity) }
    }
    val previewKeys = (incomingPreview as? HomeToDock.Drop.Place)?.slots?.mapIndexed { i, k -> k ?: dockEmptyKey(i) }
    val shownKeys = previewKeys ?: reorder.shownKeys
    // A 1-row Auto dock (and a Dynamic one) draws only its favorites: while a Home item hovers and would add a
    // slot, the dock is laid out for that many, so the landing slot shows.
    val layoutGrid = if (shownKeys.size <= grid.slotCount) grid else remember(shownKeys.size, slots, perRow, rows, dynamic) {
        if (dynamic) DockGrid.dynamic(shownKeys.size, perRow) else DockGrid.of(shownKeys.size, slots, perRow, rows)
    }
    val columns = layoutGrid.columns
    // Name tags sit beside the icon, so only at 1 or 2 columns (#96).
    val labels = NameTags.visible(labels, columns)
    val sizing = dockSizing(columns)
    val occupied = remember(content, grid.slotCount) { List(grid.slotCount) { content.getOrNull(it) != null } }
    val dragging = reorder.liftedKey != null
    val target = reorder.targetSlot
    // Dynamic dock (#87): from pickup until the drop has settled, the rows keep the sizes, corners and height
    // they had before pickup, whatever the slots do meanwhile. The count before pickup is kept at rest.
    val restCount = remember { intArrayOf(shownKeys.size) }
    if (!reorder.isBusy) restCount[0] = shownKeys.size
    val frozenCount = if (dynamic) DockGrid.dynamicSizingCount(shownKeys.size, restCount[0], reorder.isBusy).takeIf { reorder.isBusy } else null
    val frozenRows = frozenCount?.let { DockGrid.dynamic(it, perRow).usedRows }
    // Grown by a hovering Home item's landing slot: corners follow the slots drawn.
    val cornerCount = frozenCount ?: if (shownKeys.size > occupied.size) shownKeys.size else occupied.size
    val corners = remember(occupied, cornerCount, columns, rows, leftHanded, dynamic, perRow) {
        if (dynamic) dynamicDockCorners(cornerCount, perRow, leftHanded) else dockSlotCorners(occupied, columns, rows, leftHanded)
    }
    // Pages (#182): more slots than the dock holds, when Dock pages is on. A Dynamic dock pages too then, each page
    // holding [pageRows] rows of [perRow] cards with Dynamic sizing; otherwise it grows rows instead.
    // A temporary page (#192) also draws the dock as pages, so a one-page dock can open another.
    val paged = pagesEnabled && (tempPage != 0 || DockPages.paged(shownKeys.size, pageSize))
    // Dynamic with pages: how many slots each page's rows are sized by while a drag holds the sizes from before pickup.
    val restPages = if (dynamic) DockGrid.dynamic(restCount[0], perRow).slotCount else 0
    // When Dock pages is on, the pager stays composed even for one page, so an edge hold can open a temporary page
    // without remounting the drag (#192).
    val pageCount = if (pagesEnabled) DockPages.pageCount(shownKeys.size.coerceAtLeast(1), pageSize) else 1
    val pager = rememberPagerState { pageCount }
    val pageScope = rememberCoroutineScope()
    /** Carries the view to the page [key] is on now (after a screen reader Move), when the dock has pages. */
    fun showPageOf(key: String) {
        if (!paged) return
        val i = reorder.shownKeys.indexOf(key)
        if (i < 0) return
        val page = DockPages.pageOf(i, pageSize).coerceIn(0, pageCount - 1)
        if (page != pager.currentPage) pageScope.launch { pager.animateScrollToPage(page) }
    }
    val pageOccupied = remember(shownKeys, byKey, incoming) {
        shownKeys.map { k -> byKey[k] != null && !(incoming != null && k == incoming.key) }
    }
    SideEffect { onPages(pageCount, if (pagesEnabled) pager.currentPage.coerceIn(0, pageCount - 1) else 0) }
    // The dragged favorite is drawn above the pages (they are clipped), where it was grabbed.
    if (pagesEnabled) reorder.hideLifted = { true } else reorder.hideLifted = { false }
    // The rows above the last filled one take no room at rest: they are drawn upwards out of the dock's own height.
    val restRows = frozenRows ?: grid.usedRows
    // Dynamic with pages: a page holds at most [pageRows] rows, so the dock never grows past them.
    val restHeight = dockHeight(iconSize, labels, if (dynamic && paged) minOf(restRows, rowsPerPage) else restRows)

    /** One slot of the dock, global slot [index]; [cornerIndex] indexes [corners] (or [cornerOverride] is used). */
    @Composable
    fun DockSlot(index: Int, cornerIndex: Int, cornerOverride: CardCorners? = null) {
        val key = shownKeys[index]
        // While a Home item hovers the dock, its own slot holds its key (it is drawn by Home, under the finger).
        val item = byKey[key]
        val incomingHere = incoming != null && key == incoming.key
        if (item == null || incomingHere) {
            // The Home item's landing slot is shown as the outlined slot; Home draws the item under the finger.
            EmptySlot(reorder, index, showing = dragging || incoming != null, target = target == index || incomingHere || (incomingSlot == index && incomingPreview !is HomeToDock.Drop.Place))
            return
        }
        val icon by rememberRenderedIcon(item.iconKey, actions, iconEpoch)
        val corner = cornerOverride ?: corners.getOrNull(cornerIndex)
        val shape = remember(corner) { (corner ?: CardCorners.All).toShape() }
        val fill = cardFill(icon)
        GridSlot(
            shape = shape,
            label = item.label,
            fill = if (folderShowsMicroCards(item)) null else fill.fill,
            border = if (folderShowsMicroCards(item)) null else fill.border,
            overlay = (if ((target == index && !reorder.isLifted(key)) || (incomingSlot == index && !incomingHere)) Modifier.border(2.dp, Color.White, shape) else Modifier)
                .then(if (reorder.folderPreviewSlot == index) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.CircleShape) else Modifier),
            reorder = SlotReorder(
                state = reorder,
                key = key,
                index = index,
                // Without a drag: the screen reader's custom actions, only while the order is the user's own.
                // They follow the screen (never around a row edge) and swap with the slot next to it, empty or not.
                moveActions = if (!reorder.canReorder) {
                    emptyList()
                } else {
                    dockMoveActions(reorder, key, index, columns, shownKeys.size, leftHanded).map { action ->
                        // A Move onto another page carries the view to the page the favorite went to (#182).
                        if (!paged) action else CustomAccessibilityAction(action.label) {
                            action.action().also { if (it) showPageOf(key) }
                        }
                    } +
                        (if (paged) dockPageMoveActions(reorder, key, index, shownKeys.size, pageSize, ::showPageOf) else emptyList()) +
                        listOfNotNull(onMoveToHome?.let { move -> CustomAccessibilityAction("Move to Home") { move(item); true } })
                },
            ),
        ) {
            if (item is FolderItem && folderShowsMicroCards(item)) {
                // A folder card is its micro cards (#154), filling the dock slot; its name tag sits over them.
                // An empty folder keeps the normal dock cell, with its name tag (#154 review).
                val iconOnRight = NameTags.sideIconOnRight(columns, HomeGrid.cellOf(index, columns.coerceAtLeast(1), leftHanded).column, leftHanded)
                Box(Modifier.fillMaxSize()) {
                    FolderMicroCardsView(item, actions, iconEpoch)
                    if (labels) {
                        Text(
                            text = item.label,
                            modifier = Modifier
                                .align(if (iconOnRight) Alignment.CenterStart else Alignment.CenterEnd)
                                .padding(horizontal = 6.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            color = FolderNameOnMicroCards,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else DockCell(
                item.label, labels, cardFill(icon),
                iconOnRight = NameTags.sideIconOnRight(columns, HomeGrid.cellOf(index, columns.coerceAtLeast(1), leftHanded).column, leftHanded),
            ) {
                ItemIcon(item, icon, iconSize, badgeAtStart = false, actions, iconEpoch)
            }
        }
    }

    if (!pagesEnabled) SharedSlotGrid(
            count = shownKeys.size,
            columns = columns,
            maxRows = rows,
            leftHanded = leftHanded,
            cellHeight = dockRowHeight(iconSize, labels),
            sizing = sizing.row,
            modifier = modifier
                .fillMaxWidth()
                .height(restHeight)
                .wrapContentHeight(Alignment.Bottom, unbounded = true)
                .zIndex(if (reorder.isBusy) 1f else 0f)
                .reorderContainer(reorder)
                .then(
                    if (fromHome == null) Modifier else Modifier
                        .onGloballyPositioned { fromHome.bounds = it.boundsInWindow() }
                        .onPlaced { fromHome.report(reorder, keys, favoriteCapacity, reorderEnabled, dynamic, byKey) },
                ),
            rowGap = CardSpacing,
            wrapHeight = true,
            // At rest the grid is only as tall as the rows drawn (up to the last filled one). Sized by every
            // slot, it was as tall as all the dock's rows, and its gesture handler covered the invisible rows
            // above, taking the taps and long-presses on the History (or Grid home) rows behind them (#77).
            // While a drag is on, every row counts, so the rows above show and take drops.
            heightRows = if (reorder.isBusy) null else grid.usedRows,
            scrollOverflow = if (dynamic) null else sizing.scrolling,
            dynamicRowCapacity = if (dynamic) perRow else null,
            dynamicSizingCount = frozenCount,
            slotKey = { shownKeys[it] },
        ) { index ->
            DockSlot(index, index)
        }
    fun extraTempKeys(): List<String> {
        val extra = (DockPages.slotCountWithTempPage(grid.slotCount, pageSize) - grid.slotCount).coerceAtLeast(0)
        return List(extra) { dockEmptyKey(grid.slotCount + it) }
    }
    fun leadingTempKeys(): List<String> = List(pageSize) { dockEmptyKey(-1 - it) }
    fun openTempPage(before: Boolean) {
        if (tempPage != 0 || pageCount >= DockPages.MAX_PAGES) return
        if (before) {
            tempPage = -1
            reorder.prependSlots(leadingTempKeys())
        } else {
            tempPage = 1
            reorder.appendSlots(extraTempKeys())
        }
    }
    fun closeTempPage() {
        when (tempPage) {
            1 -> reorder.dropTrailingSlots(extraTempKeys().size)
            -1 -> reorder.dropLeadingSlots(pageSize)
            else -> return
        }
        tempPage = 0
    }
    suspend fun goToEdgePage(side: Int, pages: Int): Boolean {
        val next = DockPages.edgeTarget(pager.currentPage, side, pages, leftHanded, allowTempPage = pagesEnabled && tempPage == 0) ?: return false
        if (next < 0) {
            openTempPage(before = true)
            snapshotFlow { pager.pageCount }.first { it > pages }
            pager.animateScrollToPage(0)
            return true
        }
        if (next >= pages) {
            openTempPage(before = false)
            snapshotFlow { pager.pageCount }.first { it > next }
        }
        pager.animateScrollToPage(next)
        // Back on a page that already existed: the temporary page was not kept.
        if (tempPage == 1 && next < pages) closeTempPage()
        if (tempPage == -1 && next > 0) {
            closeTempPage()
            pager.scrollToPage((next - 1).coerceAtLeast(0))
        }
        return true
    }
    // A drag that ends, or a Home hover that leaves, drops a temporary page that was not kept by a placement (#192).
    LaunchedEffect(reorder.isBusy, fromHome?.hover, tempPage) {
        if (tempPage != 0 && !reorder.isBusy && fromHome?.hover == null) closeTempPage()
    }
    if (pagesEnabled) {
        // Resting the dragged favorite on a side edge carries the view to the page next door, as on Home.
        // On either end the edge opens a temporary page (#192), including from a dock that has one page.
        val edgePx = with(LocalDensity.current) { DockPageEdgeZone.toPx() }
        LaunchedEffect(pager, leftHanded, edgePx, pagesEnabled) {
            snapshotFlow {
                val point = reorder.dragPoint
                val size = reorder.containerSize
                when {
                    point == null || size == null -> 0
                    point.x < edgePx -> -1
                    point.x > size.width - edgePx -> 1
                    else -> 0
                }
            }.distinctUntilChanged().collectLatest { side ->
                if (side != 0) {
                    delay(DOCK_PAGE_EDGE_DWELL_MILLIS)
                    if (goToEdgePage(side, pager.pageCount)) {
                        // The pages moved under the still finger: take the slot now under it as the target.
                        reorder.dragPoint?.let(reorder::dragTo)
                    }
                }
            }
        }
        // A Home item dragged onto the dock and rested on a side edge carries the view to the page next door too.
        // Only which side the finger is on is tracked, so moving within a side doesn't restart the dwell.
        LaunchedEffect(pager, leftHanded, edgePx, fromHome, pagesEnabled) {
            val target = fromHome ?: return@LaunchedEffect
            snapshotFlow {
                val point = target.windowPoint?.takeIf { target.hover != null }
                val b = target.bounds
                when {
                    point == null || b == null -> 0
                    point.x < b.left + edgePx -> -1
                    point.x > b.right - edgePx -> 1
                    else -> 0
                }
            }.distinctUntilChanged().collectLatest { side ->
                if (side != 0) {
                    delay(DOCK_PAGE_EDGE_DWELL_MILLIS)
                    if (goToEdgePage(side, pager.pageCount)) target.refreshHover()
                }
            }
        }
    }
    if (pagesEnabled) {
        Box(
            modifier
                .fillMaxWidth()
                .height(restHeight)
                .zIndex(if (reorder.isBusy) 1f else 0f)
                .reorderContainer(reorder)
                .then(
                    if (fromHome == null) Modifier else Modifier
                        .onGloballyPositioned { fromHome.bounds = it.boundsInWindow() }
                        .onPlaced { fromHome.report(reorder, keys, favoriteCapacity, reorderEnabled, dynamic, byKey) },
                ),
        ) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize().clipToBounds(),
                reverseLayout = !leftHanded,
                pageSpacing = CardSpacing,
                beyondViewportPageCount = pageCount,
                userScrollEnabled = pageCount > 1 && !reorder.isBusy,
                key = { it },
            ) { page ->
                val pageSlots = DockPages.slotsOf(page, shownKeys.size, pageSize)
                // Dynamic packs each page at rest, so a kept page shows its favorites without empty holes (#192, #193).
                val pageKeys = if (dynamic && !reorder.isBusy && incoming == null) {
                    pageSlots.map { shownKeys[it] }.filter { byKey[it] != null }
                } else pageSlots.map { shownKeys[it] }
                val pageCountOnPage = pageKeys.size
                val pageCorners = if (dynamic) {
                    dynamicDockCorners(pageCountOnPage, perRow, leftHanded)
                } else dockGridPageCorners(pageOccupied, columns, rows, page, leftHanded)
                SharedSlotGrid(
                    count = pageCountOnPage,
                    columns = columns,
                    maxRows = rowsPerPage,
                    leftHanded = leftHanded,
                    cellHeight = dockRowHeight(iconSize, labels),
                    sizing = sizing.row,
                    modifier = if (dynamic) Modifier.fillMaxSize().wrapContentHeight(Alignment.Bottom) else Modifier.fillMaxSize(),
                    rowGap = CardSpacing,
                    wrapHeight = true,
                    // A Dynamic page is as tall as the rows it draws, at the bottom, like the Dynamic dock.
                    heightRows = if (dynamic || reorder.isBusy) null else rows,
                    dynamicRowCapacity = if (dynamic) perRow else null,
                    dynamicSizingCount = if (dynamic && reorder.isBusy) DockPages.slotsOf(page, restPages, pageSize).count() else null,
                    slotKey = { pageKeys[it] },
                ) { local ->
                    val index = shownKeys.indexOf(pageKeys[local]).takeIf { it >= 0 } ?: (pageSlots.first + local)
                    DockSlot(index, if (dynamic) local else local, pageCorners.getOrNull(local))
                }
            }
            // The dragged favorite, drawn here so the clipped pages never hide it when it crosses to another page.
            val liftedKey = reorder.liftedKey
            val liftedAt = reorder.liftedTopLeft
            val liftedItem = liftedKey?.let { byKey[it] }
            if (liftedKey != null && liftedAt != null && liftedItem != null) {
                val origin = shownKeys.indexOf(liftedKey).coerceAtLeast(0)
                val originPage = DockPages.pageOf(origin, pageSize)
                val shape = remember(origin, pageOccupied, columns, rows, leftHanded, dynamic, perRow) {
                    if (dynamic) {
                        dynamicDockCorners(DockPages.slotsOf(originPage, shownKeys.size, pageSize).count(), perRow, leftHanded)
                            .getOrNull(origin - originPage * pageSize) ?: CardCorners.All
                    }
                    else dockGridPageCorners(pageOccupied, columns, rows, originPage, leftHanded)
                        .getOrNull(origin - originPage * pageSize) ?: CardCorners.All
                }.toShape()
                val bounds = reorder.slotBoundsInWindow(origin)
                val density = LocalDensity.current
                val w = bounds?.let { with(density) { it.width.toDp() } }
                val h = dockRowHeight(iconSize, labels)
                val icon by rememberRenderedIcon(liftedItem.iconKey, actions, iconEpoch)
                val fill = cardFill(icon)
                val micro = folderShowsMicroCards(liftedItem)
                Box(
                    Modifier
                        .zIndex(3f)
                        .offset { IntOffset(liftedAt.x.roundToInt(), liftedAt.y.roundToInt()) }
                        .then(if (w != null) Modifier.size(w, h) else Modifier.size(h))
                        .graphicsLayer {
                            scaleX = 1.08f
                            scaleY = 1.08f
                            shadowElevation = 14.dp.toPx()
                            this.shape = shape
                        }
                        .clip(shape)
                        .then(if (micro) Modifier else Modifier.cardSurface(fill.fill, shape, fill.border)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (liftedItem is FolderItem && micro) {
                        FolderMicroCardsView(liftedItem, actions, iconEpoch)
                    } else DockCell(
                        liftedItem.label, labels, fill,
                        iconOnRight = NameTags.sideIconOnRight(
                            columns, HomeGrid.cellOf(origin, columns.coerceAtLeast(1), leftHanded).column, leftHanded,
                        ),
                    ) {
                        ItemIcon(liftedItem, icon, iconSize, badgeAtStart = false, actions, iconEpoch)
                    }
                }
            }
    }
    }
}

/**
 * Where a favorite dragged out of the dock can go besides the dock: the Home grid. See [FavoritesDock].
 */
@Stable
interface DockToHomeDrag {
    /** The finger dragging [item] moved to [windowPoint]. */
    fun moved(item: HomeItem, windowPoint: Offset)

    /** Whether the finger is over a Home cell the favorite can land in. */
    fun overHome(): Boolean

    /** Let go ([cancel] when the gesture was cut short); [overDock] when the release is on the dock. True when Home took it. */
    fun released(cancel: Boolean, overDock: Boolean): Boolean
}

/** The placeholder key of empty dock slot [index]; never a real key (those don't start with a NUL). */
private fun dockEmptyKey(index: Int): String = "\u0000dock:$index"

private fun isDockEmptyKey(key: String): Boolean = key.startsWith('\u0000')

private var dockGapCounter = 0

/**
 * The corners of a Dynamic dock's [count] cards at [perRow] a row, by logical slot: cards next to each other in
 * a row are one group, and rows of different widths don't line up, so each row is a group of its own (like a
 * scrolling top row).
 */
private fun dynamicDockCorners(count: Int, perRow: Int, leftHanded: Boolean): List<CardCorners> {
    val out = ArrayList<CardCorners>(count)
    for (size in DockGrid.dynamicRowSizes(count, perRow)) {
        for (k in 0 until size) out += rowCorners(if (leftHanded) k else size - 1 - k, size)
    }
    return out
}

/** The empty slots of the dock, for [ReorderState.free]. */
private val FreeDockSlots = FreeSlots<String>(isEmpty = ::isDockEmptyKey, newEmpty = { "\u0000dock-gap:" + dockGapCounter++ })

/**
 * What goes inside a dock slot: the icon, with its name beside it when name tags show (the slot already
 * tells the screen reader the name). [iconOnRight]: the icon on the right, the name on the left.
 */
@Composable
private fun DockCell(label: String, labels: Boolean, fill: CardFill, iconOnRight: Boolean, icon: @Composable () -> Unit) {
    if (!labels) {
        icon()
        return
    }
    Row(
        Modifier.fillMaxSize().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name: @Composable () -> Unit = {
            Text(
                text = label,
                modifier = Modifier.weight(1f).clearAndSetSemantics {},
                color = fill.label,
                style = MaterialTheme.typography.labelSmall.let { if (fill.labelShadow) it.copy(shadow = LabelShadow) else it },
                textAlign = if (iconOnRight) TextAlign.End else TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (iconOnRight) {
            name()
            Spacer(Modifier.width(DockLabelSpacing))
            icon()
        } else {
            icon()
            Spacer(Modifier.width(DockLabelSpacing))
            name()
        }
    }
}

/** How a dock's cells are sized: [row] for its rows, [scrolling] for a top row that holds more than fits. */
private class DockSizing(val row: SlotSizing, val scrolling: SlotSizing.Fixed)

/**
 * The dock's cell sizing for a grid [columns] wide (it is also how many fit across the screen when a row scrolls):
 * The dock is always cards now: equal cells filling the width with the grid's gaps.
 */
@Composable
private fun dockSizing(columns: Int): DockSizing =
    DockSizing(
        row = SlotSizing.Equal(CardHorizontalMargin, CardSpacing),
        scrolling = SlotSizing.Fixed(
            cellWidth = SlotMetrics.overflowCardWidth(
                columns,
                LocalConfiguration.current.screenWidthDp.toFloat(),
                CardHorizontalMargin.value,
                CardSpacing.value,
            ).dp,
            gap = CardSpacing,
            sideMargin = CardHorizontalMargin,
        ),
    )

/** The screen reader's Move actions for a favorite at logical [index] of a dock grid, named by where it goes on screen. */
private fun dockMoveActions(
    state: ReorderState<String>,
    key: String,
    index: Int,
    columns: Int,
    count: Int,
    leftHanded: Boolean,
): List<CustomAccessibilityAction> = ScreenMoves.forSlot(index, columns, count, leftHanded).map { move ->
    CustomAccessibilityAction(move.label) { state.moveBy(key, move.target - index) }
}

/**
 * The screen reader's page moves for a favorite at logical [index] of a paged dock (#182): "Move to previous page"
 * and "Move to next page" put it in the same place on that page (that page's last slot when it is shorter), and
 * [showPageOf] carries the view there.
 */
private fun dockPageMoveActions(
    state: ReorderState<String>,
    key: String,
    index: Int,
    count: Int,
    pageSize: Int,
    showPageOf: (String) -> Unit,
): List<CustomAccessibilityAction> {
    val page = DockPages.pageOf(index, pageSize)
    val pages = DockPages.pageCount(count, pageSize)
    return listOfNotNull(
        if (page > 0) "Move to previous page" to -1 else null,
        if (page < pages - 1) "Move to next page" to 1 else null,
    ).map { (label, delta) ->
        CustomAccessibilityAction(label) {
            val target = DockPages.samePlaceOnPage(index, delta, count, pageSize) ?: return@CustomAccessibilityAction false
            val moved = state.moveBy(key, target - index)
            if (moved) showPageOf(key)
            moved
        }
    }
}

/** The height of a dock of [rows] rows (see [dockRowHeight]), with the gaps between them. */
@Composable
fun dockHeight(iconSize: Dp, labels: Boolean, rows: Int): Dp {
    val count = rows.coerceAtLeast(1)
    return dockRowHeight(iconSize, labels) * count + CardSpacing * (count - 1)
}

/** The height of a dock row with icons of [iconSize]: name tags sit beside the icon, so they add no height. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun dockRowHeight(iconSize: Dp, labels: Boolean): Dp = cardHeight(iconSize)

internal val DockLabelSpacing = 8.dp

/** How close to a side a dragged favorite has to be, and for how long, to be carried to the page next door (#182). */
private val DockPageEdgeZone = 28.dp
private const val DOCK_PAGE_EDGE_DWELL_MILLIS = 550L

/**
 * The search apps bar: while the search pill has text it takes the favorites dock's place, same
 * layer (unblurred) and same layout (one row of the shared slot grid), with the default search app first.
 * Tapping an app runs the current query there. More apps than [capacity] scroll horizontally.
 */
@Composable
fun SearchAppsBar(
    apps: List<SearchApp>,
    iconSize: Dp,
    capacity: Int,
    actions: ResultActions,
    iconEpoch: Int,
    onPick: (SearchApp) -> Unit,
    modifier: Modifier = Modifier,
    onLongPress: ((SearchApp) -> Unit)? = null,
) {
    if (apps.isEmpty()) return
    // Like the dock: the first app is in the thumb's corner.
    val leftHanded = LocalHandedness.current == Handedness.Left
    val columns = (if (apps.size > capacity) capacity else apps.size).coerceAtLeast(1)
    val sizing = dockSizing(columns)
    val corners = remember(apps.size, columns, leftHanded) { dockCorners(apps.size, columns, 1, leftHanded) }
    SharedSlotGrid(
        count = apps.size,
        columns = columns,
        maxRows = 1,
        leftHanded = leftHanded,
        cellHeight = dockRowHeight(iconSize, labels = false),
        sizing = sizing.row,
        modifier = modifier.fillMaxWidth(),
        rowGap = CardSpacing,
        wrapHeight = true,
        scrollOverflow = sizing.scrolling,
    ) { index ->
        val app = apps[index]
        val icon by rememberRenderedIcon(app.iconKey(), actions, iconEpoch)
        val shape = remember(corners[index]) { corners[index].toShape() }
        val fill = cardFill(icon)
        GridSlot(
            shape = shape,
            label = "Search in ${app.label}",
            fill = fill.fill,
            border = fill.border,
            onClick = { onPick(app) },
            onLongClick = onLongPress?.let { l -> { l(app) } },
        ) {
            icon?.let { Image(bitmap = it.image, contentDescription = null, modifier = Modifier.size(iconSize)) }
        }
    }
}

/** A Home item hovering over the dock: its key on Home, the item, and the dock slot under the finger (null: none). */
class HomeHover(val key: String, val item: HomeItem, val slot: Int?)

/**
 * The dock as a drop target for Grid home items: Home tells it where the finger is ([hover]) and when it lets
 * go ([release]); the dock works out the slot and the preview. See [HomeToDock].
 */
@Stable
class HomeToDockTarget {
    /** The dock's bounds on the window, once laid out. */
    var bounds: androidx.compose.ui.geometry.Rect? = null

    var hover by mutableStateOf<HomeHover?>(null)
        internal set

    /** Where the finger dragging a Home item was last seen (window coordinates), while it is over the dock. */
    internal var windowPoint by mutableStateOf<Offset?>(null)
        private set

    internal var state: ReorderState<String>? = null
    internal var keys: List<String> = emptyList()
    internal var capacity = Int.MAX_VALUE
    internal var canReorder = true
    internal var dynamic = false
    internal var byKey: Map<String, HomeItem> = emptyMap()

    /** Saves the dock's slots after a Home item landed ([slots]: every slot, null where empty). */
    var onPlace: (slots: List<String?>, byKey: Map<String, HomeItem>, incoming: HomeItem) -> Unit = { _, _, _ -> }

    /** Tells the user why a drop on the dock didn't happen. */
    var onToast: (String) -> Unit = {}

    internal fun report(state: ReorderState<String>, keys: List<String>, capacity: Int, canReorder: Boolean, dynamic: Boolean, byKey: Map<String, HomeItem>) {
        this.state = state
        this.keys = keys
        this.capacity = capacity
        this.canReorder = canReorder
        this.dynamic = dynamic
        this.byKey = byKey
    }

    fun contains(windowPoint: Offset): Boolean = bounds?.contains(windowPoint) == true

    private fun slotAt(windowPoint: Offset): Int? {
        val st = state ?: return null
        val local = st.toWindow(Offset.Zero)?.let { windowPoint - it } ?: return null
        return st.slotAtPoint(local)
    }

    /** The finger dragging Home item [item] ([key] on Home) moved to [windowPoint]. */
    fun moved(key: String, item: HomeItem, windowPoint: Offset) {
        val over = contains(windowPoint)
        this.windowPoint = if (over) windowPoint else null
        hover = if (over) HomeHover(key, item, slotAt(windowPoint)) else null
    }

    /** Works out the hovered slot again where the finger is, after the dock's pages moved under it (#182). */
    internal fun refreshHover() {
        val h = hover ?: return
        val point = windowPoint ?: return
        hover = HomeHover(h.key, h.item, slotAt(point))
    }

    fun clear() { hover = null; windowPoint = null }

    /**
     * Home item [item] was let go at [windowPoint] ([cancel] when the gesture was cut short). True when the dock
     * took it, so it leaves Home; false when it didn't (cancelled, not over the dock, full, or already there in a
     * sorted dock), and then it goes back to its Home cell.
     */
    fun release(key: String, item: HomeItem, windowPoint: Offset, cancel: Boolean): Boolean {
        val over = !cancel && contains(windowPoint)
        val slot = if (over) slotAt(windowPoint) else null
        hover = null
        this.windowPoint = null
        if (!over) return false
        val slots = keys.map { k -> k.takeUnless(::isDockEmptyKey) }
        return when (val drop = HomeToDock.drop(slots, key, slot, canReorder, dynamic, capacity)) {
            is HomeToDock.Drop.Place -> { onPlace(drop.slots, byKey, item); true }
            HomeToDock.Drop.AlreadyThere -> { onToast("ITEM is already in the dock".replace("ITEM", item.label)); false }
            HomeToDock.Drop.Full -> { onToast("The dock is full. ITEM stays on Home".replace("ITEM", item.label)); false }
        }
    }
}
