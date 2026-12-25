package com.psyberition.arcessa.ui
// The folder dialog that lived here was removed (#143 review): tapping a folder opens the app drawer filtered to its tag.

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.FolderMicroCards

/** The gap between a folder's micro cards: tight, so the tiles read as one card split up. */
private val MicroGap = 3.dp

/** Corner rounding where two micro cards meet. */
private val MicroInnerCorner = 4.dp

/**
 * A folder card (#154): the folder card itself, split into micro cards, one per app (at most 4), each with
 * its app's own card fill, border and icon, placed by [FolderMicroCards]. It fills the whole folder slot, so
 * the slot draws no card fill of its own (see [folderShowsMicroCards]). A folder of one app marks its single
 * micro card with a small grid glyph, so it isn't taken for the app itself. An empty folder shows a plain
 * grid glyph on the usual card.
 */
@Composable
internal fun FolderMicroCardsView(
    item: FolderItem,
    actions: ResultActions,
    iconEpoch: Int,
    modifier: Modifier = Modifier,
    /** The folder card's outer corner radius (the slot's large corner). */
    outerCorner: Dp = CardCornerRadius,
    /**
     * The slot's grouped corners (#173): an outer corner of the micro-card grid is large only when the
     * slot's own corner there is large, and takes the small grouped corner radius otherwise.
     */
    slotCorners: CardCorners = CardCorners.All,
) {
    val keys = item.previewKeys
    val leftHanded = LocalHandedness.current == Handedness.Left
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight * 1.25f
        val layout = FolderMicroCards.layout(keys.size, leftHanded, wide)
        if (layout.cells.isEmpty()) {
            Image(
                painter = painterResource(R.drawable.ic_apps),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Color.White),
                modifier = Modifier.align(Alignment.Center).size(minOf(maxWidth, maxHeight) * 0.5f),
            )
            return@BoxWithConstraints
        }
        val density = LocalDensity.current
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val gap = with(density) { MicroGap.toPx() }
        val cellW = (w - gap * (layout.columns - 1)) / layout.columns
        val cellH = (h - gap * (layout.rows - 1)) / layout.rows
        for (cell in layout.cells) {
            val x = cell.column * (cellW + gap)
            val y = cell.row * (cellH + gap)
            val cw = cell.columnSpan * cellW + (cell.columnSpan - 1) * gap
            val ch = cell.rowSpan * cellH + (cell.rowSpan - 1) * gap
            val above = FolderMicroCards.touches(layout, cell, 0)
            val below = FolderMicroCards.touches(layout, cell, 1)
            val left = FolderMicroCards.touches(layout, cell, 2)
            val right = FolderMicroCards.touches(layout, cell, 3)
            val corners = cardCorners(above = above, below = below, left = left, right = right)
            val radii = microCardCornerRadii(corners, slotCorners, outer = outerCorner)
            val shape = AbsoluteRoundedCornerShape(
                topLeft = radii.topLeft,
                topRight = radii.topRight,
                bottomRight = radii.bottomRight,
                bottomLeft = radii.bottomLeft,
            )
            val key = keys[cell.appIndex]
            val icon by rememberRenderedIcon(key, actions, iconEpoch)
            val fill = cardFill(icon)
            val iconSide = with(density) { (minOf(cw, ch) * 0.62f).toDp() }
            Box(
                Modifier
                    .offset { IntOffset(x.toInt(), y.toInt()) }
                    .size(with(density) { cw.toDp() }, with(density) { ch.toDp() })
                    .clip(shape)
                    .cardSurface(fill.fill ?: Color.White.copy(alpha = 0.12f), shape, fill.border),
                contentAlignment = Alignment.Center,
            ) {
                icon?.let { Image(bitmap = it.image, contentDescription = null, modifier = Modifier.size(iconSide)) }
                if (layout.cells.size == 1) {
                    // One app: a small grid glyph marks the card as a folder.
                    Image(
                        painter = painterResource(R.drawable.ic_apps),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(fill.label.copy(alpha = 0.85f)),
                        modifier = Modifier
                            .align(if (leftHanded) Alignment.BottomStart else Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(iconSide * 0.38f)
                            .clip(RoundedCornerShape(3.dp))
                            .background(fill.label.copy(alpha = 0.18f))
                            .padding(1.dp),
                    )
                }
            }
        }
    }
}

/** The corner radii of one micro card. */
internal data class MicroCardCornerRadii(val topLeft: Dp, val topRight: Dp, val bottomLeft: Dp, val bottomRight: Dp)

/**
 * The corner radii of a micro card whose own corners within the micro-card grid are [micro] (large where it
 * is on the outside of the grid), inside a folder slot whose grouped corners are [slot] (#173). An outer
 * corner of the grid follows the slot's corner on the same side: [outer] when the slot's corner is large,
 * the small grouped corner radius ([CardInnerCornerRadius]) otherwise. Corners where micro cards meet stay
 * [inner].
 */
internal fun microCardCornerRadii(
    micro: CardCorners,
    slot: CardCorners,
    outer: Dp = CardCornerRadius,
    grouped: Dp = CardInnerCornerRadius,
    inner: Dp = MicroInnerCorner,
): MicroCardCornerRadii {
    fun radius(gridOuter: Boolean, slotLarge: Boolean) = when {
        !gridOuter -> inner
        slotLarge -> outer
        else -> grouped
    }
    return MicroCardCornerRadii(
        topLeft = radius(micro.topLeft, slot.topLeft),
        topRight = radius(micro.topRight, slot.topRight),
        bottomLeft = radius(micro.bottomLeft, slot.bottomLeft),
        bottomRight = radius(micro.bottomRight, slot.bottomRight),
    )
}

/** Whether [item] is a folder drawn as micro cards, which fill its slot, so the slot draws no card of its own. */
internal fun folderShowsMicroCards(item: HomeItem): Boolean = item is FolderItem && item.apps.isNotEmpty()

/**
 * The folder's name tag colour on a card of micro cards: the name sits on the wallpaper between the tiles
 * only by chance, so it is drawn like a label over the wallpaper.
 */
internal val FolderNameOnMicroCards = Color.White
