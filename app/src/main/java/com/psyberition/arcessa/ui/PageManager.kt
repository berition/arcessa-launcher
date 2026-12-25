package com.psyberition.arcessa.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.HomeLayout
import com.psyberition.arcessa.data.PageManager
import com.psyberition.arcessa.data.WidgetSurface
import kotlin.math.roundToInt

/**
 * The zoomed-out Page Manager (#168), in the shared tall panel ([LauncherPanel]) with the dialog title and
 * pill buttons the rest of the app uses. Every home page is a small preview of its grid. Press and hold a
 * preview and drag it to reorder the pages; the star marks the favorite (primary) homepage; the close mark
 * removes a page (with the usual Undo when it held anything); a tap opens that page. Add page puts an empty
 * page at the end, up to [HomeLayout.MAX_PAGES].
 */
@Composable
internal fun PageManagerDialog(vm: AppListViewModel, dismiss: () -> Unit) {
    val pages by vm.homePages.collectAsState()
    val homeKeys by vm.homeKeys.collectAsState()
    val widgets by vm.homeWidgets.collectAsState()
    val grid by vm.gridSettings.collectAsState()
    val leftHanded = LocalHandedness.current == Handedness.Left
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    val spec = grid[GridSurface.Home]
    val columns = GridSize.clamp(spec.columns, smallestWidth)
    val entries = PageManager.entries(homeKeys)
    val count = entries.size

    LauncherPanel(dismiss) {
        DialogTitle("Pages", alignEnd = true)
        Text(
            "Hold and drag a page to move it. The star is the homepage.",
            Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            color = LocalSurface.current.contentMuted,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = LocalHandedness.current.textAlign,
        )
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val previewColumns = PageManager.previewColumns(maxWidth.value, count)
            val gap = 12.dp
            var dragging by remember { mutableStateOf<Int?>(null) }
            var dragDelta by remember { mutableStateOf(Offset.Zero) }
            var over by remember { mutableStateOf<Int?>(null) }
            var pointer by remember { mutableStateOf(Offset.Zero) }
            val bounds = remember { mutableStateMapOf<Int, Rect>() }

            fun hitUnderPointer(): Int? {
                if (bounds.isEmpty()) return null
                bounds.entries.firstOrNull { (_, rect) -> rect.contains(pointer) }?.key?.let { return it }
                return bounds.minByOrNull { (_, rect) ->
                    val dx = pointer.x - rect.center.x
                    val dy = pointer.y - rect.center.y
                    dx * dx + dy * dy
                }?.key
            }

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState(), enabled = dragging == null),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                val rows = (count + previewColumns - 1) / previewColumns
                for (row in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (col in 0 until previewColumns) {
                            val page = row * previewColumns + col
                            if (page >= count) {
                                Box(Modifier.weight(1f))
                            } else {
                                val entry = entries[page]
                                val lifted = dragging == page
                                PagePreviewCard(
                                    page = page,
                                    count = count,
                                    items = pages.getOrNull(page).orEmpty(),
                                    widgets = widgets.filter { it.surface == WidgetSurface.Grid && it.page == page },
                                    columns = columns,
                                    rows = spec.rows,
                                    leftHanded = leftHanded,
                                    primary = entry.primary,
                                    canRemove = entry.canRemove,
                                    highlighted = over == page && dragging != null && dragging != page,
                                    vm = vm,
                                    modifier = Modifier
                                        .weight(1f)
                                        .onGloballyPositioned { bounds[page] = it.boundsInWindow() }
                                        .zIndex(if (lifted) 1f else 0f)
                                        .graphicsLayer {
                                            if (lifted) {
                                                translationX = dragDelta.x
                                                translationY = dragDelta.y
                                                scaleX = 1.04f
                                                scaleY = 1.04f
                                                alpha = 0.92f
                                            }
                                        },
                                    onOpen = {
                                        vm.requestHomePage(page)
                                        dismiss()
                                    },
                                    onPrimary = { vm.setHomeLandingPage(page) },
                                    onRemove = { vm.removeHomePage(page) },
                                    onDragStart = { start ->
                                        val cell = bounds[page]
                                        dragging = page
                                        dragDelta = Offset.Zero
                                        pointer = (cell?.topLeft ?: Offset.Zero) + start
                                        over = page
                                    },
                                    onDrag = { amount ->
                                        dragDelta += amount
                                        pointer += amount
                                        hitUnderPointer()?.let { over = it }
                                    },
                                    onDragEnd = {
                                        val from = dragging
                                        val hit = over
                                        if (from != null && hit != null) {
                                            PageManager.dropTarget(count, from, hit)?.let { vm.moveHomePage(from, it) }
                                        }
                                        dragging = null
                                        over = null
                                        dragDelta = Offset.Zero
                                    },
                                    onDragCancel = {
                                        dragging = null
                                        over = null
                                        dragDelta = Offset.Zero
                                    },
                                    onMoveEarlier = if (page > 0) ({ vm.moveHomePage(page, page - 1) }) else null,
                                    onMoveLater = if (page < count - 1) ({ vm.moveHomePage(page, page + 1) }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, LocalHandedness.current.horizontalAlignment),
        ) {
            PillButton("Done", dismiss)
            if (PageManager.canAdd(homeKeys)) {
                PillButton("Add page", { vm.addHomePage(kept = true) }, iconRes = R.drawable.ic_add, primary = true)
            }
        }
    }
}

@Composable
private fun PagePreviewCard(
    page: Int,
    count: Int,
    items: List<HomeItem?>,
    widgets: List<com.psyberition.arcessa.data.HomeWidget>,
    columns: Int?,
    rows: Int?,
    leftHanded: Boolean,
    primary: Boolean,
    canRemove: Boolean,
    highlighted: Boolean,
    vm: AppListViewModel,
    modifier: Modifier,
    onOpen: () -> Unit,
    onPrimary: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
    onMoveEarlier: (() -> Unit)?,
    onMoveLater: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(CardCornerRadius)
    val surface = LocalSurface.current
    val baseGrid = PageManager.previewGrid(items.size, columns, rows)
    val widgetRows = widgets.maxOfOrNull { it.rect.top } ?: 0
    val grid = baseGrid.copy(rows = maxOf(baseGrid.rows, widgetRows))
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.62f)
                .clip(shape)
                .background(surface.control)
                .border(
                    if (primary || highlighted) 2.dp else 1.dp,
                    if (highlighted) surface.content else if (primary) surface.content.copy(alpha = 0.8f) else surface.content.copy(alpha = 0.18f),
                    shape,
                )
                .pointerInput(page, count) {
                    detectTapGestures(onTap = { onOpen() })
                }
                .pointerInput(page, count) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = onDragStart,
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount)
                        },
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                }
                .semantics {
                    contentDescription = buildString {
                        append("Page ")
                        append(page + 1)
                        append(" of ")
                        append(count)
                        if (primary) append(", homepage")
                    }
                    customActions = buildList {
                        add(CustomAccessibilityAction("Open page") { onOpen(); true })
                        if (!primary) add(CustomAccessibilityAction("Set as homepage") { onPrimary(); true })
                        if (canRemove) add(CustomAccessibilityAction("Remove page") { onRemove(); true })
                        if (onMoveEarlier != null) add(CustomAccessibilityAction("Move page left") { onMoveEarlier(); true })
                        if (onMoveLater != null) add(CustomAccessibilityAction("Move page right") { onMoveLater(); true })
                    }
                }
                .padding(8.dp),
        ) {
            PagePreviewGrid(items, widgets, grid, leftHanded, vm)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPrimary)
                    .semantics { contentDescription = if (primary) "Homepage" else "Set page ${page + 1} as homepage" },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(if (primary) R.drawable.ic_star else R.drawable.ic_star_border),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(surface.content),
                    modifier = Modifier.size(18.dp),
                )
            }
            if (canRemove) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRemove)
                        .semantics { contentDescription = "Remove page ${page + 1}" },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(surface.content),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Text(
            if (primary) "Page ${page + 1} · Home" else "Page ${page + 1}",
            Modifier.padding(top = 4.dp),
            color = if (primary) surface.content else surface.contentMuted,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

@Composable
private fun PagePreviewGrid(
    items: List<HomeItem?>,
    widgets: List<com.psyberition.arcessa.data.HomeWidget>,
    grid: PageManager.PreviewGrid,
    leftHanded: Boolean,
    vm: AppListViewModel,
) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(top = 18.dp)) {
        val cellW = maxWidth / grid.columns
        val cellH = maxHeight / grid.rows
        val icon = minOf(cellW, cellH) * 0.72f
        widgets.forEach { widget ->
            val rect = widget.rect
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            x = (rect.column * cellW.toPx()).roundToInt(),
                            y = ((grid.rows - rect.row - rect.rowSpan) * cellH.toPx()).roundToInt(),
                        )
                    }
                    .size(cellW * rect.colSpan, cellH * rect.rowSpan)
                    .padding(1.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(LocalSurface.current.content.copy(alpha = 0.16f)),
            )
        }
        items.forEachIndexed { index, item ->
            if (item != null && index < grid.capacity) {
                val cell = HomeGrid.cellOf(index, grid.columns, leftHanded)
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                x = (cell.column * cellW.toPx()).roundToInt(),
                                y = ((grid.rows - 1 - cell.row) * cellH.toPx()).roundToInt(),
                            )
                        }
                        .size(cellW, cellH),
                    contentAlignment = Alignment.Center,
                ) {
                    PreviewIcon(item, icon, vm)
                }
            }
        }
    }
}

@Composable
private fun PreviewIcon(item: HomeItem, size: androidx.compose.ui.unit.Dp, vm: AppListViewModel) {
    if (item is FolderItem) {
        Image(
            painter = painterResource(R.drawable.ic_apps),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(size),
        )
        return
    }
    val icon by androidx.compose.runtime.produceState(vm.cachedIcon(item.iconKey), item.iconKey) {
        value = vm.cachedIcon(item.iconKey) ?: vm.loadIcon(item.iconKey)
    }
    val rendered = icon
    if (rendered != null) {
        Image(bitmap = rendered.image, contentDescription = null, modifier = Modifier.size(size))
    } else if (item is CustomLinkItem) {
        Image(
            painter = painterResource(R.drawable.ic_link),
            contentDescription = null,
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(size),
        )
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(LocalSurface.current.content.copy(alpha = 0.25f)))
    }
}
