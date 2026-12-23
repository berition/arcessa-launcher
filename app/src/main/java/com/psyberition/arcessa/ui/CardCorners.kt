package com.psyberition.arcessa.ui

import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.unit.Dp
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.SlotPlacement

/**
 * Which corners of a card are large. Cards that touch form one block, so only the block's outer
 * corners are large; a corner where the card has a neighbour on either side of it is small.
 */
@Immutable
data class CardCorners(
    val topLeft: Boolean,
    val topRight: Boolean,
    val bottomLeft: Boolean,
    val bottomRight: Boolean,
) {
    /** The same card in a left-right mirrored layout. */
    fun mirrored() = CardCorners(topLeft = topRight, topRight = topLeft, bottomLeft = bottomRight, bottomRight = bottomLeft)

    companion object {
        /** A card with no neighbours: every corner is large. */
        val All = CardCorners(true, true, true, true)
    }
}

/**
 * The corners of a card from whether it has a neighbouring card [above], [below], to its [left] or to
 * its [right]. A corner is large only when there is nothing on either of its two sides.
 */
fun cardCorners(above: Boolean, below: Boolean, left: Boolean, right: Boolean) = CardCorners(
    topLeft = !above && !left,
    topRight = !above && !right,
    bottomLeft = !below && !left,
    bottomRight = !below && !right,
)

/** The corners of item [index] of [count] in a single row of touching cards (the favorites dock). */
fun rowCorners(index: Int, count: Int) =
    cardCorners(above = false, below = false, left = index > 0, right = index < count - 1)

/** The corners of the two cards of one grid row; [left] is null when the row has no left card. */
@Immutable
data class RowCorners(val left: CardCorners?, val right: CardCorners)

/**
 * Whether [row] has a card in logical column [column] (0 = the thumb's column). Headers are not
 * cards and a missing row is nothing.
 */
private fun <T> occupied(row: GridRow<T>?, column: Int): Boolean = when (row) {
    is GridRow.Single<T> -> true
    is GridRow.Pair<T> -> column == 0 || (column == 1 && row.second != null)
    is GridRow.Tiles<T> -> column < row.items.size
    else -> false
}

/**
 * The corners of the cards of row [index] of a bottom-up grid (row 0 is the bottom row, higher rows
 * are further up). Full-width rows (headers) are not cards, so they count as no neighbour and each
 * run of cards between headers is its own block.
 */
internal fun <T> gridCorners(rows: List<GridRow<T>>, index: Int): RowCorners {
    val row = rows[index]
    val above = rows.getOrNull(index + 1)
    val below = rows.getOrNull(index - 1)
    if (row is GridRow.Single<T>) {
        // A column of touching cards: only the block's top and bottom corners are large.
        return RowCorners(null, cardCorners(occupied(above, 0), occupied(below, 0), left = false, right = false))
    }
    if (row !is GridRow.Pair<T>) return RowCorners(null, CardCorners.All)
    val hasLeft = row.second != null
    return RowCorners(
        left = if (hasLeft) {
            cardCorners(occupied(above, 1), occupied(below, 1), left = false, right = true)
        } else {
            null
        },
        right = cardCorners(occupied(above, 0), occupied(below, 0), left = hasLeft, right = false),
    )
}

/**
 * The corners of each card of tile row [index] (three or more columns), in logical order, for a
 * right-handed layout: card 0 is in the right (thumb) column, card 1 to its left, and so on.
 */
internal fun <T> tileCorners(rows: List<GridRow<T>>, index: Int): List<CardCorners> {
    val row = rows[index] as? GridRow.Tiles<T> ?: return emptyList()
    val above = rows.getOrNull(index + 1)
    val below = rows.getOrNull(index - 1)
    return row.items.indices.map { i ->
        cardCorners(occupied(above, i), occupied(below, i), left = i < row.items.lastIndex, right = i > 0)
    }
}

/**
 * The corners of the cell in drawing [row] (0 = top) and [column] (0 = left) of any grid, from which
 * cells around it hold a card ([filled], false outside the grid and for empty slots). The one rule for
 * every mode of the shared grid (packed lists, the fixed-slot Grid home and the dock): a corner is
 * large (the M3 outer radius) where it faces out of its group and small where the card shares an edge
 * with an occupied neighbour, left, right, above or below. Empty slots break a group. Because it
 * works on the grid as drawn, it holds for either hand.
 */
fun cellCorners(row: Int, column: Int, filled: (row: Int, column: Int) -> Boolean): CardCorners = cardCorners(
    above = filled(row - 1, column),
    below = filled(row + 1, column),
    left = filled(row, column - 1),
    right = filled(row, column + 1),
)

/**
 * The corners of each slot of a fixed slot grid [columns] wide (the Grid home, the dock), by logical
 * slot (0 = the thumb corner of the bottom row, see [HandOrder]); [occupied] says which slots hold a
 * card. Empty slots get [CardCorners.All] (they draw no card).
 */
fun slotGridCorners(occupied: List<Boolean>, columns: Int, leftHanded: Boolean): List<CardCorners> {
    val cols = columns.coerceAtLeast(1)
    val cells = HashSet<HomeGrid.Cell>()
    occupied.forEachIndexed { i, on -> if (on) cells += HomeGrid.cellOf(i, cols, leftHanded) }
    return occupied.mapIndexed { i, on ->
        if (!on) return@mapIndexed CardCorners.All
        val cell = HomeGrid.cellOf(i, cols, leftHanded)
        // HomeGrid counts rows from the bottom; drawing rows count from the top, so above is row + 1.
        cardCorners(
            above = HomeGrid.Cell(cell.row + 1, cell.column) in cells,
            below = HomeGrid.Cell(cell.row - 1, cell.column) in cells,
            left = HomeGrid.Cell(cell.row, cell.column - 1) in cells,
            right = HomeGrid.Cell(cell.row, cell.column + 1) in cells,
        )
    }
}

/**
 * The corners of every card of a dock (or the search apps bar) of [count] cards in a grid [columns] wide and
 * [maxRows] tall, by logical index. A dock that fits is one group across its rows (see [slotGridCorners]); one
 * with more than fits scrolls its top row, and then each row is a group of its own.
 */
fun dockCorners(count: Int, columns: Int, maxRows: Int, leftHanded: Boolean): List<CardCorners> {
    val cols = columns.coerceAtLeast(1)
    val max = maxRows.coerceAtLeast(1)
    if (!SlotPlacement.overflows(count, cols, max)) return slotGridCorners(List(count) { true }, cols, leftHanded)
    val pos = List(count) { SlotPlacement.place(it, count, cols, max, leftHanded, scrollOverflow = true) }
    val out = Array(count) { CardCorners.All }
    for ((_, indices) in pos.indices.groupBy { pos[it].row }) {
        val inRow = indices.sortedBy { pos[it].column }
        inRow.forEachIndexed { k, i -> out[i] = rowCorners(k, inRow.size) }
    }
    return out.toList()
}

/**
 * The corners of every slot of a dock (or any slot grid with a scrolling top row) [columns] wide and [maxRows]
 * tall, by logical slot; [occupied] says which slots hold a card. Like [dockCorners], but with gaps: cards
 * next to each other form a group, an empty slot breaks it. A dock that fits is one group across its rows; one with
 * more than fits scrolls its top row, and then each row is a group of its own.
 */
fun dockSlotCorners(occupied: List<Boolean>, columns: Int, maxRows: Int, leftHanded: Boolean): List<CardCorners> {
    val cols = columns.coerceAtLeast(1)
    val max = maxRows.coerceAtLeast(1)
    val count = occupied.size
    val overflow = SlotPlacement.overflows(count, cols, max)
    val pos = List(count) { SlotPlacement.place(it, count, cols, max, leftHanded, scrollOverflow = true) }
    val cells = HashSet<Pair<Int, Int>>()
    occupied.forEachIndexed { i, on -> if (on) cells += pos[i].row to pos[i].column }
    return occupied.mapIndexed { i, on ->
        if (!on) return@mapIndexed CardCorners.All
        val p = pos[i]
        cardCorners(
            above = !overflow && (p.row + 1 to p.column) in cells,
            below = !overflow && (p.row - 1 to p.column) in cells,
            left = (p.row to p.column - 1) in cells,
            right = (p.row to p.column + 1) in cells,
        )
    }
}

/** The rounded shape for these corners: [large] where flagged, [small] elsewhere. Left and right stay put in right-to-left layouts. */
fun CardCorners.toShape(large: Dp = CardCornerRadius, small: Dp = CardInnerCornerRadius): Shape =
    toCornerShape(CornerSize(large), CornerSize(small))

private fun CardCorners.toCornerShape(large: CornerSize, small: CornerSize): Shape = AbsoluteRoundedCornerShape(
    topLeft = if (topLeft) large else small,
    topRight = if (topRight) large else small,
    bottomRight = if (bottomRight) large else small,
    bottomLeft = if (bottomLeft) large else small,
)

/** The pill or round button next to the search pill, as one grouped block (see [searchBarCorners]). */
enum class SearchBarPart { Pill, Button }

/**
 * The corners of the search pill and its round button, treated as one block like neighbouring grid
 * cards: the outer corners use the cards' outer radius ([CardCornerRadius], 20dp) and the two
 * corners facing each other are small ([CardInnerCornerRadius]), in both the normal and the
 * Compact search bar modes.
 */
fun searchBarCorners(part: SearchBarPart, leftHanded: Boolean = false) =
    cardCorners(above = false, below = false, left = part == SearchBarPart.Button, right = part == SearchBarPart.Pill)
        .let { if (leftHanded) it.mirrored() else it }

/** The shape of the search pill or its round button, with [searchBarCorners] applied. */
fun searchBarShape(part: SearchBarPart, leftHanded: Boolean = false): Shape =
    searchBarCorners(part, leftHanded).toShape()

/**
 * Grouped corners for cards split into swipeable dock pages (#164, shared with the favorites dock pages of #182).
 *
 * Every page is a row of [slots] positions, and a page with fewer cards keeps them against the thumb side, so
 * its cards next to the neighbouring page (towards the thumb) stay at the page boundary. Within a page, cards
 * next to each other share small corners, as on the favorites dock. With [groupAcrossPages] on, the cards on
 * either side of a page boundary count the facing card of the next page as a neighbour too, so the inner edges
 * there stay small; off, each page keeps its own large outer corners at the boundary.
 *
 * Returns the corners of page [page]'s cards in drawing order (left to right), for pages swiped sideways with
 * the next page on the side away from the thumb.
 */
fun dockPageCorners(
    pageCounts: List<Int>,
    slots: Int,
    page: Int,
    leftHanded: Boolean,
    groupAcrossPages: Boolean,
): List<CardCorners> {
    val cols = slots.coerceAtLeast(1)
    val count = pageCounts.getOrElse(page) { 0 }.coerceIn(0, cols)
    // Drawing columns this page's cards fill: from the left for left-handed, from the right otherwise.
    val first = if (leftHanded) 0 else cols - count
    fun filled(p: Int, column: Int): Boolean {
        if (p !in pageCounts.indices || column !in 0 until cols) return false
        val n = pageCounts[p].coerceIn(0, cols)
        val start = if (leftHanded) 0 else cols - n
        return column in start until start + n
    }
    // The page drawn to the left / right of this one.
    val leftPage = if (leftHanded) page - 1 else page + 1
    val rightPage = if (leftHanded) page + 1 else page - 1
    return (first until first + count).map { column ->
        val left = (column > 0 && filled(page, column - 1)) ||
            (column == 0 && groupAcrossPages && filled(leftPage, cols - 1))
        val right = (column < cols - 1 && filled(page, column + 1)) ||
            (column == cols - 1 && groupAcrossPages && filled(rightPage, 0))
        cardCorners(above = false, below = false, left = left, right = right)
    }
}

/**
 * Grouped corners of the favorites dock's pages (#182): the dock's slots [occupied] (slot 0 first), split into
 * pages of [columns] x [rows] (see [com.psyberition.arcessa.data.DockPages]). Within a page, cards group as on a
 * dock that fits (cards beside, above or below share small corners; an empty slot breaks the group). With
 * [groupAcrossPages] on, a card on the side of its page that faces the neighbouring page counts the card facing
 * it on that page, in the same row, as a neighbour too, so the inner edges at the page boundary stay small; off,
 * each page keeps its own large outer corners there. The next page is on the side away from the thumb.
 *
 * Returns the corners of page [page]'s slots by local slot (0 = the thumb corner of the page's bottom row).
 */
fun dockGridPageCorners(
    occupied: List<Boolean>,
    columns: Int,
    rows: Int,
    page: Int,
    leftHanded: Boolean,
    groupAcrossPages: Boolean,
): List<CardCorners> {
    val cols = columns.coerceAtLeast(1)
    val max = rows.coerceAtLeast(1)
    val size = cols * max
    fun on(global: Int): Boolean = global in occupied.indices && occupied[global]
    fun local(p: Int, row: Int, column: Int): Int? {
        if (p < 0 || row !in 0 until max || column !in 0 until cols) return null
        val l = HomeGrid.indexOf(HomeGrid.Cell(row, column), cols, leftHanded)
        val g = p * size + l
        return if (l in 0 until size && g < occupied.size) g else null
    }
    fun filled(p: Int, row: Int, column: Int): Boolean = local(p, row, column)?.let(::on) == true
    // The page drawn to the left / right of this one.
    val leftPage = if (leftHanded) page - 1 else page + 1
    val rightPage = if (leftHanded) page + 1 else page - 1
    val slots = (page * size until minOf((page + 1) * size, occupied.size)).map { it - page * size }
    return slots.map { l ->
        val g = page * size + l
        if (!on(g)) return@map CardCorners.All
        val cell = HomeGrid.cellOf(l, cols, leftHanded)
        val left = filled(page, cell.row, cell.column - 1) ||
            (cell.column == 0 && groupAcrossPages && filled(leftPage, cell.row, cols - 1))
        val right = filled(page, cell.row, cell.column + 1) ||
            (cell.column == cols - 1 && groupAcrossPages && filled(rightPage, cell.row, 0))
        cardCorners(
            above = filled(page, cell.row + 1, cell.column),
            below = filled(page, cell.row - 1, cell.column),
            left = left,
            right = right,
        )
    }
}
