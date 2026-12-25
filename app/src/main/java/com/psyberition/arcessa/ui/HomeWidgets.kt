package com.psyberition.arcessa.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.util.SizeF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.CellRect
import com.psyberition.arcessa.data.HomeWidget
import com.psyberition.arcessa.data.SpanLimits
import com.psyberition.arcessa.data.WidgetLayout
import com.psyberition.arcessa.data.WidgetSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/*
 * Android home screen widgets on the home grids (#139): the widget host, the hosted views, the layer that
 * draws placed widgets over a grid (with moving by drag and resizing by handles), the picker and the menu.
 * Where widgets may go is decided by WidgetLayout; this file only draws and asks.
 */

/** The id of Arcessa's widget host with the system's widget service. Never change it: placed widgets belong to it. */
const val WIDGET_HOST_ID = 1039

/** The size of a home grid's cells as drawn, so a new or resized widget is sized in cells. */
data class WidgetGrid(val columns: Int, val rows: Int, val cellWidthDp: Float, val cellHeightDp: Float)

/**
 * A hosted widget that hands its long-press to Home: holding it (the finger kept still) takes the gesture
 * from the widget, letting go then opens the widget's menu, and moving instead drags it (as with every
 * other Home item, #92 and #118). Taps and scrolls the widget handles itself are left alone.
 */
class HoldableWidgetView(context: Context) : AppWidgetHostView(context) {
    /** The finger moved by ([dx], [dy]) px since the hold, now at ([windowX], [windowY]) in window coordinates. */
    var onDrag: (dx: Float, dy: Float, windowX: Float, windowY: Float) -> Unit = { _, _, _, _ -> }
    /** The finger lifted after a hold: [moved] when it was dragged, [cancel] when the gesture was cut short. */
    var onRelease: (moved: Boolean, cancel: Boolean) -> Unit = { _, _ -> }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var windowShiftX = 0f
    private var windowShiftY = 0f
    private var tracking = false
    private var held = false
    private var dragging = false
    private val hold = Runnable {
        if (tracking) {
            held = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            parent?.requestDisallowInterceptTouchEvent(true)
        }
    }

    private fun track(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                val screen = IntArray(2).also(::getLocationOnScreen)
                val window = IntArray(2).also(::getLocationInWindow)
                windowShiftX = (screen[0] - window[0]).toFloat()
                windowShiftY = (screen[1] - window[1]).toFloat()
                tracking = true
                held = false
                dragging = false
                removeCallbacks(hold)
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (!held && (Math.abs(ev.rawX - downX) > slop || Math.abs(ev.rawY - downY) > slop)) {
                tracking = false
                removeCallbacks(hold)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!held) {
                tracking = false
                removeCallbacks(hold)
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!held) track(ev)
        return held || super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!held) {
            track(ev)
            super.onTouchEvent(ev)
            return true
        }
        val dx = ev.rawX - downX
        val dy = ev.rawY - downY
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) dragging = true
                if (dragging) onDrag(dx, dy, ev.rawX - windowShiftX, ev.rawY - windowShiftY)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val cancel = ev.actionMasked == MotionEvent.ACTION_CANCEL
                held = false
                tracking = false
                onRelease(dragging, cancel)
                dragging = false
            }
        }
        return true
    }

    /** Tells the widget its size in dp, so it lays itself out for the cells it covers. */
    fun reportSize(widthDp: Float, heightDp: Float) {
        if (widthDp <= 0f || heightDp <= 0f) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
            } else {
                val w = widthDp.roundToInt()
                val h = heightDp.roundToInt()
                @Suppress("DEPRECATION")
                updateAppWidgetSize(null, w, h, w, h)
            }
        }
    }
}

/**
 * Arcessa's [AppWidgetHost] and the add flow: allocate an id, bind it (asking with ACTION_APPWIDGET_BIND
 * when the launcher may not bind by itself), run the widget's configure activity, then [place] it.
 * Any step that is declined or fails deletes the id again. Made in the activity's onCreate (it registers
 * an activity result), listens between onStart and onStop.
 */
@Stable
class WidgetHostController(private val activity: ComponentActivity, private val toast: (String) -> Unit) {
    /** Puts a bound (and configured) widget on Home; false when there is no room (the id is then deleted). */
    var place: (id: Int, info: AppWidgetProviderInfo, surface: WidgetSurface, page: Int) -> Boolean = { _, _, _, _ -> false }

    private val manager: AppWidgetManager = AppWidgetManager.getInstance(activity)
    private val density = activity.resources.displayMetrics.density

    /** Bumped when installed widget providers change, so placed widgets look their provider up again. */
    var epoch by mutableIntStateOf(0)
        private set

    private val views = HashMap<Int, HoldableWidgetView>()

    private val host = object : AppWidgetHost(activity.applicationContext, WIDGET_HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            HoldableWidgetView(context)

        override fun onProvidersChanged() {
            views.clear()
            epoch++
        }
    }

    private data class Pending(val id: Int, val surface: WidgetSurface, val page: Int)
    private var pending: Pending? = null

    private val bindLauncher = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) configureOrPlace() else fail("Widget not added: Arcessa wasn't allowed to show it")
    }

    fun startListening() { runCatching { host.startListening() } }
    fun stopListening() { runCatching { host.stopListening() } }

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    /** The view of placed widget [id], made once and kept; null when its provider is gone. */
    fun view(id: Int): HoldableWidgetView? {
        views[id]?.let { return it }
        val info = info(id) ?: return null
        val view = runCatching { host.createView(activity, id, info) as? HoldableWidgetView }.getOrNull() ?: return null
        views[id] = view
        return view
    }

    fun label(id: Int, fallback: String): String =
        info(id)?.let { runCatching { it.loadLabel(activity.packageManager) }.getOrNull() } ?: fallback

    /** Gives widget [id] back to the system: it is gone from Home for good. */
    fun delete(id: Int) {
        views.remove(id)
        runCatching { host.deleteAppWidgetId(id) }
    }

    /** Deletes ids this host holds that Home no longer has (left behind by a crash, a reset or a restore). */
    fun cleanOrphans(keep: Set<Int>) {
        if (pending != null) return
        runCatching { host.appWidgetIds }.getOrNull()?.filter { it !in keep }?.forEach(::delete)
    }

    /** The widgets of the apps of this profile. */
    fun providers(): List<AppWidgetProviderInfo> =
        runCatching { manager.getInstalledProvidersForProfile(Process.myUserHandle()) }.getOrDefault(emptyList())

    private fun dp(px: Int): Float = px / density

    /** A new widget's span on [grid]. */
    fun defaultSpan(info: AppWidgetProviderInfo, grid: WidgetGrid): Pair<Int, Int> {
        val (tc, tr) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) info.targetCellWidth to info.targetCellHeight else 0 to 0
        return WidgetLayout.defaultSpan(dp(info.minWidth), dp(info.minHeight), tc, tr, grid.cellWidthDp, grid.cellHeightDp, grid.columns, grid.rows)
    }

    /** How far widget [id], now covering [rect] of [grid], may be resized; null when it can't be resized at all. */
    fun limits(id: Int, rect: CellRect, grid: WidgetGrid): SpanLimits? {
        val info = info(id) ?: return null
        val horizontal = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0
        val vertical = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0
        if (!horizontal && !vertical) return null
        val (maxW, maxH) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dp(info.maxResizeWidth) to dp(info.maxResizeHeight) else 0f to 0f
        val minW = if (info.minResizeWidth > 0) info.minResizeWidth else info.minWidth
        val minH = if (info.minResizeHeight > 0) info.minResizeHeight else info.minHeight
        return WidgetLayout.limits(rect, horizontal, vertical, dp(minW), dp(minH), maxW, maxH, grid.cellWidthDp, grid.cellHeightDp, grid.columns, grid.rows)
    }

    fun resizable(id: Int): Boolean =
        info(id)?.let { it.resizeMode and (AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL) != 0 } == true

    fun reconfigurable(id: Int): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val info = info(id) ?: return false
        return info.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
    }

    fun reconfigure(id: Int) {
        runCatching { host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_RECONFIGURE, null) }
            .onFailure { toast("Couldn't open the widget's settings") }
    }

    /** Starts adding [info] to [surface] (page [page] of the Grid home). */
    fun add(info: AppWidgetProviderInfo, surface: WidgetSurface, page: Int) {
        pending?.let { delete(it.id) }
        val id = runCatching { host.allocateAppWidgetId() }.getOrNull()
        if (id == null) {
            toast("Couldn't add the widget")
            return
        }
        pending = Pending(id, surface, page)
        val bound = runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (bound) {
            configureOrPlace()
            return
        }
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        runCatching { bindLauncher.launch(ask) }.onFailure { fail("Couldn't add the widget") }
    }

    private fun configureOrPlace() {
        val p = pending ?: return
        val info = info(p.id) ?: return fail("Couldn't add the widget")
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure == null || optional) {
            finish()
            return
        }
        runCatching { host.startAppWidgetConfigureActivityForResult(activity, p.id, 0, REQUEST_CONFIGURE, null) }
            .onFailure { finish() }
    }

    /** The configure activity's answer (from the activity's onActivityResult). True when it was one of ours. */
    fun onActivityResult(requestCode: Int, resultCode: Int): Boolean = when (requestCode) {
        REQUEST_CONFIGURE -> {
            if (resultCode == Activity.RESULT_OK) finish() else fail(null)
            true
        }
        REQUEST_RECONFIGURE -> true
        else -> false
    }

    private fun finish() {
        val p = pending ?: return
        pending = null
        val info = info(p.id)
        if (info == null || !place(p.id, info, p.surface, p.page)) delete(p.id)
    }

    private fun fail(message: String?) {
        pending?.let { delete(it.id) }
        pending = null
        message?.let(toast)
    }

    /** Keeps an add in progress across the activity being recreated while the bind or configure screen is up. */
    fun save(out: Bundle) {
        val p = pending ?: return
        out.putIntArray(STATE_PENDING, intArrayOf(p.id, p.surface.ordinal, p.page))
    }

    fun restore(state: Bundle?) {
        val a = state?.getIntArray(STATE_PENDING) ?: return
        if (a.size == 3) pending = Pending(a[0], WidgetSurface.entries.getOrElse(a[1]) { WidgetSurface.Grid }, a[2])
    }

    private companion object {
        const val REQUEST_CONFIGURE = 0x139A
        const val REQUEST_RECONFIGURE = 0x139B
        const val STATE_PENDING = "widget_pending"
    }
}

/** The widget host, provided by the activity; null in previews and tests. */
val LocalWidgetHost = staticCompositionLocalOf<WidgetHostController?> { null }

/** What the widget layer asks of the screen around it. */
@Stable
class WidgetActions(
    val onMenu: (HomeWidget) -> Unit,
    /** Move to [rect] of [page]; false when it doesn't fit (the store says why). */
    val onMove: (HomeWidget, page: Int, rect: CellRect) -> Boolean,
    val onResize: (HomeWidget, CellRect) -> Boolean,
    val onRemove: (HomeWidget) -> Unit,
    /** Dropped on the left (-1) or right (+1) edge: carry it to the page next door. */
    val onEdge: (HomeWidget, side: Int) -> Unit,
    val onGrid: (WidgetGrid) -> Unit,
    val onResizeDone: () -> Unit,
    val onDragging: (Boolean) -> Unit = {},
)

private data class WidgetDrag(val id: Int, val dx: Float, val dy: Float, val windowX: Float, val windowY: Float)

private val WidgetEdgeZone = 28.dp
private val HandleSize = 22.dp

/**
 * The placed [widgets] of one home grid, drawn over the grid's cells: [columns] x [rows] cells filling this
 * layer between [sideMargin]s, row 0 at the bottom. [resizing] is the widget showing its resize handles.
 * [trash] is the remove button a dragged widget can be dropped on; [pages] lets an edge drop change page.
 */
@Composable
internal fun WidgetLayer(
    widgets: List<HomeWidget>,
    columns: Int,
    rows: Int,
    sideMargin: Dp,
    resizing: Int?,
    actions: WidgetActions,
    trash: RemoveTarget?,
    pages: Boolean,
    modifier: Modifier = Modifier,
) {
    val host = LocalWidgetHost.current
    val density = LocalDensity.current
    val cols = columns.coerceAtLeast(1)
    val rowCount = rows.coerceAtLeast(1)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val sidePx = with(density) { sideMargin.toPx() }
        val cellW = ((widthPx - sidePx * 2) / cols).coerceAtLeast(1f)
        val cellH = (heightPx / rowCount).coerceAtLeast(1f)
        val grid = WidgetGrid(cols, rowCount, cellW / density.density, cellH / density.density)
        val latest by rememberUpdatedState(actions)
        LaunchedEffect(grid) { latest.onGrid(grid) }
        var layerLeft by remember { mutableFloatStateOf(0f) }
        var drag by remember { mutableStateOf<WidgetDrag?>(null) }
        // The size the widget being resized takes while a handle is dragged (#146): drawn live, saved on release.
        var liveResize by remember { mutableStateOf<Pair<Int, CellRect>?>(null) }
        LaunchedEffect(resizing) { if (resizing == null) liveResize = null }
        val edgePx = with(density) { WidgetEdgeZone.toPx() }
        val ghostShape = RoundedCornerShape(CardCornerRadius)

        fun left(r: CellRect) = sidePx + r.column * cellW
        fun top(r: CellRect) = heightPx - r.top * cellH
        fun snapped(r: CellRect, d: WidgetDrag) =
            WidgetLayout.snap(left(r) + d.dx - sidePx, heightPx - (top(r) + r.rowSpan * cellH + d.dy), cellW, cellH, r.colSpan, r.rowSpan, cols, rowCount)

        Box(Modifier.fillMaxSize().onGloballyPositioned { layerLeft = it.positionInWindow().x }) {
            if (resizing != null) {
                BackHandler { latest.onResizeDone() }
                // A tap anywhere but the handles ends resizing.
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { latest.onResizeDone() } })
            }
            val dragged = drag
            val draggedWidget = dragged?.let { d -> widgets.firstOrNull { it.id == d.id } }
            if (dragged != null && draggedWidget != null) {
                // Where it will land, outlined like an empty slot that is the drop target.
                val target = snapped(draggedWidget.rect, dragged)
                Box(
                    Modifier
                        .offset { IntOffset(left(target).roundToInt(), top(target).roundToInt()) }
                        .size(with(density) { (target.colSpan * cellW).toDp() }, with(density) { (target.rowSpan * cellH).toDp() })
                        .padding(CardSpacing / 2)
                        .background(Color.White.copy(alpha = 0.16f), ghostShape)
                        .border(2.dp, Color.White, ghostShape),
                )
            }
            for (widget in widgets) key(widget.id) {
                val r = widget.rect
                // While a handle is dragged the widget takes the size it will have (#146).
                val shown = liveResize?.takeIf { it.first == widget.id && resizing == widget.id }?.second ?: r
                val d = drag?.takeIf { it.id == widget.id }
                val wPx = shown.colSpan * cellW
                val hPx = shown.rowSpan * cellH
                val label = remember(host?.epoch, widget.id) { host?.label(widget.id, "Widget") ?: "Widget" }
                val limits = remember(host?.epoch, widget.id, r, grid) { host?.limits(widget.id, r, grid) }
                fun resizeBy(dc: Int, dr: Int): Boolean {
                    val l = limits ?: return false
                    val wanted = r.copy(colSpan = r.colSpan + dc, rowSpan = r.rowSpan + dr)
                    val next = WidgetLayout.clampResize(r, wanted, l, cols, rowCount)
                    return next != r && latest.onResize(widget, next)
                }
                val a11y = buildList {
                    add(CustomAccessibilityAction("Widget options") { latest.onMenu(widget); true })
                    if (limits != null) {
                        if (r.colSpan < limits.maxColumns) add(CustomAccessibilityAction("Make wider") { resizeBy(1, 0) })
                        if (r.colSpan > limits.minColumns) add(CustomAccessibilityAction("Make narrower") { resizeBy(-1, 0) })
                        if (r.rowSpan < limits.maxRows) add(CustomAccessibilityAction("Make taller") { resizeBy(0, 1) })
                        if (r.rowSpan > limits.minRows) add(CustomAccessibilityAction("Make shorter") { resizeBy(0, -1) })
                    }
                    add(CustomAccessibilityAction("Remove from Home") { latest.onRemove(widget); true })
                }
                val spoken = label + " widget, " + r.colSpan + " by " + r.rowSpan
                Box(
                    Modifier
                        .offset { IntOffset(left(shown).roundToInt(), top(shown).roundToInt()) }
                        .size(with(density) { wPx.toDp() }, with(density) { hPx.toDp() })
                        .graphicsLayer {
                            if (d != null) {
                                translationX = d.dx
                                translationY = d.dy
                                scaleX = 1.03f
                                scaleY = 1.03f
                                alpha = 0.9f
                            }
                        }
                        .padding(CardSpacing / 2)
                        .clip(RoundedCornerShape(CardCornerRadius))
                        .semantics {
                            contentDescription = spoken
                            customActions = a11y
                        },
                ) {
                    val view = remember(host?.epoch, widget.id) { host?.view(widget.id) }
                    if (view == null) {
                        MissingWidget(onMenu = { latest.onMenu(widget) })
                    } else {
                        val inset = with(density) { CardSpacing.toPx() }
                        val wDp = (wPx - inset) / density.density
                        val hDp = (hPx - inset) / density.density
                        LaunchedEffect(view, wDp, hDp) { view.reportSize(wDp, hDp) }
                        // A new view (the provider was updated) needs a new holder.
                        key(view) { AndroidView(
                            factory = { _ ->
                                (view.parent as? ViewGroup)?.removeView(view)
                                view
                            },
                            modifier = Modifier.fillMaxSize(),
                            update = { v ->
                                v.onDrag = { dx, dy, wx, wy ->
                                    if (drag == null) {
                                        latest.onDragging(true)
                                        trash?.active = true
                                    }
                                    drag = WidgetDrag(widget.id, dx, dy, wx, wy)
                                    trash?.over = trash?.contains(Offset(wx, wy)) == true
                                }
                                v.onRelease = { moved, cancel ->
                                    val last = drag
                                    drag = null
                                    trash?.active = false
                                    trash?.over = false
                                    latest.onDragging(false)
                                    when {
                                        cancel -> Unit
                                        !moved || last == null -> latest.onMenu(widget)
                                        trash?.contains(Offset(last.windowX, last.windowY)) == true -> latest.onRemove(widget)
                                        pages && last.windowX < layerLeft + edgePx -> latest.onEdge(widget, -1)
                                        pages && last.windowX > layerLeft + widthPx - edgePx -> latest.onEdge(widget, 1)
                                        else -> {
                                            val target = snapped(widget.rect, last)
                                            if (target != widget.rect) latest.onMove(widget, widget.page, target)
                                        }
                                    }
                                }
                            },
                        ) }
                    }
                }
                if (resizing == widget.id && limits != null) {
                    ResizeFrame(
                        r, limits, cols, rowCount, cellW, cellH, ::left, ::top,
                        onPreview = { next -> liveResize = if (next == r) null else widget.id to next },
                    ) { next ->
                        liveResize = null
                        if (next != r) latest.onResize(widget, next)
                    }
                }
            }
        }
    }
}

/** A placed widget whose app is gone (or not loaded): a card that still opens the menu, so it can be removed. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MissingWidget(onMenu: () -> Unit) {
    val surface = LocalSurface.current
    Box(
        Modifier
            .fillMaxSize()
            .background(surface.fill)
            .combinedClickable(onClick = onMenu, onLongClick = onMenu),
        contentAlignment = Alignment.Center,
    ) {
        Text("Widget unavailable", color = surface.contentMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(8.dp))
    }
}

/**
 * The resize handles of a widget covering [rect]: one in the middle of each edge it can move ([limits]),
 * dragged by whole cells. While a handle is dragged each new size is reported to [onPreview], so the widget
 * takes it live (#146); letting go asks [onCommit], a cancelled drag goes back to [rect].
 * The handles spring in when resizing starts, the dragged one grows into a short pill along its edge and
 * takes the accent colour, and the others step back a little; letting go springs it back (#146).
 * Grabbing a handle also dips it for a moment before it springs up, each snap to a new cell size gives the
 * dragged handle a small pulse along the drag, and letting go squashes it briefly before it settles, so
 * grabbing, snapping and releasing each have their own small bounce (#165). None of this plays when the
 * system has removed animations.
 */
@Composable
private fun ResizeFrame(
    rect: CellRect,
    limits: SpanLimits,
    columns: Int,
    rows: Int,
    cellW: Float,
    cellH: Float,
    left: (CellRect) -> Float,
    top: (CellRect) -> Float,
    onPreview: (CellRect) -> Unit,
    onCommit: (CellRect) -> Unit,
) {
    val density = LocalDensity.current
    var preview by remember(rect) { mutableStateOf(rect) }
    var activeEdge by remember(rect) { mutableStateOf<Int?>(null) }
    val commit by rememberUpdatedState(onCommit)
    val previewed by rememberUpdatedState(onPreview)
    val shape = RoundedCornerShape(CardCornerRadius)
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, Motion.ResizePop) }
    val accent = MaterialTheme.colorScheme.primary
    val motionOn = animationsEnabled
    val p = preview
    Box(
        Modifier
            .offset { IntOffset(left(p).roundToInt(), top(p).roundToInt()) }
            .size(with(density) { (p.colSpan * cellW).toDp() }, with(density) { (p.rowSpan * cellH).toDp() })
            .padding(CardSpacing / 4)
            .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
            .border(2.dp, if (activeEdge != null) accent else Color.White, shape),
    )
    val horizontal = limits.minColumns != limits.maxColumns
    val vertical = limits.minRows != limits.maxRows
    val half = with(density) { (HandleSize / 2).toPx() }
    // Edge: 0 left, 1 right, 2 top, 3 bottom.
    for (edge in 0..3) {
        if ((edge < 2 && !horizontal) || (edge >= 2 && !vertical)) continue
        val cx = when (edge) {
            0 -> left(p)
            1 -> left(p) + p.colSpan * cellW
            else -> left(p) + p.colSpan * cellW / 2
        }
        val cy = when (edge) {
            2 -> top(p)
            3 -> top(p) + p.rowSpan * cellH
            else -> top(p) + p.rowSpan * cellH / 2
        }
        val active = activeEdge == edge
        val target = ResizeHandleMotion.target(edge, activeEdge)
        // Grab and release: a spring that overshoots a little and settles (#165).
        val handleSpec = if (motionOn) Motion.ResizeHandleSpring else snap()
        val along by animateFloatAsState(target.along, animationSpec = handleSpec, label = "resizeHandleAlong")
        val across by animateFloatAsState(target.across, animationSpec = handleSpec, label = "resizeHandleAcross")
        // Grab dip: the handle presses in for a moment when it is grabbed, then springs up to its grabbed size.
        val grabDip = remember { Animatable(0f) }
        LaunchedEffect(active) {
            if (active && motionOn) {
                grabDip.snapTo(1f)
                grabDip.animateTo(0f, Motion.ResizeHandleSpring)
            } else {
                grabDip.snapTo(0f)
            }
        }
        // Snap pulse: each time the previewed size steps to another cell, the dragged handle pulses along the drag.
        val snapPulse = remember { Animatable(0f) }
        var pulsedPreview by remember { mutableStateOf(p) }
        LaunchedEffect(p) {
            val stepped = p != pulsedPreview
            pulsedPreview = p
            if (stepped && active && motionOn) {
                snapPulse.snapTo(1f)
                snapPulse.animateTo(0f, Motion.ResizeHandleSpring)
            }
        }
        // Release squash: letting go (or a cancelled drag) squashes the handle briefly before it settles at rest.
        val releaseSquash = remember { Animatable(0f) }
        var wasActive by remember { mutableStateOf(false) }
        LaunchedEffect(active) {
            val released = wasActive && !active
            wasActive = active
            if (released && motionOn) {
                releaseSquash.snapTo(1f)
                releaseSquash.animateTo(0f, Motion.ResizeHandleSpring)
            } else if (active) {
                releaseSquash.snapTo(0f)
            }
        }
        val tint by animateColorAsState(if (active) accent else Color.White, label = "resizeHandleTint")
        Box(
            Modifier
                .offset { IntOffset((cx - half).roundToInt(), (cy - half).roundToInt()) }
                .size(HandleSize)
                .graphicsLayer {
                    val shape = ResizeHandleMotion.drawn(
                        edge = edge,
                        along = along,
                        across = across,
                        appear = appear.value,
                        grabDip = grabDip.value,
                        snapPulse = if (active) snapPulse.value else 0f,
                        releaseSquash = releaseSquash.value,
                    )
                    scaleX = shape.scaleX
                    scaleY = shape.scaleY
                    alpha = appear.value.coerceIn(0f, 1f) * if (activeEdge != null && !active) 0.6f else 1f
                }
                .background(tint, CircleShape)
                .pointerInput(edge, rect, limits) {
                    var sum = Offset.Zero
                    detectDragGestures(
                        onDragStart = { sum = Offset.Zero; activeEdge = edge },
                        onDragEnd = {
                            activeEdge = null
                            val next = preview
                            // Back to the saved size; a size that is refused stays there, an accepted one arrives with it.
                            preview = rect
                            previewed(rect)
                            commit(next)
                        },
                        onDragCancel = {
                            activeEdge = null
                            preview = rect
                            previewed(rect)
                        },
                    ) { change, amount ->
                        change.consume()
                        sum += amount
                        val next = WidgetLayout.resizeDrag(rect, edge, sum.x, sum.y, cellW, cellH, limits, columns, rows)
                        if (next != preview) {
                            preview = next
                            previewed(next)
                        }
                    }
                },
        )
    }
}


/** The resting or grabbed shape of one resize handle, as scales along its edge and across it (along the drag). */
internal data class ResizeHandleTarget(val along: Float, val across: Float)

/** The scales a resize handle is drawn with, on the screen's x and y axes. */
internal data class ResizeHandleScale(val scaleX: Float, val scaleY: Float)

/**
 * How the widget resize handles change shape while resizing (#165): the grabbed handle becomes a short pill
 * along its edge, dips when grabbed, pulses along the drag on each cell snap, and squashes when let go.
 * Pure, so the shapes and the state changes are unit tested.
 */
internal object ResizeHandleMotion {
    /** The grabbed handle, along its edge and across it. */
    const val GRABBED_ALONG = 1.6f
    const val GRABBED_ACROSS = 1.3f

    /** The handles that are not being dragged, while another one is. */
    const val STEPPED_BACK = 0.8f

    /** How far the grab dip shrinks the grabbed handle, as a fraction of its size. */
    const val GRAB_DIP = 0.22f

    /** How far a cell snap stretches the dragged handle along the drag, as a fraction of its size. */
    const val SNAP_PULSE = 0.2f

    /** How far letting go squashes the handle, as a fraction of its size. */
    const val RELEASE_SQUASH = 0.16f

    /** Left and right edges (0, 1) run vertically; top and bottom edges (2, 3) run horizontally. */
    fun verticalEdge(edge: Int): Boolean = edge < 2

    /** The shape handle [edge] settles at while [activeEdge] (if any) is being dragged. */
    fun target(edge: Int, activeEdge: Int?): ResizeHandleTarget = when {
        activeEdge == edge -> ResizeHandleTarget(GRABBED_ALONG, GRABBED_ACROSS)
        activeEdge != null -> ResizeHandleTarget(STEPPED_BACK, STEPPED_BACK)
        else -> ResizeHandleTarget(1f, 1f)
    }

    /**
     * The drawn scales of handle [edge]: its current [along] and [across] scales, the appear progress
     * (0 to 1, starting at 40% size like #146), and the current grab dip, snap pulse and release squash
     * (each 1 at its peak, 0 at rest).
     */
    fun drawn(
        edge: Int,
        along: Float,
        across: Float,
        appear: Float,
        grabDip: Float,
        snapPulse: Float,
        releaseSquash: Float,
    ): ResizeHandleScale {
        val appearScale = 0.4f + 0.6f * appear
        val dip = 1f - GRAB_DIP * grabDip.coerceIn(0f, 1f)
        val squash = 1f - RELEASE_SQUASH * releaseSquash.coerceIn(0f, 1f)
        val pulse = SNAP_PULSE * snapPulse.coerceIn(0f, 1f)
        val a = along * appearScale * dip * squash
        val c = across * appearScale * dip * squash * (1f + pulse)
        return if (verticalEdge(edge)) ResizeHandleScale(scaleX = c, scaleY = a) else ResizeHandleScale(scaleX = a, scaleY = c)
    }
}

/** One widget offered by the picker, and the app it belongs to. */
private class PickerEntry(val info: AppWidgetProviderInfo, val label: String, val span: Pair<Int, Int>?)
private class PickerGroup(val packageName: String, val appLabel: String, val entries: List<PickerEntry>)

/**
 * The widget picker: every widget of the installed apps, grouped by app (A to Z), each with its preview
 * and the cells it takes on [grid]. Picking one starts the add flow.
 */
@Composable
internal fun WidgetPickerDialog(grid: WidgetGrid?, onPick: (AppWidgetProviderInfo) -> Unit, onDismiss: () -> Unit) {
    val host = LocalWidgetHost.current
    val context = LocalContext.current
    val groups by produceState<List<PickerGroup>?>(null, host) {
        value = withContext(Dispatchers.Default) {
            val pm = context.packageManager
            (host?.providers() ?: emptyList()).groupBy { it.provider.packageName }.map { (pkg, infos) ->
                val appLabel = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                PickerGroup(
                    pkg,
                    appLabel,
                    infos.map { info ->
                        PickerEntry(info, runCatching { info.loadLabel(pm) }.getOrNull() ?: appLabel, grid?.let { g -> host?.defaultSpan(info, g) })
                    }.sortedBy { it.label.lowercase() },
                )
            }.sortedBy { it.appLabel.lowercase() }
        }
    }
    val surface = LocalSurface.current
    val handedness = LocalHandedness.current
    LauncherDialog(onDismiss) {
        DialogTitle("Add a widget", alignEnd = true)
        val list = groups
        when {
            list == null -> Text("Loading widgets", color = surface.contentMuted, modifier = Modifier.padding(16.dp))
            list.isEmpty() -> Text("No app on this phone offers a widget.", color = surface.contentMuted, modifier = Modifier.padding(16.dp))
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp).padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
                for (group in list) {
                    item(key = "app:" + group.packageName) {
                        Text(
                            group.appLabel,
                            color = surface.contentMuted,
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = handedness.textAlign,
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    items(group.entries, key = { "w:" + it.info.provider.flattenToString() }) { entry ->
                        PickerRow(entry, handedness) { onPick(entry.info) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(entry: PickerEntry, handedness: Handedness, onClick: () -> Unit) {
    val context = LocalContext.current
    val surface = LocalSurface.current
    val preview by produceState<ImageBitmap?>(null, entry) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val d = entry.info.loadPreviewImage(context, 0) ?: entry.info.loadIcon(context, 0)
                d?.let {
                    val w = it.intrinsicWidth.takeIf { v -> v > 0 } ?: 96
                    val h = it.intrinsicHeight.takeIf { v -> v > 0 } ?: 96
                    val scale = minOf(1f, 256f / maxOf(w, h))
                    it.toBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1)).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val span = entry.span
    val sizeText = span?.let { it.first.toString() + " × " + it.second }
    val spoken = entry.label + (span?.let { ", " + it.first + " by " + it.second + " cells" } ?: "")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardCornerRadius))
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val image: @Composable () -> Unit = {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(CardInnerCornerRadius * 2)).background(surface.control), contentAlignment = Alignment.Center) {
                preview?.let { Image(it, contentDescription = null, modifier = Modifier.padding(4.dp).fillMaxSize()) }
            }
        }
        val text: @Composable () -> Unit = {
            Column(Modifier.weight(1f)) {
                Text(entry.label, color = surface.content, style = MaterialTheme.typography.bodyLarge, textAlign = handedness.textAlign, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                if (sizeText != null) Text(sizeText, color = surface.contentMuted, style = MaterialTheme.typography.bodySmall, textAlign = handedness.textAlign, modifier = Modifier.fillMaxWidth())
            }
        }
        // The name leads from the thumb's side and the preview sits at the edge, like the menus' rows and icons.
        if (handedness == Handedness.Right) { text(); image() } else { image(); text() }
    }
}

/**
 * The menu of a placed widget (press and hold it): Resize, the widget's own settings, and Remove. A choice
 * that doesn't apply to this widget stays tappable and says why.
 */
@Composable
internal fun WidgetMenuDialog(widget: HomeWidget, onResize: () -> Unit, onRemove: () -> Unit, dismiss: () -> Unit) {
    val host = LocalWidgetHost.current
    val context = LocalContext.current
    val label = host?.label(widget.id, "Widget") ?: "Widget"
    val resizable = host?.resizable(widget.id) == true
    val settings = host?.reconfigurable(widget.id) == true
    fun say(text: String) = android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()
    LauncherDialog(dismiss) {
        DialogTitle(label, alignEnd = true)
        Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            ActionRow(R.drawable.ic_tune, "Resize") {
                if (resizable) {
                    onResize()
                    dismiss()
                } else {
                    say("This widget can't be resized")
                }
            }
            ActionRow(R.drawable.ic_settings, "Widget settings") {
                if (settings) {
                    host?.reconfigure(widget.id)
                    dismiss()
                } else {
                    say("This widget has no settings to change")
                }
            }
            ActionRow(R.drawable.ic_delete, "Remove from Home") {
                onRemove()
                dismiss()
            }
        }
    }
}

/** What a home's widget layer does, for [surface]'s widgets: menus open as [setOverlay] overlays. */
internal fun widgetActionsFor(vm: AppListViewModel, surface: WidgetSurface, setOverlay: (Overlay?) -> Unit) = WidgetActions(
    onMenu = { setOverlay(Overlay.WidgetMenu(it.id)) },
    onMove = { widget, page, rect -> vm.moveWidget(widget, page, rect) },
    onResize = { widget, rect -> vm.resizeWidget(widget, rect) },
    onRemove = vm::removeWidget,
    onEdge = vm::moveWidgetToPage,
    onGrid = { vm.reportWidgetGrid(surface, it) },
    onResizeDone = vm::endWidgetResize,
)

/** The menu of the History and Minimal homes (press and hold an empty spot): change the wallpaper (#145). Widgets are Grid-only. */
@Composable
internal fun HistoryHomeMenuDialog(onWallpaper: () -> Unit, dismiss: () -> Unit) {
    LauncherDialog(dismiss) {
        DialogTitle("Home", alignEnd = true)
        Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            ActionRow(R.drawable.ic_image, "Wallpaper", onClick = onWallpaper)
        }
    }
}
