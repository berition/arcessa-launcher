package com.psyberition.arcessa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.HomeWidget
import com.psyberition.arcessa.data.WidgetLayout
import androidx.compose.ui.layout.onPlaced
import com.psyberition.arcessa.data.HoldGesture
import com.psyberition.arcessa.data.HomeLayout
import com.psyberition.arcessa.data.ScreenMoves
import com.psyberition.arcessa.data.HomeMode
import com.psyberition.arcessa.data.NameTags
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The home page modes (Settings > Home mode). [HomePageHost] decides what the area above the dock
 * shows while nothing is typed; typing always shows the search results instead. Free arrange is a
 * snapping grid the user fills by dragging things in from search, the drawer or the dock.
 * Slot 0 is in the bottom corner on the thumb's side and the grid fills away from the thumb, then
 * upwards (see [HomeGrid]). Dragging reuses the reorder system in Reorder.kt. Minimal shows nothing
 * above the dock until the history is asked for (see [MinimalHomePage]).
 */

/** Height of the band at the top of the home page that appears while dragging: remove, or cancel a drop. */

/** Side margins of the home grid, the same as the search bar's. */
private val HomeSideMargin = SearchBarSideMargin

/** A home tile's side padding around its icon (see [HomeTile]). */
private val HomeTileSidePadding = 4.dp

/** How long the Undo offer after a removal stays up. */
private const val UNDO_MILLIS = 5_000L

/** How close to a side a dragged item has to be, and for how long, to be carried to the page next door. */
private val PageEdgeZone = 28.dp
private const val PAGE_EDGE_DWELL_MILLIS = 550L

/** How much a card grows once its hold registered and before the finger lifts or drags (#118). */
private const val HOLD_CUE_SCALE = 0.04f

private const val EMPTY_HOME_HINT =
    "Your Home is empty.\nSearch for an app, contact, shortcut or setting, then press, hold and drag it up here."
private const val EMPTY_PAGE_HINT =
    "An empty page.\nDrag something here: rest it on the screen edge to bring it over. A page made by dragging past the last one goes away if you leave it empty."

/**
 * Hands a long-pressed search result over to the home page while it is dragged. The result's card
 * calls [start], [move] and [end] with window coordinates; the home page attaches its reorder state
 * and shows where the item will land. [keyOf] gives the key an item is stored under on the home page.
 */
@Stable
class HomeDragSource(
    private val keyOf: (HomeItem) -> String,
    private val canStart: (HomeItem) -> Boolean,
) {
    /** The item being dragged in, or null. While set, the home page is shown instead of the results. */
    var item by mutableStateOf<HomeItem?>(null)
        private set

    /**
     * True while [item] comes from another home page (carried over the screen edge) rather than from
     * search, so the screen stays on the home pages instead of showing the results under the drag.
     */
    var fromHome by mutableStateOf(false)
        private set

    /** Called after an item was dropped on the home page. */
    var onDropped: (HomeItem) -> Unit = {}

    /** The drag onto Home started from the menu (#92): close the menu that the long-press opened. */
    var onMenuInterrupted: (() -> Unit)? = null

    /**
     * True while [item] is a dock favorite dragged up from the dock. The dock draws it under the finger, so the
     * home page only shows where it would land.
     */
    var fromDock by mutableStateOf(false)
        private set

    /**
     * A dock favorite is being dragged (window coordinates). While the finger is over a Home cell it could
     * land in, the page shows that cell as the drop target; elsewhere the page shows nothing.
     */
    fun dockDragMoved(item: HomeItem, windowPoint: Offset) {
        if (!fromDock) {
            if (this.item != null) return
            this.item = item
            fromHome = true
            fromDock = true
        }
        lastPoint = windowPoint
        if (!dockDragOverHome()) {
            target?.let { state ->
                state.hideLifted = { false }
                state.beginExternal(keyOf(item), windowPoint)
                state.hideLifted = { fromDock }
            }
        }
        target?.moveExternal(windowPoint)
        if (!dockDragOverHome()) clearDockPreview()
    }

    /** True while the dragged dock favorite is over a Home cell it can land in. */
    fun dockDragOverHome(): Boolean {
        val state = target ?: return false
        return fromDock && state.isExternalDrag && !state.isDraggingOutside && state.landingSlot() != null
    }

    private fun clearDockPreview() {
        target?.let { if (it.isExternalDrag) it.endExternal(cancel = true) }
    }

    /**
     * The dock favorite was let go. True when it landed on Home (placed by the page's own free-placement
     * rules); otherwise the page is put back as it was.
     */
    fun dockDragEnded(cancel: Boolean): Boolean {
        if (!fromDock) return false
        val landed = dockDragOverHome() && !cancel
        // Landed: Home keeps the previewed cell. Otherwise the page goes back as it was.
        target?.let { if (it.isExternalDrag) it.endExternal(cancel = !landed) }
        target?.let { it.hideLifted = { false } }
        item = null
        fromHome = false
        fromDock = false
        return landed
    }

    /**
     * True while a drag that began on a page that has gone away (the drawer, #92) is carried onto Home: the
     * finger's moves and its release come from [move] and [endCarried], called by the screen around the pages.
     */
    var carried by mutableStateOf(false)
        private set

    /** A carried drag began: show Home. */
    var onCarryStart: () -> Unit = {}

    /** Starts a carried drag of [item] (see [carried]). False when it can't go on Home. */
    fun startCarried(item: HomeItem, windowPoint: Offset): Boolean {
        if (!start(item, windowPoint)) return false
        carried = true
        onCarryStart()
        return true
    }

    /** The finger of a carried drag lifted ([cancel] when the gesture was cut short). */
    fun endCarried(cancel: Boolean) {
        if (!carried) return
        carried = false
        end(cancel)
    }

    /** The dock as a drop target for Home items (Grid home); null when there is no dock to drop on. */
    var homeToDock: HomeToDockTarget? = null

    /**
     * The card of a Home item being dragged, to draw as an overlay at the top of the launcher, above Home, the
     * dock and the bar (which the card would otherwise be drawn behind). Null while no Home item is dragged.
     */
    var ghost by mutableStateOf<DragGhost?>(null)

    /** A Home item of its own is being dragged: Home is drawn above the dock so the card isn't hidden behind it. */
    var homeItemDragging by mutableStateOf(false)

    /** The bar's button as the remove target while an item is dragged (#99). */
    val trash = RemoveTarget()

    /** The page on screen is full and the item dragged in is new to it: letting go there can't add it. */
    var fullForNew = false

    /** Tells the user why a drop didn't happen. */
    var onToast: (String) -> Unit = {}

    /** The non-drag way in (the screen reader's Add to Home action on a result). */
    var onAdd: (HomeItem) -> Unit = {}

    fun addDirectly(item: HomeItem): Boolean {
        onAdd(item)
        return true
    }

    private var target: ReorderState<String>? = null
    private var lastPoint = Offset.Zero

    /** The key of [item] on the home page. */
    fun key(item: HomeItem): String = keyOf(item)

    /**
     * The home page on screen takes over: a drag in progress continues there. The page it leaves (when
     * the user is carried to the next page) puts its preview back as it was.
     */
    internal fun attach(state: ReorderState<String>) {
        val previous = target
        if (previous != null && previous !== state) previous.endExternal(cancel = true)
        target = state
        item?.let { state.beginExternal(keyOf(it), lastPoint) }
    }

    internal fun detach(state: ReorderState<String>) {
        if (target === state) {
            state.endExternal(cancel = true)
            target = null
        }
    }

    /** Starts dragging [item] with the finger at [windowPoint]. False when it can't go on the home page. */
    fun start(item: HomeItem, windowPoint: Offset): Boolean {
        if (this.item != null || !canStart(item)) return false
        this.item = item
        fromHome = false
        lastPoint = windowPoint
        target?.beginExternal(keyOf(item), windowPoint)
        return true
    }

    /**
     * Carries [item], lifted on a home page, on to another page: the page that comes on screen next
     * picks it up under the finger at [windowPoint]. The page it came from must already have let go of it.
     */
    fun startFromHome(item: HomeItem, windowPoint: Offset): Boolean {
        if (this.item != null) return false
        target?.let { if (it.isExternalDrag) it.endExternal(cancel = true) }
        target = null
        this.item = item
        fromHome = true
        lastPoint = windowPoint
        return true
    }

    fun move(windowPoint: Offset) {
        if (item == null) return
        lastPoint = windowPoint
        target?.moveExternal(windowPoint)
    }

    /** Lets go: the item lands where it was shown, unless [cancel] or it was over the cancel band. True when it landed. */
    fun end(cancel: Boolean): Boolean {
        val dragged = item ?: return false
        val state = target
        val landed = state != null && !cancel && state.isExternalDrag && !state.isDraggingOutside
        val onTrash = trash.over
        val full = fullForNew
        state?.endExternal(cancel)
        trash.over = false
        if (!landed && !cancel) {
            // A drop that couldn't happen says why (#99).
            when {
                onTrash -> onToast("${dragged.label} isn't on Home, so there's nothing to remove")
                full -> onToast("This page is full. Rest on a screen edge to take it to another page")
            }
        }
        item = null
        fromHome = false
        if (landed) onDropped(dragged)
        return landed
    }
}

/** The bar's round button while it is the remove target (#99): where it is on the window, and whether it shows. */
@Stable
class RemoveTarget {
    /** Its bounds in window coordinates, once it is laid out. */
    var bounds: androidx.compose.ui.geometry.Rect? = null

    /** A drag is on: the button is red with a trash can. */
    var active by mutableStateOf(false)

    /** The dragged item is over it. */
    var over by mutableStateOf(false)

    /** Whether [windowPoint] is on the button. */
    fun contains(windowPoint: Offset): Boolean = bounds?.contains(windowPoint) == true
}

/** A Home card being dragged, drawn as an overlay above everything. [bounds] is its slot on the window. */
class DragGhost(
    val item: HomeItem,
    val bounds: androidx.compose.ui.geometry.Rect,
    val offset: Offset,
    val shape: Shape,
    val iconSize: Dp,
    val labels: Boolean,
    val leftHanded: Boolean,
    val iconEpoch: Int,
    val actions: ResultActions,
    /** Name tag beside the icon on the right (2 columns, mirrored cell) (#96). */
    val iconOnRight: Boolean = false,
)

/** The overlay of a dragged Home card ([DragGhost]): the same card, lifted, following the finger. */
@Composable
fun DragGhostLayer(ghost: DragGhost?, rootWindowOffset: () -> Offset) {
    val g = ghost ?: return
    val density = LocalDensity.current
    val origin = g.bounds.topLeft + g.offset - rootWindowOffset()
    val icon by rememberRenderedIcon(g.item.iconKey, g.actions, g.iconEpoch)
    val fill = cardFill(icon)
    Box(
        Modifier
            .offset { IntOffset(origin.x.roundToInt(), origin.y.roundToInt()) }
            .size(with(density) { g.bounds.width.toDp() }, with(density) { g.bounds.height.toDp() })
            .graphicsLayer {
                scaleX = 1.08f
                scaleY = 1.08f
                shadowElevation = 14.dp.toPx()
                shape = g.shape
            }
            .padding(CardSpacing / 2)
            .clip(g.shape)
            .cardSurface(
                if (folderShowsMicroCards(g.item)) null else fill.fill,
                g.shape,
                if (folderShowsMicroCards(g.item)) null else fill.border,
            ),
    ) {
        HomeTile(g.item, g.actions, g.iconSize, g.iconEpoch, g.leftHanded, g.labels, g.iconOnRight)
    }
}

private class CoordsHolder {
    var coords: LayoutCoordinates? = null
}

/**
 * The gesture of a search result while the free-arranged home page is on: tap opens it, press and
 * hold opens its menu at the hold time (#92), and holding on and moving drags it onto the home page
 * through [source]. Before the hold time a slide is left to the
 * list, so the results still scroll. The press ripple and scale come from [interactionSource].
 */
internal fun Modifier.dragToHomeSource(
    item: HomeItem,
    source: HomeDragSource,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    /** The card's page goes away once the drag starts (the drawer): hand the drag over to be carried to Home. */
    carry: Boolean = false,
): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val holder = remember { CoordsHolder() }
    val currentItem by rememberUpdatedState(item)
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    // True from when the hold registers until the finger lifts or the drag starts: the card grows a little (#118).
    val holdCue = remember { mutableStateOf(false) }
    val cue by animateFloatAsState(if (holdCue.value) 1f else 0f, label = "holdCue")
    this
        .graphicsLayer {
            val s = 1f + HOLD_CUE_SCALE * cue
            scaleX = s
            scaleY = s
        }
        .onGloballyPositioned { holder.coords = it }
        .pointerInput(source) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val start = down.position
                val slop = viewConfiguration.touchSlop
                val press = PressInteraction.Press(start)
                interactionSource.tryEmit(press)
                var pressOpen = true
                var dragging = false
                var carried = false
                fun endPress(cancel: Boolean) {
                    if (!pressOpen) return
                    pressOpen = false
                    interactionSource.tryEmit(if (cancel) PressInteraction.Cancel(press) else PressInteraction.Release(press))
                }
                try {
                    // Until the hold time: a lift is a tap; sliding away belongs to the list's scrolling.
                    val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var result: Boolean? = null
                        while (result == null) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            result = when {
                                change == null || change.isConsumed -> false
                                !change.pressed -> true.also { change.consume() }
                                (change.position - start).getDistance() > slop -> false
                                else -> null
                            }
                        }
                        result
                    }
                    when (tapped) {
                        true -> { endPress(cancel = false); click(); return@awaitEachGesture }
                        false -> return@awaitEachGesture
                        null -> Unit
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    // Held long enough: the hold registers (haptic and a slightly bigger card); moving past the
                    // slop starts the drag onto Home; letting go without moving opens the menu (#92, #118).
                    val hold = HoldGesture()
                    hold.holdReached()
                    holdCue.value = true
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val window = { holder.coords?.takeIf { it.isAttached }?.localToWindow(change.position) }
                            if (!change.pressed) {
                                change.consume()
                                endPress(cancel = false)
                                val released = hold.released()
                                if (released == HoldGesture.Action.SHOW_MENU) longClick()
                                if (released == HoldGesture.Action.DROP && dragging) {
                                    dragging = false
                                    source.end(cancel = false)
                                }
                                break
                            }
                            when (hold.moved((change.position - start).getDistance() > slop)) {
                                HoldGesture.Action.START_DRAG -> {
                                    holdCue.value = false
                                    source.onMenuInterrupted?.invoke()
                                    val w = window()
                                    if (carry) {
                                        // The page switches to Home, which takes the finger's moves from here on.
                                        if (w != null && source.startCarried(currentItem, w)) {
                                            carried = true
                                            endPress(cancel = true)
                                        }
                                    } else if (w != null && source.start(currentItem, w)) {
                                        dragging = true
                                        endPress(cancel = true)
                                    }
                                }
                                HoldGesture.Action.DRAG_TO -> if (dragging) window()?.let { source.move(it) }
                                else -> Unit
                            }
                            if (dragging || carried) change.consume()
                        }
                    } finally {
                        holdCue.value = false
                    }
                } finally {
                    endPress(cancel = true)
                    // A gesture cut short (the pointer was lost, the card went away) cancels the drop.
                    if (dragging) source.end(cancel = true)
                }
            }
        }
        .semantics {
            role = Role.Button
            onClick { click(); true }
            onLongClick { longClick(); true }
            customActions = listOf(CustomAccessibilityAction("Add to Home") { source.addDirectly(currentItem) })
        }
}

/** What the home page needs from the screen around it. */
@Stable
class HomePageActions(
    /** A page's slots after a change: the page and the key in each slot on screen, slot 0 first, null when empty. */
    val onReorder: (page: Int, slots: List<String?>) -> Unit,
    val onRemove: (key: String, label: String) -> Unit,
    val onLongClick: (HomeItem) -> Unit,
    /** The grid on screen: how many slots it has, and how many columns. */
    val onCapacity: (capacity: Int, columns: Int) -> Unit,
    val onUndo: () -> Unit,
    val onDismissRemoval: (id: Long) -> Unit,
    /** An app was dropped onto a Home folder (#143): it goes into the folder (is tagged). */
    val onDropIntoFolder: (dragged: HomeItem, folder: FolderItem) -> Unit = { _, _ -> },
    /**
     * An app was dropped onto another app (#143): make a folder of both. [page] and [slot] are where the
     * drop landed (the target app's cell).
     */
    val onMergeIntoFolder: (dragged: HomeItem, onto: HomeItem, page: Int, slot: Int) -> Unit = { _, _, _, _ -> },
)

/**
 * The home page for [mode], drawn in the area above the dock (inside [contentPadding]). [history]
 * draws the classic history page (mode Off). New modes plug in here.
 */
@Composable
fun HomePageHost(
    mode: HomeMode,
    history: @Composable () -> Unit,
    freeArrange: @Composable () -> Unit,
    /** Minimal: given the history to show once it is asked for. */
    minimal: @Composable (history: @Composable () -> Unit) -> Unit,
) {
    when (mode) {
        HomeMode.History -> history()
        HomeMode.Grid -> freeArrange()
        HomeMode.Minimal -> minimal(history)
    }
}

/** The undo offer shown after something was taken off the home page. */
@Immutable
data class HomeUndo(val label: String, val id: Long)

/**
 * One page of the Grid home: a fixed columns x rows grid of slots ([items], slot by slot, null = empty),
 * slot 0 in the bottom corner on the thumb's side, drawn by the shared grid's free placement
 * ([SharedSlotGrid]). Tap opens, press and hold opens the menu, press, hold and drag moves: nothing else
 * moves while dragging; the slot it will land in is outlined (empty slots show faintly), and letting go
 * moves it there, or swaps it with what is there. Dropping on the band at the top or off the page
 * removes, with Undo. A search result dragged in lands in the empty slot nearest the finger.
 */
@Composable
fun FreeArrangeHome(
    items: List<HomeItem?>,
    actions: ResultActions,
    homeActions: HomePageActions,
    dragSource: HomeDragSource,
    iconSize: Dp,
    iconEpoch: Int,
    leftHanded: Boolean,
    contentPadding: PaddingValues,
    selectedKey: String?,
    modifier: Modifier = Modifier,
    /** The page's grid size (Settings > Grid size); null (Auto) fits as many columns as the screen allows. */
    fixedColumns: Int? = null,
    /** Name tags beside the icons (1 or 2 columns only, see [NameTags.visible]). */
    labels: Boolean = true,
    /** Which home page this is, of [pageCount]; only the page on screen ([isCurrent]) takes drags from search. */
    page: Int = HomeLayout.FIRST_PAGE,
    pageCount: Int = 1,
    isCurrent: Boolean = true,
    /** Moving things between pages and the page menu; null for a lone page without them. */
    pages: HomePagesControl? = null,
    /** The hint for an empty Home; false on an empty extra page while other pages have things. */
    homeEmpty: Boolean = items.all { it == null },
    /** Rows of the grid (Settings > Grid size); null (Auto) is as many as fit. More than fit are capped. */
    fixedRows: Int? = null,
    /** The widgets on this page (#139): the cells they cover take no item. */
    widgets: List<HomeWidget> = emptyList(),
    widgetActions: WidgetActions? = null,
    resizingWidget: Int? = null,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val top = contentPadding.calculateTopPadding()
        // Kept above the history drag pill, which sits just above the dock (#174).
        val bottom = contentPadding.calculateBottomPadding() + gridHomeBottomPillClearance()
        // Sized without the keyboard, which only stays up for a moment once a drag from search begins:
        // the grid must not shrink (and push items off) while it closes.
        val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        // No band at the top any more (#99): the bar's button is the remove target while dragging.
        val gridHeight = (maxHeight - top - (bottom - imeBottom).coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
        val columns = fixedColumns?.coerceAtLeast(1)
            ?: HomeGrid.columns(maxWidth.value, HomeGrid.minCellWidth(iconSize.value), HomeSideMargin.value)
        // Name tags sit beside the icon, so only at 1 or 2 columns (#96).
        val labels = NameTags.visible(labels, columns)
        // A chosen column count shrinks the icons when the cells get too narrow for them.
        // Colored cards inset each tile by half the card gap on every side, on top of the tile's own padding.
        val tileInset = HomeTileSidePadding + CardSpacing / 2
        val tileIcon = HomeGrid.iconSize(iconSize.value, maxWidth.value, columns, HomeSideMargin.value, tileInset.value).dp
        // The natural row height decides how many rows fit; the rows drawn then share the whole grid
        // height, so the grid always fills its area and no space is left below (or above) it.
        val naturalCellHeight = tileIcon + if (labels) 18.dp else 12.dp
        val fitRows = HomeGrid.rows(gridHeight.value, naturalCellHeight.value)
        // A chosen number of rows is used as chosen (#100), even when more rows than fit at the natural
        // size are picked; the rows share the grid height, and the icons shrink to fit a shorter row.
        // Auto is what fits.
        val rows = fixedRows?.coerceAtLeast(1) ?: fitRows.coerceAtLeast(1)
        val cellHeight = HomeGrid.stretchedCellHeight(gridHeight.value, rows).dp
        val rowIcon = minOf(tileIcon, (cellHeight - if (labels) 18.dp else 12.dp).coerceAtLeast(24.dp))
        val capacity = rows * columns
        LaunchedEffect(capacity, columns, isCurrent) { if (isCurrent) homeActions.onCapacity(capacity, columns) }
        // Free placement: every slot of the grid, null where it is empty. Slots past the grid aren't shown.
        val slots = remember(items, capacity) { List(capacity) { items.getOrNull(it) } }
        // Cells under a widget (#139): never a place for an item, and never empty.
        val widgetCells = remember(widgets, columns, rows, leftHanded) { WidgetLayout.mask(widgets.map { it.rect }, columns, rows, leftHanded) }
        var widgetDragging by remember { mutableStateOf(false) }
        val layerActions = remember(widgetActions) {
            widgetActions?.let { a ->
                WidgetActions(a.onMenu, a.onMove, a.onResize, a.onRemove, a.onEdge, a.onGrid, a.onResizeDone, onDragging = {
                    widgetDragging = it
                    a.onDragging(it)
                })
            }
        }
        val full = slots.indices.none { slots[it] == null && it !in widgetCells }

        val byKey = remember(slots) { slots.filterNotNull().associateBy { dragSource.key(it) } }
        // Every slot has a key; an empty one has a placeholder that is never an item.
        val keys = remember(slots, widgetCells) {
            slots.mapIndexed { i, item -> if (i in widgetCells) widgetCellKey(i) else item?.let(dragSource::key) ?: emptySlotKey(i) }
        }
        val incoming = dragSource.item
        val incomingKey = incoming?.let(dragSource::key)
        fun itemFor(key: String): HomeItem? = byKey[key] ?: incoming?.takeIf { key == incomingKey }

        val state = rememberReorderState(
            keys = keys,
            enabled = true,
            onReorder = { keys -> homeActions.onReorder(page, keys.map { k -> k.takeUnless { isEmptySlotKey(it) || isWidgetCellKey(it) } }) },
            onClick = { key -> byKey[key]?.let(actions.onClick) },
            onLongClick = { key -> byKey[key]?.let(homeActions.onLongClick) },
        )
        state.free = FreeHomeSlots
        state.onMenuInterrupted = dragSource.onMenuInterrupted
        val sidePx = with(density) { 24.dp.toPx() }
        val belowPx = with(density) { 40.dp.toPx() }
        state.allowSingle = true
        // Home folders (#143): an app let go over a folder goes into it; over another app, holding it over the
        // app's center arms a folder of both, while a quick drop or one on the edge swaps them.
        state.canDropOnto = { dragged, onto ->
            val a = itemFor(dragged)
            val b = byKey[onto]
            a is AppItem && (b is FolderItem || b is AppItem)
        }
        state.dropOntoNeedsDwell = { onto -> byKey[onto] is AppItem }
        state.onDropOnto = drop@{ dragged, onto ->
            val app = itemFor(dragged) as? AppItem ?: return@drop
            when (val target = byKey[onto]) {
                is FolderItem -> homeActions.onDropIntoFolder(app, target)
                is AppItem -> {
                    val slot = state.shownKeys.indexOf(onto).takeIf { it >= 0 } ?: return@drop
                    homeActions.onMergeIntoFolder(app, target, page, slot)
                }
                else -> Unit
            }
        }
        // A Home item's own card is drawn by the overlay on top of everything, so the original is hidden.
        state.hideLifted = { dragSource.fromDock || dragSource.ghost != null }
        // Down past the page is the dock (Grid home): a Home item dropped there moves to the dock, never removed.
        val dockTarget = dragSource.homeToDock
        state.otherTarget = if (dockTarget == null) null else { window, release, cancel ->
            val key = state.liftedKey
            val item = key?.let { byKey[it] }
            when {
                key == null || item == null || state.isExternalDrag -> false
                !release -> { dockTarget.moved(item.key, item, window); dockTarget.contains(window) }
                else -> dockTarget.release(item.key, item, window, cancel)
            }
        }
        state.onDropOutside = { key ->
            // Belt and braces: over the dock never removes.
            if (state.dragPoint?.let(state::toWindow)?.let { dockTarget?.contains(it) } != true) {
                homeActions.onRemove(key, byKey[key]?.label.orEmpty())
            }
        }
        // Over the bar's remove button (#99), or clearly off the page (past the sides): outside,
        // which removes a Home item and cancels one dragged in. Something new can't land on a full page:
        // anywhere is outside (the edge still carries it on).
        state.outsideTest = { p, size ->
            (full && state.isExternalDrag && state.liftedKey !in byKey) ||
                state.toWindow(p)?.let(dragSource.trash::contains) == true ||
                p.x < -sidePx || p.x > size.width + sidePx || p.y > size.height + belowPx
        }
        // Only the page on screen takes a drag from search (or one carried over from another page).
        DisposableEffect(state, dragSource, isCurrent) {
            if (isCurrent) dragSource.attach(state)
            onDispose { dragSource.detach(state) }
        }
        if (pages != null && isCurrent) {
            // Resting the dragged item on the left or right edge carries it to the page next door.
            val edgePx = with(density) { PageEdgeZone.toPx() }
            LaunchedEffect(state, pages, page) {
                snapshotFlow {
                    val point = state.dragPoint
                    val size = state.containerSize
                    when {
                        point == null || size == null -> 0
                        point.x < edgePx -> -1
                        point.x > size.width - edgePx -> 1
                        else -> 0
                    }
                }.distinctUntilChanged().collectLatest { side ->
                    if (side != 0) {
                        delay(PAGE_EDGE_DWELL_MILLIS)
                        pages.onEdge(page, side, state)
                    }
                }
            }
        }

        val dragging = state.liftedKey != null
        val external = state.isExternalDrag
        LaunchedEffect(dragging, isCurrent) { if (isCurrent) pages?.onDragging(dragging) }
        // The bar's button turns into the remove target while something is dragged on this page (#99).
        val overTrash = dragging && state.dragPoint?.let(state::toWindow)?.let(dragSource.trash::contains) == true
        val fullForNew = full && external && state.liftedKey !in byKey
        SideEffect {
            if (isCurrent) {
                dragSource.homeItemDragging = dragging && !external
                // A dragged widget drives the remove button itself (#139).
                if (!widgetDragging) {
                    dragSource.trash.active = dragging
                    dragSource.trash.over = overTrash
                }
                dragSource.fullForNew = fullForNew
            }
        }
        DisposableEffect(isCurrent) {
            onDispose {
                if (isCurrent) {
                    dragSource.trash.active = false
                    dragSource.homeItemDragging = false
                }
            }
        }

        Box(Modifier.fillMaxSize().padding(top = top, bottom = bottom)) {
            // A quiet outline of the page while something is dragged in from search: drop it here.
            if (external) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(start = HomeSideMargin / 2, end = HomeSideMargin / 2, top = 4.dp)
                        .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(28.dp)),
                )
            }
            val shownKeys = state.shownKeys
            // Colored cards next to each other read as one group: shared edges get the small radius.
            val occupied = shownKeys.take(capacity).map { !isEmptySlotKey(it) }
            val groups = remember(occupied, columns, leftHanded) { slotGridCorners(occupied, columns, leftHanded) }
            val target = state.targetSlot
        val liftedOwn = state.liftedKey?.takeIf { !external && isCurrent }?.let { k -> byKey[k]?.let { k to it } }
        if (liftedOwn != null) {
            val (liftedKey, liftedItem) = liftedOwn
            val liftedIndex = state.shownKeys.indexOf(liftedKey)
            val bounds = if (liftedIndex >= 0) state.slotBoundsInWindow(liftedIndex) else null
            val point = state.dragPoint
            val liftedShape = slotGridCorners(state.shownKeys.take(capacity).map { !isEmptySlotKey(it) }, columns, leftHanded).getOrElse(liftedIndex) { CardCorners.All }.toShape()
            SideEffect {
                dragSource.ghost = if (bounds == null || point == null) null else DragGhost(
                    item = liftedItem,
                    bounds = bounds,
                    offset = state.liftOffset(liftedKey, liftedIndex),
                    shape = liftedShape,
                    iconSize = tileIcon,
                    labels = labels,
                    leftHanded = leftHanded,
                    iconEpoch = iconEpoch,
                    actions = actions,
                    iconOnRight = NameTags.sideIconOnRight(columns, HomeGrid.cellOf(liftedIndex, columns, leftHanded).column, leftHanded),
                )
            }
        }
        DisposableEffect(liftedOwn != null) {
            onDispose { if (liftedOwn != null) dragSource.ghost = null }
        }
            SharedSlotGrid(
                count = shownKeys.size,
                columns = columns,
                maxRows = rows,
                leftHanded = leftHanded,
                cellHeight = cellHeight,
                sizing = SlotSizing.Equal(HomeSideMargin),
                modifier = Modifier
                    .fillMaxSize()
                    .reorderContainer(state)
                    .then(if (pages != null) Modifier.pageMenuOnEmptySpace(state) { pages.onPageMenu(page) } else Modifier),
                slotKey = { shownKeys[it] },
            ) { index ->
                val key = shownKeys[index]
                val item = itemFor(key)
                if (isWidgetCellKey(key)) {
                    // Drawn by the widget layer on top; the slot only reports its place, so a drag can tell it is taken.
                    Box(Modifier.fillMaxSize().onPlaced { state.reportSlot(index, it) })
                } else if (item == null) {
                    EmptySlot(state, index, showing = dragging, target = target == index)
                } else {
                    val tileShape = groups.getOrElse(index) { CardCorners.All }.toShape()
                    // The card fill and outline are drawn by the slot, which clips them to the grouped corners.
                    val tileIconState by rememberRenderedIcon(item.iconKey, actions, iconEpoch)
                    val tileFill = cardFill(tileIconState)
                    val moves = moveActions(state, key, index, columns, capacity, leftHanded, widgetCells) +
                        pageMoveActions(pages, key, item.label, page, pageCount, byKey.size) +
                        CustomAccessibilityAction("Remove from Home") {
                            homeActions.onRemove(key, item.label)
                            true
                        }
                    GridSlot(
                        shape = tileShape,
                        label = item.label,
                        modifier = Modifier.padding(CardSpacing / 2),
                        fill = if (folderShowsMicroCards(item)) null else tileFill.fill,
                        border = if (folderShowsMicroCards(item)) null else tileFill.border,
                        overlay = Modifier
                            .then(if (target == index && !state.isLifted(key)) Modifier.border(2.dp, Color.White, tileShape) else Modifier)
                            .then(if (state.folderPreviewSlot == index) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                            .selectedAccent(item.key == selectedKey, tileShape),
                        reorder = SlotReorder(state, key, index, moves),
                    ) {
                        HomeTile(item, actions, rowIcon, iconEpoch, leftHanded, labels, NameTags.sideIconOnRight(columns, HomeGrid.cellOf(index, columns, leftHanded).column, leftHanded))
                    }
                }
            }
            if (layerActions != null && widgets.isNotEmpty()) {
                WidgetLayer(
                    widgets = widgets,
                    columns = columns,
                    rows = rows,
                    sideMargin = HomeSideMargin,
                    resizing = resizingWidget,
                    actions = layerActions,
                    trash = dragSource.trash,
                    pages = pages != null,
                )
            } else if (widgetActions != null) {
                // Nothing placed yet: still tell the store the grid's size, so a new widget is sized in its cells.
                val grid = WidgetGrid(columns, rows, ((this@BoxWithConstraints.maxWidth - HomeSideMargin * 2) / columns).value, cellHeight.value)
                LaunchedEffect(grid) { widgetActions.onGrid(grid) }
            }
            if (byKey.isEmpty() && widgets.isEmpty() && !dragging) {
                if (homeEmpty) {
                    EmptyHome(Modifier.align(Alignment.BottomCenter))
                } else if (isCurrent) {
                    EmptyHome(Modifier.align(Alignment.BottomCenter), EMPTY_PAGE_HINT)
                }
            }
        }
    }
}

/** The screen reader's Move actions for the slot at [index], named by where it goes on screen. */
private fun moveActions(
    state: ReorderState<String>,
    key: String,
    index: Int,
    columns: Int,
    count: Int,
    leftHanded: Boolean,
    blocked: Set<Int> = emptySet(),
): List<CustomAccessibilityAction> = ScreenMoves.forSlot(index, columns, count, leftHanded).filter { it.target !in blocked }.map { move ->
    CustomAccessibilityAction(move.label) { state.moveBy(key, move.target - index) }
}

/** The screen reader's way to move an item between pages without dragging. */
private fun pageMoveActions(
    pages: HomePagesControl?,
    key: String,
    label: String,
    page: Int,
    pageCount: Int,
    itemsOnPage: Int,
): List<CustomAccessibilityAction> {
    if (pages == null) return emptyList()
    return ScreenMoves.pageMoves(page, pageCount, itemsOnPage).map { label ->
        val to = if (label == "Move to previous page") page - 1 else page + 1
        CustomAccessibilityAction(label) { pages.onMoveToPage(key, label, to); true }
    }
}

/**
 * Press and hold on an empty part of the History home's own list, or of Minimal's hidden home, where nothing is
 * under the finger (the down reached this container unconsumed) and the finger is kept still, calls [onMenu]:
 * the Home menu (#145). Nothing is consumed, so the list still scrolls and cards keep their own gestures.
 */
internal fun Modifier.homeMenuOnEmptySpace(onMenu: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val menu by rememberUpdatedState(onMenu)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = true)
            val slop = viewConfiguration.touchSlop
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed || (change.position - down.position).getDistance() > slop) break
                }
                true
            }
            if (ended == null) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menu()
            }
        }
    }
}

/**
 * Press and hold on an empty part of a home page (no item under the finger, the finger kept still)
 * calls [onMenu]: the page menu. Nothing is consumed, so the pager still swipes and items still drag.
 */
private fun Modifier.pageMenuOnEmptySpace(state: ReorderState<String>, onMenu: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val menu by rememberUpdatedState(onMenu)
    pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (state.keyAt(down.position) != null || state.liftedKey != null) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || change.isConsumed || (change.position - down.position).getDistance() > slop) break
                }
                true
            }
            if (ended == null) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menu()
            }
        }
    }
}

/**
 * One item on the home page: its icon, with its name tag beside it at 1 or 2 columns ([iconOnRight]: the
 * icon on the right, the name on the left). The tile is a filled card, like every other screen; the card
 * background choice picks the fill.
 */
@Composable
private fun HomeTile(item: HomeItem, actions: ResultActions, iconSize: Dp, iconEpoch: Int, leftHanded: Boolean, labels: Boolean, iconOnRight: Boolean) {
    val icon by rememberRenderedIcon(item.iconKey, actions, iconEpoch)
    val fill = cardFill(icon)
    val card = fill.fill
    if (item is FolderItem && folderShowsMicroCards(item)) {
        // A folder card is its micro cards (#154): they fill the whole slot, and the name tag, when shown,
        // sits over them on the side where a card's name tag goes.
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
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = if (iconOnRight) TextAlign.Start else TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }
    if (item is FolderItem && !labels) {
        // An empty folder on an icon-only tile: the glyph fills the tile.
        FolderMicroCardsView(item, actions, iconEpoch, Modifier.padding(6.dp))
        return
    }
    if (!labels) {
        // Without name tags the slot still gives the screen reader the name.
        Box(
            Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            ItemIcon(item, icon, iconSize, badgeAtStart = !leftHanded, actions, iconEpoch)
        }
        return
    }
    Row(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label: @Composable () -> Unit = {
            Text(
                text = item.label,
                modifier = Modifier.weight(1f),
                color = if (card != null) fill.label else Color.White,
                style = if (card != null && !fill.labelShadow) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelMedium.copy(shadow = LabelShadow),
                textAlign = if (iconOnRight) TextAlign.End else TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (iconOnRight) {
            label()
            Spacer(Modifier.width(8.dp))
            ItemIcon(item, icon, iconSize, badgeAtStart = true, actions, iconEpoch)
        } else {
            ItemIcon(item, icon, iconSize, badgeAtStart = false, actions, iconEpoch)
            Spacer(Modifier.width(8.dp))
            label()
        }
    }
}

/** A quiet hint while the home page is empty: how to put things on it. Nothing more than this. */
@Composable
private fun EmptyHome(modifier: Modifier, text: String = EMPTY_HOME_HINT) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 24.dp),
        color = Color.White.copy(alpha = 0.6f),
        style = MaterialTheme.typography.bodyMedium.copy(shadow = LabelShadow),
        textAlign = TextAlign.Center,
    )
}

/** "Removed X · Undo", for a few seconds after something left the home page. */
@Composable
internal fun UndoBar(undo: HomeUndo, onUndo: () -> Unit, onTimeout: () -> Unit, modifier: Modifier) {
    val palette = LocalSurface.current
    val timeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(undo.id) {
        delay(UNDO_MILLIS)
        timeout()
    }
    Row(
        modifier
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(20.dp))
            .cardSurface(palette.fill, RoundedCornerShape(20.dp), palette.border)
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Removed ${undo.label}",
            color = palette.content,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Undo",
            color = rememberAccentColor(),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onUndo)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

/** The placeholder key of empty slot [index] of a home grid; never a real key (those don't start with a NUL). */
private fun emptySlotKey(index: Int): String = "\u0000slot:$index"

private fun isEmptySlotKey(key: String): Boolean = key.startsWith('\u0000')

private var emptySlotCounter = 0

/** The empty slots of the Grid home, for [ReorderState.free]. */
private val FreeHomeSlots = FreeSlots<String>(isEmpty = ::isEmptySlotKey, newEmpty = { "\u0000gap:" + emptySlotCounter++ }, isBlocked = ::isWidgetCellKey)

/** The key of a cell a widget covers (#139): not an item and not empty, so nothing lands there. */
private fun widgetCellKey(index: Int): String = "\u0001widget:$index"

private fun isWidgetCellKey(key: String): Boolean = key.startsWith('\u0001')

/**
 * Extra room kept under the Grid home grid so the bottom row of cards (and widgets) clears the history drag
 * pill (#174). The pill's top is [HistoryHandleTop] above the grid's usual bottom edge, and cards and widgets
 * are inset by half a card gap inside their cells, so this lifts the grid until the visible bottom edge of the
 * bottom row sits one card gap ([CardSpacing]) above the pill. The rows share the shorter grid, so every column
 * count, Auto or chosen rows, gets the same clearance.
 *
 * [historyPillAboveGrid] is true while the separate pill is drawn above the dock, as it is now. Once the pill
 * moves into the indicator strip below the dock (#167), pass false: the clearance becomes 0 and the grid keeps
 * its usual bottom edge.
 */
internal fun gridHomeBottomPillClearance(historyPillAboveGrid: Boolean = true): Dp =
    if (historyPillAboveGrid) HistoryHandleTop + CardSpacing - CardSpacing / 2 else 0.dp

/**
 * The row height of one Grid home page in an area of [maxWidth] x [maxHeight] with [contentPadding], worked out
 * as [FreeArrangeHome] does it, so the Undo offer drawn outside the pages sits above the bottom row (#148).
 * The result is measured from the grid's bottom edge, which is [gridHomeBottomPillClearance] above
 * [contentPadding]'s bottom, so callers add that clearance too.
 */
@Composable
internal fun gridHomeCellHeight(
    maxWidth: Dp,
    maxHeight: Dp,
    contentPadding: PaddingValues,
    iconSize: Dp,
    fixedColumns: Int?,
    fixedRows: Int?,
    labels: Boolean,
): Dp {
    val top = contentPadding.calculateTopPadding()
    val bottom = contentPadding.calculateBottomPadding() + gridHomeBottomPillClearance()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val gridHeight = (maxHeight - top - (bottom - imeBottom).coerceAtLeast(0.dp)).coerceAtLeast(0.dp)
    val columns = fixedColumns?.coerceAtLeast(1)
        ?: HomeGrid.columns(maxWidth.value, HomeGrid.minCellWidth(iconSize.value), HomeSideMargin.value)
    val shownLabels = NameTags.visible(labels, columns)
    val tileInset = HomeTileSidePadding + CardSpacing / 2
    val tileIcon = HomeGrid.iconSize(iconSize.value, maxWidth.value, columns, HomeSideMargin.value, tileInset.value).dp
    val naturalCellHeight = tileIcon + if (shownLabels) 18.dp else 12.dp
    val fitRows = HomeGrid.rows(gridHeight.value, naturalCellHeight.value)
    val rows = fixedRows?.coerceAtLeast(1) ?: fitRows.coerceAtLeast(1)
    return HomeGrid.stretchedCellHeight(gridHeight.value, rows).dp
}
