package com.psyberition.arcessa.ui
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import com.psyberition.arcessa.data.SlotMetrics
import com.psyberition.arcessa.data.SlotPlacement
import com.psyberition.arcessa.data.DockScroll
import kotlin.math.roundToInt
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.scrollableArea
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.GridPlacement
import com.psyberition.arcessa.data.HandOrder
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.psyberition.arcessa.data.ScreenSpec

/**
 * The launcher's shared grid. Every screen renders through it, by its [ScreenSpec] (see
 * [com.psyberition.arcessa.data.ScreenSpecs]):
 * - [GridPlacement.Packed] screens (history and the History home, search results, the app drawer,
 *   hidden apps and settings) use [SharedGrid] below;
 * - [GridPlacement.Free] screens (the Grid home) use [SharedSlotGrid], a fixed columns x rows grid of
 *   slots where every item keeps its slot and slots may be empty.
 * Both place items only through [HandOrder] (bottom row first, from the thumb corner).
 *
 * Packed placement: a scrolling grid that fills from the bottom row up, starting in the thumb's corner (the
 * rule lives in [HandOrder]). Right-handed, in order the layout is:
 * ```
 * 4 3
 * 2 1
 * ```
 * and left-handed it is its mirror image:
 * ```
 * 3 4
 * 1 2
 * ```
 * Item 1 sits in the bottom corner nearest the thumb, item 2 beside it, item 3 above item 1, and so
 * on upward. With two columns a trailing odd item takes the whole top row; with three or more a
 * partly filled top row keeps each card in its column, so a lone last card sits above
 * item 1, in the thumb's column.
 *
 * Implemented as a reversed [LazyColumn] of rows (first row anchored at the bottom, initial scroll
 * at the bottom). Each row is two equal-width cells; every card has the same fixed height
 * (see [cardHeight]), so rows are always even.
 *
 * Items for which [fullSpan] is true take a whole row (headers). They end the row being filled, so
 * a lone item before one sits in the thumb's column.
 *
 * [columns] is the grid size (Settings, on its own grid size card). One column puts every card on its own
 * full-width row; two is the classic grid above; three or more tile the single-column look: each
 * row holds [columns] equal cells filled by the same [HandOrder] rule, with every card's icon on the
 * thumb's side, as in one column. See [gridRows].
 *
 * [itemContent] gets whether the item is in the right column, so cards can mirror: the outer-icon
 * rule is that left-column cards put the icon on the left and right-column cards on the right,
 * whichever hand is the thumb's.
 * It also gets the [CardCorners] of its card, worked out from its neighbours (see [gridCorners]):
 * only the outer corners of a block of cards are large. Headers split the cards into blocks.
 * It should fill the width it is given and set its own fixed height.
 */
@Composable
fun <T : Any> SharedGrid(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    state: LazyListState = rememberLazyListState(),
    fullSpan: (T) -> Boolean = { false },
    columns: Int = 2,
    /** Items that stay one cell wide when they are the lone card of a two-column row, instead of taking the whole row (#178). */
    singleCell: (T) -> Boolean = { false },
    userScrollEnabled: Boolean = true,
    /** Settings (#120): show the platform overscroll stretch even when every row fits on screen. */
    alwaysOverscroll: Boolean = false,
    animateRows: Boolean = false,
    arriveOnOpen: Boolean = false,
    itemContent: @Composable (item: T, iconOnRight: Boolean, corners: CardCorners) -> Unit,
) {
    val rows = remember(items, fullSpan, columns, singleCell) { gridRows(items, fullSpan, columns, singleCell) }
    // Full-width cards (single column, lone cards) follow the handedness; paired cards keep the
    // outer-icon rule.
    val fullWidthIconOnRight = LocalHandedness.current.fullWidthIconOnRight
    val leftHanded = LocalHandedness.current == Handedness.Left
    val motionOn = animationsEnabled
    // Rows composed right after the page opens arrive with a short stagger; ones scrolled into view later don't.
    var opening by remember { mutableStateOf(arriveOnOpen) }
    LaunchedEffect(arriveOnOpen) {
        if (arriveOnOpen) {
            delay(Motion.ENTER_WINDOW_MILLIS)
            opening = false
        }
    }
    // #120: Compose only feeds its overscroll effect while the list can scroll either way, so a list
    // whose rows all fit never stretches. For settings the list's own scrolling is handed to an outer
    // scrollable area (same reverse direction, same platform overscroll effect) whose state forwards
    // every delta to the list but always reports that it can scroll, so the stretch runs at both ends.
    val overscrollModifier = if (alwaysOverscroll) {
        val overscrollState = remember(state) { AlwaysOverscrollState(state) }
        Modifier.scrollableArea(
            state = overscrollState,
            orientation = Orientation.Vertical,
            enabled = userScrollEnabled,
            reverseScrolling = true,
        )
    } else Modifier
    LazyColumn(
        modifier = modifier.then(overscrollModifier).fillMaxSize(),
        state = state,
        userScrollEnabled = userScrollEnabled && !alwaysOverscroll,
        reverseLayout = true,
        contentPadding = PaddingValues(
            start = CardHorizontalMargin,
            end = CardHorizontalMargin,
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
        ),
        // The default for a reversed list, with spacing: a short list (search results) hugs the
        // search pill instead of sitting at the top of the screen.
        verticalArrangement = Arrangement.spacedBy(CardSpacing, Alignment.Bottom),
    ) {
        items(
            count = rows.size,
            key = { rows[it].key(key) },
            contentType = { rows[it].type },
        ) { index ->
            // Corners follow the neighbours, so they change as soon as the rows do (search, history).
            val corners = gridCorners(rows, index)
            // Position changes (search, history) glide with minimal movement instead of jumping.
            val rowModifier = (
                if (animateRows && motionOn) {
                    Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = Motion.Place)
                } else Modifier
                ).arrive(index, play = remember { opening })
            when (val row = rows[index]) {
                is GridRow.Full<T> -> Box(rowModifier.fillMaxWidth()) { itemContent(row.item, false, CardCorners.All) }
                is GridRow.Single<T> -> Box(rowModifier.fillMaxWidth()) { itemContent(row.item, fullWidthIconOnRight, corners.right) }
                is GridRow.Pair<T> -> Row(
                    modifier = rowModifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CardSpacing),
                ) {
                    for (cell in pairCells(row, corners, leftHanded)) {
                        Box(Modifier.weight(1f)) {
                            cell?.let { itemContent(it.item, it.iconOnRight, it.corners) }
                        }
                    }
                }
                is GridRow.Tiles<T> -> Row(
                    modifier = rowModifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CardSpacing),
                ) {
                    for (cell in tileCells(row, tileCorners(rows, index), columns, leftHanded)) {
                        Box(Modifier.weight(1f)) {
                            cell?.let { itemContent(it.item, it.iconOnRight, it.corners) }
                        }
                    }
                }
            }
        }
    }
}

/** Forwards scrolling to [list] but always reports it can scroll, so overscroll is always dispatched. */
private class AlwaysOverscrollState(private val list: LazyListState) : ScrollableState {
    override suspend fun scroll(scrollPriority: MutatePriority, block: suspend ScrollScope.() -> Unit) =
        list.scroll(scrollPriority, block)

    override fun dispatchRawDelta(delta: Float): Float = list.dispatchRawDelta(delta)

    override val isScrollInProgress: Boolean
        get() = list.isScrollInProgress

    override val lastScrolledForward: Boolean
        get() = list.lastScrolledForward

    override val lastScrolledBackward: Boolean
        get() = list.lastScrolledBackward
}

/** A row of the list: one full-width item, or a right item with an optional left neighbour. */
@Immutable
internal sealed interface GridRow<out T> {
    val type: String
    fun key(itemKey: (T) -> Any): Any

    data class Full<T>(val item: T) : GridRow<T> {
        override val type get() = "full"
        override fun key(itemKey: (T) -> Any): Any = itemKey(item)
    }

    /** The only card of its row, full width (one column, or a lone card in two-column mode). */
    data class Single<T>(val item: T) : GridRow<T> {
        override val type get() = "single"
        override fun key(itemKey: (T) -> Any): Any = itemKey(item)
    }

    /** Two cards of one row in logical order: [first] is the one nearer the thumb, [second] its neighbour. */
    data class Pair<T>(val first: T, val second: T?) : GridRow<T> {
        override val type get() = "pair"
        override fun key(itemKey: (T) -> Any): Any = itemKey(first)
    }

    /**
     * Up to a grid's column count of cards of one row (three or more columns), in logical order:
     * the first is in the thumb's column. A partly filled row keeps each card in its column.
     */
    data class Tiles<T>(val items: List<T>) : GridRow<T> {
        override val type get() = "tiles"
        override fun key(itemKey: (T) -> Any): Any = itemKey(items.first())
    }
}

/** One drawn card of a pair row: the item, its corners and whether its icon is on the right edge. */
@Immutable
internal data class PairCell<T>(val item: T, val corners: CardCorners, val iconOnRight: Boolean)

/**
 * The two columns of a pair row as drawn, left column first. The order comes from [HandOrder]:
 * the first item is in the thumb's column (right for right-handed, left for left-handed). Corners
 * come from [gridCorners] for a right-handed layout and are mirrored for a left-handed one; icons
 * stay on the outer edges. A column is null when the row has no card for it.
 */
internal fun <T : Any> pairCells(row: GridRow.Pair<T>, corners: RowCorners, leftHanded: Boolean): List<PairCell<T>?> {
    fun side(c: CardCorners) = if (leftHanded) c.mirrored() else c
    val first = PairCell(row.first, side(corners.right), iconOnRight = !leftHanded)
    val second = row.second?.let { PairCell(it, side(corners.left ?: CardCorners.All), iconOnRight = leftHanded) }
    return HandOrder.arrange(listOf(first, second), leftHanded)
}

/**
 * The [columns] cells of a tile row as drawn, left column first, null where the row has no card.
 * Each card goes where [HandOrder] puts it in a one-row grid, so the first is in the thumb's column
 * and a partly filled row keeps its cards on the thumb's side. [corners] are in logical order for a
 * right-handed layout (see [tileCorners]) and are mirrored for a left-handed one. Like a
 * single-column card, every icon is on the thumb's side.
 */
internal fun <T : Any> tileCells(
    row: GridRow.Tiles<T>,
    corners: List<CardCorners>,
    columns: Int,
    leftHanded: Boolean,
): List<PairCell<T>?> {
    val cols = columns.coerceAtLeast(row.items.size).coerceAtLeast(1)
    val cells = arrayOfNulls<PairCell<T>>(cols)
    row.items.forEachIndexed { i, item ->
        val c = corners.getOrElse(i) { CardCorners.All }
        val column = HandOrder.slotOf(i, cols, cols, leftHanded)
        cells[column] = PairCell(item, if (leftHanded) c.mirrored() else c, iconOnRight = !leftHanded)
    }
    return cells.toList()
}

/**
 * The one row-chunking helper for the card grids, shared by every list that uses [SharedGrid]
 * (history, search results, the app drawer and settings), and usable for a top-down list too.
 *
 * Items fill rows of [columns] in order: with two, items 1 and 2 share a row (1 in the thumb's
 * column, 2 beside it), 3 and 4 the next, and so on; with three or more each row is a
 * [GridRow.Tiles]. A row left partly filled (the leftover last items, which are the top row of a
 * bottom-up list and the last row of a top-down one, or the cards just before a full-width item
 * ([fullSpan], e.g. a section header)) is drawn differently by grid size. With two columns a lone
 * card takes the whole row (a [GridRow.Single]), as it always has. With three or more columns each
 * card keeps its column: a lone card stays in the thumb's column instead of stretching across the row.
 *
 * With one column every card gets its own full-width row ([GridRow.Single]); full-width items stay as they are.
 */
internal fun <T : Any> gridRows(
    items: List<T>,
    fullSpan: (T) -> Boolean = { false },
    columns: Int = 2,
    singleCell: (T) -> Boolean = { false },
): List<GridRow<T>> {
    val cols = columns.coerceAtLeast(1)
    val rows = ArrayList<GridRow<T>>(items.size / cols + 2)
    val pending = ArrayList<T>(cols)
    fun flush() {
        if (pending.isEmpty()) return
        rows += when {
            cols == 2 && pending.size == 1 && singleCell(pending[0]) -> GridRow.Pair(pending[0], null)
            cols == 2 && pending.size == 1 -> GridRow.Single(pending[0])
            cols == 2 -> GridRow.Pair(pending[0], pending[1])
            else -> GridRow.Tiles(pending.toList())
        }
        pending.clear()
    }
    for (item in items) {
        when {
            fullSpan(item) -> {
                flush()
                rows += GridRow.Full(item)
            }
            cols == 1 -> rows += GridRow.Single(item)
            else -> {
                pending += item
                if (pending.size == cols) flush()
            }
        }
    }
    flush()
    return rows
}

/**
 * The rows as they appear on screen from top to bottom, for either fill direction: a bottom-up
 * list shows the last row of [gridRows] at the top, a top-down list shows the rows in order.
 */
internal fun <T : Any> visualRowsTopToBottom(rows: List<GridRow<T>>, bottomUp: Boolean): List<GridRow<T>> =
    if (bottomUp) rows.asReversed() else rows

/** How the cells of one row of a slot grid are sized across the width (see [SlotMetrics]). */
internal sealed interface SlotSizing {
    /** Equal cells, [sideMargin] in from the edges and [gap] apart: the Grid home's tiles and the colored dock cards. */
    data class Equal(val sideMargin: Dp, val gap: Dp = 0.dp) : SlotSizing

    /** Cells [itemWidth] wide spread edge to edge: the icon-only dock. */
    data class Spread(val itemWidth: Dp, val sideMargin: Dp) : SlotSizing

    /** Cells [cellWidth] wide with [gap] between: a row wider than the screen, which scrolls. */
    data class Fixed(val cellWidth: Dp, val gap: Dp, val sideMargin: Dp) : SlotSizing
}

private fun Density.spanOf(sizing: SlotSizing, column: Int, columns: Int, width: Int, leftHanded: Boolean): SlotMetrics.Span = when (sizing) {
    is SlotSizing.Equal -> SlotMetrics.equal(column, columns, width.toFloat(), sizing.sideMargin.toPx(), sizing.gap.toPx())
    is SlotSizing.Spread -> SlotMetrics.spread(column, columns, width.toFloat(), sizing.sideMargin.toPx(), sizing.itemWidth.toPx(), leftHanded)
    is SlotSizing.Fixed -> SlotMetrics.fixed(column, sizing.cellWidth.toPx(), sizing.gap.toPx(), sizing.sideMargin.toPx())
}

/**
 * The slot layout of the shared grid, for every screen that draws a fixed grid of slots: the Grid home,
 * the dock (every row of it) and the search apps bar. Logical item i, drawn by [slot], goes where
 * [SlotPlacement.place] puts it, which goes through [HandOrder]: the bottom row first, from the thumb
 * corner. Cells are [cellHeight] tall, sized across the width by [sizing] and [rowGap] apart; a
 * [wrapHeight] grid is only as tall as its rows, otherwise it fills its height and sits at the bottom.
 *
 * With [scrollOverflow], more items than [columns] x [maxRows] make the top row one row that takes all
 * the rest and scrolls sideways (sized by it), opening at the thumb's end; the rows below stay full.
 * Children are keyed by [slotKey] so a reorder moves the same slot instead of reusing positions.
 */
@Composable
internal fun SharedSlotGrid(
    count: Int,
    columns: Int,
    maxRows: Int,
    leftHanded: Boolean,
    cellHeight: Dp,
    sizing: SlotSizing,
    modifier: Modifier = Modifier,
    rowGap: Dp = 0.dp,
    wrapHeight: Boolean = false,
    scrollOverflow: SlotSizing.Fixed? = null,
    /**
     * Dynamic dock (#74): when set, each row is sized on its own ([SlotPlacement.placeDynamic]) at this many
     * items a row, and every row fills the full width. Null (every other screen) keeps the shared columns.
     */
    dynamicRowCapacity: Int? = null,
    /**
     * Dynamic dock during a drag (#87): the slot count the rows are sized by, instead of [count], so the rows
     * keep the sizes they had before pickup while the slots change. Null sizes them by [count].
     */
    dynamicSizingCount: Int? = null,
    slotKey: (Int) -> Any = { it },
    /**
     * With [wrapHeight], the rows the grid is as tall as; null is every row its slots take. Fewer rows makes
     * the grid shorter, and the slots of the rows above are placed above it, outside its bounds.
     */
    heightRows: Int? = null,
    slot: @Composable (index: Int) -> Unit,
) {
    val cols = columns.coerceAtLeast(1)
    val max = maxRows.coerceAtLeast(1)
    val dynamic = dynamicRowCapacity
    val scrolls = dynamic == null && scrollOverflow != null && SlotPlacement.overflows(count, cols, max)
    val below = if (scrolls) cols * (max - 1) else count
    // The count the Dynamic rows are sized by: [count], or the count before pickup while a drag holds it (#87).
    val sizedBy = dynamicSizingCount ?: count
    val allRows = if (dynamic != null) SlotPlacement.dynamicRows(sizedBy, dynamic) else SlotPlacement.usedRows(count, cols, max)
    val used = if (!wrapHeight) 0 else heightRows?.coerceIn(1, max) ?: allRows
    Layout(
        content = {
            for (i in 0 until below) key(slotKey(i)) { slot(i) }
            if (scrolls && scrollOverflow != null) {
                ScrollingSlotRow(leftHanded, cellHeight, scrollOverflow) {
                    for (i in below until count) key(slotKey(i)) { slot(i) }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val cellH = cellHeight.roundToPx()
        val gap = rowGap.roundToPx()
        val height = if (wrapHeight) used * cellH + (used - 1).coerceAtLeast(0) * gap else constraints.maxHeight
        val rowOf = IntArray(measurables.size)
        val placeables = measurables.mapIndexed { i, measurable ->
            if (i < below) {
                val pos = if (dynamic != null) {
                    SlotPlacement.placeDynamic(i, sizedBy, dynamic, leftHanded)
                } else {
                    SlotPlacement.place(i, count, cols, max, leftHanded, scrollOverflow != null)
                }
                rowOf[i] = pos.row
                val span = spanOf(sizing, pos.column, if (dynamic != null) pos.rowColumns else cols, width, leftHanded)
                val left = span.left.roundToInt()
                val right = (span.left + span.width).roundToInt()
                val placeable = measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), cellH))
                Triple(placeable, left, pos.row)
            } else {
                // The scrolling row takes the whole top row.
                Triple(measurable.measure(Constraints.fixed(width, cellH)), 0, max - 1)
            }
        }
        layout(width, height) {
            for ((placeable, left, row) in placeables) {
                placeable.place(left, height - (row + 1) * cellH - row * gap)
            }
        }
    }
}

/**
 * The scrolling top row of a [SharedSlotGrid]: its slots in one row of [sizing] cells, placed by the same
 * [SlotPlacement] (a single row of every item, thumb corner first), inside a horizontal scroll that opens
 * at the thumb's end, where the first item is, and follows that end while the content changes. Once the
 * user has dragged it, it stays where they left it.
 */
@Composable
private fun ScrollingSlotRow(leftHanded: Boolean, cellHeight: Dp, sizing: SlotSizing.Fixed, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val openAtEnd = !leftHanded
    var userScrolled by remember(openAtEnd) { mutableStateOf(false) }
    LaunchedEffect(scroll, openAtEnd) {
        scroll.interactionSource.interactions.collect { if (it is DragInteraction.Start) userScrolled = true }
    }
    LaunchedEffect(scroll.maxValue, openAtEnd, userScrolled) {
        if (DockScroll.snapsToThumbEnd(true, openAtEnd, userScrolled)) scroll.scrollTo(scroll.maxValue)
    }
    Box(Modifier.fillMaxWidth().horizontalScroll(scroll)) {
        Layout(content = content) { measurables, _ ->
            val n = measurables.size
            val cellH = cellHeight.roundToPx()
            val width = SlotMetrics.fixedWidth(n, sizing.cellWidth.toPx(), sizing.gap.toPx(), sizing.sideMargin.toPx()).roundToInt()
            val placed = measurables.mapIndexed { i, measurable ->
                val pos = SlotPlacement.place(i, n, n, 1, leftHanded, scrollOverflow = false)
                val span = spanOf(sizing, pos.column, n, width, leftHanded)
                val left = span.left.roundToInt()
                val right = (span.left + span.width).roundToInt()
                measurable.measure(Constraints.fixed((right - left).coerceAtLeast(0), cellH)) to left
            }
            layout(width, cellH) { placed.forEach { (placeable, left) -> placeable.place(left, 0) } }
        }
    }
}

/** What a slot needs to be dragged and moved by the reorder state: its key, its slot number and its Move actions. */
internal class SlotReorder(
    val state: ReorderState<String>,
    val key: String,
    val index: Int,
    val moveActions: List<CustomAccessibilityAction>,
)

/**
 * The one slot composable of the shared grid: a card of [shape] holding [content], drawn the same on
 * every screen. With [reorder] it is a [ReorderSlot] (taps, long-presses and drags are handled by the
 * grid's container); without, it is a plain button that calls [onClick] and [onLongClick]. [fill] is the
 * card's colour (Colored cards) and [overlay] draws on top of it (an outline, a selection accent).
 * [label] is what the screen reader hears, with the Move actions of [reorder].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GridSlot(
    shape: Shape,
    label: String,
    modifier: Modifier = Modifier,
    fill: Color? = null,
    overlay: Modifier = Modifier,
    /** The card's outline (the Transparent surface style's faint border), or null for none. */
    border: Color? = null,
    reorder: SlotReorder? = null,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val look = modifier
        .clip(shape)
        .cardSurface(fill, shape, border)
        .then(overlay)
    if (reorder != null) {
        ReorderSlot(
            state = reorder.state,
            key = reorder.key,
            index = reorder.index,
            shape = shape,
            label = label,
            modifier = look,
            moveActions = reorder.moveActions,
            content = content,
        )
        return
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = look
            .semantics { contentDescription = label }
            .indication(interaction, LocalIndication.current)
            .holdThenMenuOnRelease(interactionSource = interaction, onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * An empty slot of a free grid: nothing at rest; while something is dragged ([showing]) a faint outline,
 * and a bright one with a light fill where it will land ([target]). It reports its place, so a drag can
 * aim at it.
 */
@Composable
internal fun <K : Any> EmptySlot(state: ReorderState<K>, index: Int, showing: Boolean, target: Boolean) {
    val level by animateFloatAsState(
        when {
            target -> 1f
            showing -> 0.35f
            else -> 0f
        },
        label = "emptySlot",
    )
    val shape = RoundedCornerShape(CardInnerCornerRadius * 2)
    Box(
        Modifier
            .onPlaced { state.reportSlot(index, it) }
            .fillMaxSize()
            .padding(6.dp)
            .graphicsLayer { alpha = level }
            .then(if (target) Modifier.background(Color.White.copy(alpha = 0.16f), shape) else Modifier)
            .border(1.5.dp, Color.White.copy(alpha = 0.7f), shape),
    )
}
