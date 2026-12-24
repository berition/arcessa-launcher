package com.psyberition.arcessa.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.GridCardState
import com.psyberition.arcessa.data.GridPicker
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.GridSpec
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.GridWheels
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.WheelAxis

/** The smallest touch target of a picker control. */
internal val PickerTouchTarget = 48.dp

/** The height of the phone mockup in the card. */
private val PreviewHeight = 168.dp

/**
 * A surface's grid size card in Settings: a small phone mockup showing the grid at the scale it has on
 * this screen, a horizontal wheel for the columns and, where rows can be chosen, a vertical wheel for
 * the rows. Each wheel's first stop is Auto, which replaces the old Auto switches; leaving Auto lands on
 * the numbers 1 up to the screen's maximum, with no separate Auto stop: the ringed default stop reads
 * "Auto", and picking it picks Auto (see [GridWheels]). The selection sits in the centre band. The rows wheel sits on the thumb side. Changes apply at once, and every part has a
 * fixed size, so the card never changes size when the values do.
 */
@Composable
internal fun GridSizeCard(
    entry: SettingEntry,
    state: GridCardState,
    iconOnRight: Boolean,
    corners: CardCorners,
    onChange: (GridSpec) -> Unit,
    onInfo: () -> Unit,
) {
    val surface = LocalSurface.current
    val shape = remember(corners) { corners.toShape() }
    val leftHanded = LocalHandedness.current == Handedness.Left
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .surfaceFill(surface, shape)
            .padding(horizontal = CardInnerHorizontalPadding, vertical = CardInnerVerticalPadding),
    ) {
        // Title row: the glyph on the outer edge like every settings card, the info button opposite.
        Row(Modifier.fillMaxWidth().heightIn(min = CardIconSize), verticalAlignment = Alignment.CenterVertically) {
            val glyph: @Composable () -> Unit = {
                Box(Modifier.size(CardIconSize), contentAlignment = Alignment.Center) {
                    Image(
                        painter = painterResource(R.drawable.ic_apps),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(surface.content),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            val title: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Text(
                        entry.title,
                        modifier = Modifier.fillMaxWidth(),
                        color = surface.content,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium.copy(shadow = surface.contentShadow),
                        textAlign = if (iconOnRight) TextAlign.End else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val default = GridPicker.defaultLabel(state)
                    Text(
                        GridPicker.valueLabel(state) + if (default != null) "  ·  default $default" else "",
                        modifier = Modifier.fillMaxWidth(),
                        color = surface.contentMuted,
                        style = MaterialTheme.typography.bodySmall.copy(shadow = surface.contentShadow),
                        textAlign = if (iconOnRight) TextAlign.End else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            val info: @Composable () -> Unit = { if (entry.description != null) InfoButton(entry.title, onInfo) }
            if (infoButtonOnLeft(iconOnRight)) info()
            if (!iconOnRight) { glyph(); Spacer(Modifier.width(CardIconLabelSpacing)) }
            title(Modifier.weight(1f))
            if (iconOnRight) { Spacer(Modifier.width(CardIconLabelSpacing)); glyph() }
            if (!infoButtonOnLeft(iconOnRight)) info()
        }

        // The mockup and, for Home and the dock, the rows wheel on the thumb side.
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).height(PreviewHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            val rowsWheel: @Composable () -> Unit = {
                if (state.rowsChoosable) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AxisWheel(state, WheelAxis.Rows, vertical = true, onChange = onChange)
                        AxisCaption("Rows")
                    }
                }
            }
            if (leftHanded) rowsWheel()
            GridPreview(state, Modifier.weight(1f, fill = false))
            if (!leftHanded) rowsWheel()
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AxisWheel(state, WheelAxis.Columns, vertical = false, onChange = onChange)
            AxisCaption("Columns")
        }
    }
}

@Composable
private fun AxisCaption(text: String) {
    Text(
        text,
        color = LocalSurface.current.contentMuted,
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
        modifier = Modifier.padding(top = 2.dp),
    )
}

/** The wheel for one axis of [state], wired to [GridWheels]. The default stop reads "Auto": picking it picks Auto. */
@Composable
private fun AxisWheel(state: GridCardState, axis: WheelAxis, vertical: Boolean, onChange: (GridSpec) -> Unit) {
    val value = GridWheels.value(state, axis)
    val stops = GridWheels.displayStops(GridWheels.stops(state, axis), value)
    if (stops.isEmpty()) return
    val max = GridWheels.max(state, axis)
    val autoNumber = GridWheels.autoNumber(state, axis)
    val name = if (axis == WheelAxis.Columns) "Columns" else "Rows"
    fun pick(index: Int) {
        val v = GridWheels.valueAt(index, autoNumber, max)
        // Only a change is saved.
        if (v != value) onChange(GridWheels.spec(state, axis, v))
    }
    WheelPicker(
        stops = stops,
        selected = GridWheels.indexOf(value, autoNumber, max),
        vertical = vertical,
        label = name + ", " + state.surface.label,
        // A saved fixed default number sits on the Auto stop; a scroll that ends where it began keeps it.
        onSettle = { from, landed -> if (!(from == landed && value == autoNumber)) pick(landed) },
        onTap = { tapped -> pick(GridWheels.tap(tapped, max)) },
        stepFrom = { from, up -> GridWheels.step(from, up, max) },
    )
}

/**
 * A small phone mockup of [state]'s screen at the picked size: the display is this device's screen
 * scaled down, and the icons are drawn at the size the screen gives them (the same math as the home
 * grid, the dock and the card lists), scaled by the same factor.
 */
@Composable
private fun GridPreview(state: GridCardState, modifier: Modifier = Modifier) {
    val surface = LocalSurface.current
    val config = LocalConfiguration.current
    val screenW = config.screenWidthDp.toFloat().coerceAtLeast(1f)
    val screenH = config.screenHeightDp.toFloat().coerceAtLeast(1f)
    val columns = GridWheels.shown(state, WheelAxis.Columns, state.shownColumns)
    val rows = if (state.rowsChoosable) GridWheels.shown(state, WheelAxis.Rows, state.shownRows) else 0
    val base = (if (state.largeIcons) CardIconSizeLarge else CardIconSize).value
    val desc = "Preview, " + state.surface.label + ", " + GridPicker.valueLabel(state)
    Box(modifier.height(PreviewHeight).width(PreviewHeight * (screenW / screenH)).clearAndSetSemantics { contentDescription = desc }) {
        Canvas(Modifier.size(PreviewHeight * (screenW / screenH), PreviewHeight)) {
            val pxPerDp = size.width / screenW
            val stroke = 1.5.dp.toPx()
            val radius = CornerRadius(14.dp.toPx())
            drawRoundRect(surface.content.copy(alpha = 0.06f), cornerRadius = radius)
            drawRoundRect(surface.content.copy(alpha = 0.5f), cornerRadius = radius, style = Stroke(stroke))
            fun icon(cx: Float, cy: Float, dp: Float) {
                val s = dp * pxPerDp
                if (s <= 0f) return
                drawRoundRect(
                    surface.content.copy(alpha = 0.75f),
                    topLeft = Offset(cx - s / 2, cy - s / 2),
                    size = Size(s, s),
                    cornerRadius = CornerRadius(s * 0.28f),
                )
            }
            fun card(x: Float, y: Float, w: Float, h: Float) {
                drawRoundRect(
                    surface.content.copy(alpha = 0.14f),
                    topLeft = Offset(x, y),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(6.dp.toPx() * pxPerDp),
                )
            }
            val wDp = screenW
            val hDp = screenH
            when {
                state.surface == GridSurface.Home -> {
                    val inset = 4f + 3f
                    val iconDp = HomeGrid.iconSize(base, wDp, columns, 12f, inset)
                    val cellW = (wDp - 24f) / columns
                    val top = 32f
                    val bottom = hDp - 120f
                    val cellH = (bottom - top) / rows.coerceAtLeast(1)
                    for (r in 0 until rows) for (c in 0 until columns) {
                        val x = 12f + c * cellW
                        val y = top + r * cellH
                        card((x + 3f) * pxPerDp, (y + 3f) * pxPerDp, (cellW - 6f) * pxPerDp, (cellH - 6f) * pxPerDp)
                        icon((x + cellW / 2) * pxPerDp, (y + cellH / 2) * pxPerDp, iconDp)
                    }
                }
                state.surface == GridSurface.Dock -> {
                    val iconDp = base * GridSize.dockIconScale(state.columns)
                    val item = iconDp + 16f
                    val scrolls = columns * item > wDp - 24f
                    val pitch = if (scrolls || columns == 1) item + 6f else (wDp - 24f) / columns
                    val rowH = iconDp + 24f
                    val dockBottom = hDp - 72f
                    for (r in 0 until rows) {
                        val cy = dockBottom - rowH / 2 - r * (rowH + 6f)
                        for (c in 0 until columns) {
                            val cx = if (scrolls) 12f + item / 2 + c * pitch else 12f + pitch * c + pitch / 2
                            card((cx - pitch / 2 + 3f) * pxPerDp, (cy - rowH / 2 + 3f) * pxPerDp, (pitch - 6f) * pxPerDp, (rowH - 6f) * pxPerDp)
                            icon(cx * pxPerDp, cy * pxPerDp, iconDp)
                        }
                    }
                }
                else -> {
                    val iconDp = base * GridSize.iconScale(columns)
                    val tile = GridSize.isTile(columns)
                    val gap = 6f
                    val margin = 12f
                    val cardW = (wDp - margin * 2 - gap * (columns - 1)) / columns
                    val cardH = if (state.labels && !tile) maxOf(iconDp, 24f) + 24f else iconDp + 24f
                    var y = 72f
                    while (y + cardH < hDp - 80f) {
                        for (c in 0 until columns) {
                            val x = margin + c * (cardW + gap)
                            card(x * pxPerDp, y * pxPerDp, cardW * pxPerDp, cardH * pxPerDp)
                            if (state.labels && !tile) icon((x + 12f + iconDp / 2) * pxPerDp, (y + cardH / 2) * pxPerDp, iconDp)
                            else icon((x + cardW / 2) * pxPerDp, (y + 12f + iconDp / 2) * pxPerDp, iconDp)
                        }
                        y += cardH + gap
                    }
                }
            }
        }
    }
}
