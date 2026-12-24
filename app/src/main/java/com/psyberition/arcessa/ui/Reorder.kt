package com.psyberition.arcessa.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.zIndex
import com.psyberition.arcessa.data.HoldGesture
import com.psyberition.arcessa.data.Reorder
import com.psyberition.arcessa.data.SlotRect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * Drag-and-drop reordering for a row or grid of slots, reusable by any layout (the favorites dock
 * today, a free-arranged home grid later). The pieces:
 *
 *  - [rememberReorderState]: one state per list, keyed by the items' keys, with what a tap, a
 *    long-press (without moving) and a finished drag do.
 *  - [reorderContainer]: goes on the one container that holds all the slots. It handles the whole
 *    gesture there, because a slot that moves under the finger would confuse its own touch handling.
 *  - [ReorderSlot]: wraps each slot's content. It reports its place, animates to its new place when
 *    the others shift, and while lifted follows the finger with a shadow.
 *
 * The container shows [ReorderState.shownKeys] in that order; during a drag that is a live preview.
 * Geometry is by slot number (drawing order), so mirrored or right-to-left layouts need no special
 * case: slots are found where they are drawn. The rules themselves live in [Reorder] and are tested.
 */

/** How much a picked-up slot grows, and how high its shadow is. */
private const val LIFT_SCALE = 1.08f

/** How much a slot grows once its hold registered and before the finger lifts or drags (#118). */
private const val HELD_SCALE = 0.04f
private val LiftShadow = 14.dp

/** The empty slots of a free grid: which keys are empty, and a fresh empty key (each one unique). */
class FreeSlots<K>(
    val isEmpty: (K) -> Boolean,
    val newEmpty: () -> K,
    /** Slots nothing may land in (cells a home widget covers, #139); they are neither empty nor movable. */
    val isBlocked: (K) -> Boolean = { false },
)

@Stable
class ReorderState<K : Any> internal constructor(
    private val scope: CoroutineScope,
    private var haptics: HapticFeedback,
    private var cancelMarginPx: Float,
) {
    // What the caller last handed in (updated on every composition).
    private var upstream: List<K> = emptyList()
    // Whether reordering is allowed by the caller at all (the mode), apart from having enough items to move.
    private var reorderable = false
    private val enabled: Boolean get() = reorderable && (upstream.size > 1 || (allowSingle && upstream.isNotEmpty()))

    /** Let a lone slot be picked up too (a list where dragging can also remove, like the home page). */
    var allowSingle = false

    /**
     * A slot can be picked up and dragged out of the list ([onDragReleased] takes it elsewhere, the dock onto
     * Home) even when the caller turned reordering off, as in a sorted dock (#90). A drop back in the list
     * then changes nothing.
     */
    var dragOutWhenDisabled = false
    internal val canLift: Boolean get() = enabled ||
        (dragOutWhenDisabled && !reorderable && (upstream.size > 1 || (allowSingle && upstream.isNotEmpty())))

    /**
     * Free placement (the Grid home): the keys are every slot of a fixed grid, and [FreeSlots.isEmpty] tells
     * the empty ones. A drag moves nothing else while it lasts: it only marks [targetSlot], and the drop
     * moves the item there, or swaps it with what is there. Null (the default) is a packed list that
     * reflows around the dragged slot.
     */
    var free: FreeSlots<K>? = null

    /**
     * With [free] placement: while a slot from this list hovers over another item, the items between insert-shift
     * to preview the insert a drop makes (#126, the dock; #95 previewed a swap). Nothing is saved until the drop.
     * A drop onto another item then inserts too, and so does a Move action.
     */
    var previewSwap = false

    /**
     * With [free] placement (#143, Home folders): whether the lifted key let go over the item [onto] goes into
     * it instead of swapping. While it hovers over such an item, that item's slot is the target.
     */
    var canDropOnto: ((dragged: K, onto: K) -> Boolean)? = null

    /** Takes a key dropped onto an item [canDropOnto] accepts. The key then leaves this list (its slot left empty). */
    var onDropOnto: ((dragged: K, onto: K) -> Unit)? = null

    /**
     * With [canDropOnto] (#143 review): whether letting go over [onto] takes the dragged key only after a dwell
     * over its center (an app over another app: makes a folder), instead of at once (over a folder: goes in).
     * Without a dwell, or on the edge, the drop is the usual swap or insert.
     */
    var dropOntoNeedsDwell: ((onto: K) -> Boolean)? = null

    /** The slot showing the folder-preview ring: a folder under the dragged app, or an app whose center was dwelled on. */
    var folderPreviewSlot by mutableStateOf<Int?>(null)
        private set

    private var dwellSlot: Int? = null
    private var dwellSince = 0L
    private var dwellInCenter = false
    private var dwellJob: Job? = null

    private fun clearDwell() {
        dwellJob?.cancel()
        dwellJob = null
        dwellSlot = null
        dwellInCenter = false
        folderPreviewSlot = null
    }

    /** Tracks the dragged [key] over slot [target] at [point]; arms folder creation after the dwell in the center. */
    private fun trackDwell(slots: FreeSlots<K>, key: K, target: Int?, point: Offset) {
        val onto = target?.let { original.getOrNull(it) }
        if (onto == null || !acceptsOnto(key, onto, slots)) {
            clearDwell()
            return
        }
        if (dropOntoNeedsDwell?.invoke(onto) != true) {
            // Over a folder: goes in on release, ring at once.
            dwellJob?.cancel()
            dwellJob = null
            dwellSlot = null
            folderPreviewSlot = target
            return
        }
        val rect = slotRect(target!!)
        val center = rect != null && com.psyberition.arcessa.data.HomeFolders.inCenterZone(
            point.x, point.y, rect.left, rect.top, rect.right, rect.bottom,
        )
        if (!center) {
            clearDwell()
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (dwellSlot != target || !dwellInCenter) {
            dwellJob?.cancel()
            dwellSlot = target
            dwellSince = now
            dwellInCenter = true
            folderPreviewSlot = null
            val slot = target
            dwellJob = scope.launch {
                kotlinx.coroutines.delay(com.psyberition.arcessa.data.HomeFolders.FOLDER_DWELL_MS)
                if (dwellSlot == slot && dwellInCenter && lifted != null) {
                    folderPreviewSlot = slot
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
        }
    }

    /** Whether letting go now over [onto] (slot [target]) puts the dragged key into it or makes a folder. */
    private fun dwellSatisfied(onto: K, target: Int): Boolean {
        if (dropOntoNeedsDwell?.invoke(onto) != true) return true
        if (dwellSlot != target || !dwellInCenter) return false
        return com.psyberition.arcessa.data.HomeFolders.createsFolder(true, android.os.SystemClock.uptimeMillis() - dwellSince)
    }

    private fun acceptsOnto(key: K, onto: K, slots: FreeSlots<K>): Boolean =
        onto != key && !slots.isEmpty(onto) && canDropOnto?.invoke(key, onto) == true

    /** While dragging with [free] placement: the slot the item would land in, or null (outside, or no room). */
    var targetSlot by mutableStateOf<Int?>(null)
        private set

    /**
     * What a drag that ends outside the list does with the lifted key. Null (the default) cancels the
     * move; set, the key is handed over (for example to be removed) and the preview drops it at once.
     */
    var onDropOutside: ((K) -> Unit)? = null

    /** Whether a drag at a point (container coordinates, container size) counts as outside; null = beyond the cancel margin. */
    var outsideTest: ((Offset, IntSize) -> Boolean)? = null

    /**
     * Told where the finger is (window coordinates) whenever a slot dragged from this list moves, so another
     * list (the Home grid, for a dock favorite) can show where it would land.
     */
    var onDragMoved: ((Offset) -> Unit)? = null

    /**
     * Asked when a slot dragged from this list is put down ([cancel] when the gesture was cut short), before
     * this list decides. True when somewhere else took it: the slot leaves this list, its place left empty.
     */
    var onDragReleased: ((cancel: Boolean) -> Boolean)? = null

    /** The lifted slot stays fully visible outside the list: it is over somewhere else that takes it. */
    var outsideAccepted: () -> Boolean = { false }

    /** The lifted slot isn't drawn here: it is drawn somewhere else while it is carried there. */
    var hideLifted: () -> Boolean = { false }

    /**
     * Asked while a slot dragged from this list moves and when it is put down, with the finger in window
     * coordinates ([release] true on the drop, [cancel] when the gesture was cut short). True when another
     * place under the finger takes it (a Home item over the dock): it is never "outside" there, so a drop
     * there never removes it, and on a drop that place decides. Null (the default) for lists without one.
     */
    var otherTarget: ((windowPoint: Offset, release: Boolean, cancel: Boolean) -> Boolean)? = null

    private fun overOtherTarget(point: Offset): Boolean =
        otherTarget?.let { other -> toWindow(point)?.let { other(it, false, false) } } == true

    /** The slot a free drag would land in: [targetSlot], unless a drag from outside ended over a spot with no room. */
    fun landingSlot(): Int? = targetSlot

    // A drag that came from outside the list (see [beginExternal]), and its last place on the window.
    private var external = false
    private var externalWindowPoint: Offset? = null
    private var onReorder: (List<K>) -> Unit = {}
    private var onClick: (K) -> Unit = {}
    private var onLongClick: (K) -> Unit = {}
    private var onBlocked: () -> Unit = {}

    // The live preview and the lifted slot.
    private var order by mutableStateOf<List<K>?>(null)
    private var original: List<K> = emptyList()
    private var lifted by mutableStateOf<K?>(null)
    private var pointer by mutableStateOf(Offset.Zero)
    private var grab = Offset.Zero
    private var outside by mutableStateOf(false)
    var pressedKey by mutableStateOf<K?>(null)
        private set

    /** The slot whose hold registered and whose finger is still down without dragging (#118). */
    private var heldKey by mutableStateOf<K?>(null)

    // A finished drag: shown until the caller's list catches up with it, and the slot easing home.
    private var pending: List<K>? = null
    private var pendingBase: List<K>? = null
    private var settleKey by mutableStateOf<K?>(null)
    private var settleOffset by mutableStateOf(Offset.Zero)
    private var settleJob: Job? = null
    // The slot the user just put down inside the list: it takes its new place at once (see [Reorder.snapsIntoPlace]).
    private var droppedKey by mutableStateOf<K?>(null)
    /** What the last [drop] decided (see [Reorder.release]); for tests of the release path. */
    internal var lastRelease: Reorder.Release? = null
        private set
    internal val settlingKeyForTest: K? get() = settleKey

    /** Picks [key] up without a layout, so a unit test can drive [drop]. */
    internal fun liftForTest(key: K, outside: Boolean) {
        original = shownKeys
        order = original
        lifted = key
        this.outside = outside
    }

    /** A free-placement drag of [key] held over slot [target], so a unit test can drive [drop]. */
    internal fun liftFreeForTest(key: K, target: Int?) {
        original = shownKeys
        order = original
        lifted = key
        outside = false
        targetSlot = target
    }

    // Where the slots are, read live from their layout coordinates and measured from the container's
    // top-left corner (the same space as the container's pointer positions), so a moving screen or an
    // animating ancestor never leaves stale numbers behind. Slots are numbered in drawing order.
    private val slotCoords = HashMap<Int, LayoutCoordinates>()
    private var containerCoords: LayoutCoordinates? = null

    internal fun update(
        keys: List<K>,
        enabled: Boolean,
        haptics: HapticFeedback,
        cancelMarginPx: Float,
        onReorder: (List<K>) -> Unit,
        onClick: (K) -> Unit,
        onLongClick: (K) -> Unit,
        onBlocked: () -> Unit,
    ) {
        upstream = keys
        reorderable = enabled
        this.haptics = haptics
        this.cancelMarginPx = cancelMarginPx
        this.onReorder = onReorder
        this.onClick = onClick
        this.onLongClick = onLongClick
        this.onBlocked = onBlocked
        if (pendingBase != null && keys != pendingBase) {
            pending = null
            pendingBase = null
        }
        for (stale in slotCoords.keys.filter { it >= shownKeys.size }) slotCoords.remove(stale)
    }

    /**
     * Adds [extra] slots at the end of the live drag order, so a temporary dock page can take a drop (#192).
     * Does nothing when those keys are already there.
     */
    fun appendSlots(extra: List<K>) {
        if (extra.isEmpty()) return
        if (original.takeLast(extra.size) == extra) return
        original = original + extra
        order = (order ?: original.dropLast(extra.size)) + extra
    }

    /**
     * Drops the last [count] slots of the live drag order, when a temporary dock page is left without a drop (#192).
     */
    fun dropTrailingSlots(count: Int) {
        if (count <= 0) return
        if (original.size >= count) original = original.dropLast(count)
        order = order?.let { if (it.size >= count) it.dropLast(count) else it }
    }

    /** Adds [extra] slots at the start of the live drag order, for a temporary page before the first (#192). */
    fun prependSlots(extra: List<K>) {
        if (extra.isEmpty()) return
        if (original.take(extra.size) == extra) return
        original = extra + original
        order = extra + (order ?: original.drop(extra.size))
    }

    /** Drops the first [count] slots of the live drag order, when a leading temporary page is left unused (#192). */
    fun dropLeadingSlots(count: Int) {
        if (count <= 0) return
        if (original.size >= count) original = original.drop(count)
        order = order?.let { if (it.size >= count) it.drop(count) else it }
    }

    /** The keys in the order to draw them: the live preview while dragging, otherwise the caller's own list. */
    val shownKeys: List<K> get() = order ?: pending ?: upstream

    /** True while a slot is picked up or still settling into place, so the list can be drawn above its neighbours. */
    val isBusy: Boolean get() = lifted != null || settleKey != null

    /** The key being dragged, if any. */
    val liftedKey: K? get() = lifted

    /** True while the dragged slot is over a place where letting go drops it outside the list. */
    val isDraggingOutside: Boolean get() = lifted != null && outside

    /** True while the dragged slot came from outside the list. */
    val isExternalDrag: Boolean get() = external && lifted != null

    /**
     * Starts dragging [key] in from outside the list (for example a search result onto the home page),
     * with the finger at [windowPoint] (window coordinates). A key not in the list yet gets a slot that
     * follows the finger; letting go inside the list hands the new order to onReorder, outside cancels.
     * Works whenever the list is enabled, also while it is empty. False if it can't start now.
     */
    fun beginExternal(key: K, windowPoint: Offset): Boolean {
        if (!reorderable || lifted != null) return false
        settleJob?.cancel()
        settleKey = null
        droppedKey = null
        external = true
        original = shownKeys
        lifted = key
        outside = true
        order = if (key in original) original else original + key
        externalWindowPoint = windowPoint
        moveExternal(windowPoint)
        return true
    }

    /** The finger of an external drag moved to [windowPoint] (window coordinates). */
    fun moveExternal(windowPoint: Offset) {
        if (!external) return
        externalWindowPoint = windowPoint
        val container = containerCoords?.takeIf { it.isAttached } ?: return
        dragTo(container.windowToLocal(windowPoint))
    }

    /** Ends an external drag: keeps the previewed place, or cancels when [cancel] or it ended outside. */
    fun endExternal(cancel: Boolean) {
        if (external) drop(cancel)
    }

    /** True when [key] is the slot being dragged. */
    fun isLifted(key: K): Boolean = lifted == key

    /**
     * Where slot number [index] is laid out, in window coordinates (without the drag offset), or null while it
     * isn't laid out. For drawing a dragged card somewhere else, above everything.
     */
    /** Where the lifted slot's top-left is drawn now (container coordinates), or null while nothing is lifted. */
    internal val liftedTopLeft: Offset?
        get() {
            val key = lifted ?: return null
            val rect = slotRect(shownKeys.indexOf(key)) ?: return null
            return if (external) pointer - Offset(rect.centerX, rect.centerY) + Offset(rect.left, rect.top)
            else pointer - grab
        }

    internal fun slotBoundsInWindow(index: Int): androidx.compose.ui.geometry.Rect? {
        val slot = slotCoords[index]?.takeIf { it.isAttached } ?: return null
        val o = slot.localToWindow(Offset.Zero)
        return androidx.compose.ui.geometry.Rect(o, androidx.compose.ui.geometry.Size(slot.size.width.toFloat(), slot.size.height.toFloat()))
    }

    /** Where the finger of a drag is (container coordinates), or null while nothing is lifted. */
    val dragPoint: Offset? get() = if (lifted != null) pointer else null

    /** The container's size, once it is laid out. */
    val containerSize: IntSize? get() = containerCoords?.takeIf { it.isAttached }?.size

    /** [point] (container coordinates) in window coordinates, or null while the container isn't laid out. */
    fun toWindow(point: Offset): Offset? = containerCoords?.takeIf { it.isAttached }?.localToWindow(point)

    // A drag handed over to someone else (see [handOff]): where the finger's moves and the end go.
    private var handOff: HandOff? = null

    private class HandOff(val move: (Offset) -> Unit, val end: (cancel: Boolean) -> Boolean)

    /** True while the gesture that began here carries a drag that was handed over (see [handOff]). */
    val isHandedOff: Boolean get() = handOff != null

    /**
     * Hands the slot being dragged (not one dragged in from outside) over to someone else, for example
     * the home page next door when the finger rests on the screen edge. The slot leaves this list's
     * preview, and from then on the finger's moves go to [move] (window coordinates) and the end of the
     * gesture to [end], which says whether the slot landed there. If it didn't, it shows here again.
     * Returns the key handed over, or null when nothing (or an outside slot) is being dragged.
     */
    fun handOff(move: (windowPoint: Offset) -> Unit, end: (cancel: Boolean) -> Boolean): K? {
        val key = lifted ?: return null
        if (external) return null
        settleJob?.cancel()
        settleKey = null
        droppedKey = null
        lifted = null
        order = null
        outside = false
        targetSlot = null
        pending = without(key)
        pendingBase = upstream
        handOff = HandOff(move, end)
        return key
    }

    /** The drag started from the menu (#92): close the menu that the long-press opened. */
    var onMenuInterrupted: (() -> Unit)? = null

    /** Whether reordering by drag is on at all. */
    val canReorder: Boolean get() = enabled

    /** Moves [key] by [delta] places (the accessibility alternative to dragging). False if it can't move that way. */
    fun moveBy(key: K, delta: Int): Boolean {
        if (!enabled) return false
        // A Move action is not the user's drop: every slot it moves, even one dropped earlier, eases.
        droppedKey = null
        val list = shownKeys
        val from = list.indexOf(key)
        val to = from + delta
        if (from < 0 || to !in list.indices) return false
        // Free placement: into the slot; other free grids swap with what is there; nothing else moves.
        // The dock inserts and shifts (#126); other free grids swap with what is there; nothing else moves.
        val freeSlots = free
        commit(
            when {
                freeSlots != null && previewSwap -> Reorder.insertShift(list, from, to, freeSlots.isEmpty)
                freeSlots != null -> Reorder.swap(list, from, to)
                else -> Reorder.move(list, from, to)
            },
        )
        return true
    }

    internal fun reportSlot(index: Int, coords: LayoutCoordinates) {
        slotCoords[index] = coords
    }

    internal fun reportContainer(coords: LayoutCoordinates) {
        containerCoords = coords
        // An external drag that began before the list was laid out finds its place now.
        if (external && lifted != null) externalWindowPoint?.let { dragTo(coords.windowToLocal(it)) }
    }

    private fun slotRect(index: Int): SlotRect? {
        val container = containerCoords?.takeIf { it.isAttached } ?: return null
        val slot = slotCoords[index]?.takeIf { it.isAttached } ?: return null
        val p = container.localPositionOf(slot, Offset.Zero)
        return SlotRect(p.x, p.y, p.x + slot.size.width, p.y + slot.size.height)
    }

    private fun slotList(count: Int = shownKeys.size): List<SlotRect>? {
        val rects = (0 until count).map { slotRect(it) ?: return null }
        return rects
    }

    /** The slot (by number) a point (container coordinates) is over or nearest to, if the slots are laid out. */
    internal fun slotAtPoint(point: Offset): Int? = slotList()?.let { Reorder.slotAt(point.x, point.y, it) }

    /** The key of the slot under [point] (in container coordinates), if the point is really inside one. */
    internal fun keyAt(point: Offset): K? {
        val rects = slotList() ?: return null
        val key = Reorder.slotHit(point.x, point.y, rects)?.let(shownKeys::getOrNull) ?: return null
        // An empty slot of a free grid is not an item: pressing it is pressing the page.
        return key.takeUnless { free?.isEmpty?.invoke(it) == true }
    }

    internal fun press(key: K?) {
        pressedKey = key
        if (key == null) heldKey = null
    }

    /** The hold registered on [key]: the cue until the finger lifts or the drag starts (#118). */
    internal fun holdRegistered(key: K) {
        heldKey = key
    }

    internal fun isHeld(key: K): Boolean = heldKey == key

    internal fun tap(key: K) = onClick(key)

    internal fun longPress(key: K) = onLongClick(key)

    internal fun pickUp(key: K, point: Offset) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        if (!canLift) return
        val index = shownKeys.indexOf(key)
        val rect = slotRect(index) ?: return
        settleJob?.cancel()
        settleKey = null
        droppedKey = null
        original = shownKeys
        order = original
        lifted = key
        outside = false
        pointer = point
        grab = point - Offset(rect.left, rect.top)
    }

    /** Whether a drag that can't reorder should tell the user why: only when the caller turned reordering off. */
    internal val blockedByCaller: Boolean get() = !reorderable

    internal fun blocked() = onBlocked()

    internal fun dragTo(point: Offset) {
        handOff?.let { carried ->
            toWindow(point)?.let(carried.move)
            return
        }
        val key = lifted ?: return
        val container = containerCoords?.takeIf { it.isAttached } ?: return
        pointer = point
        if (!external) toWindow(point)?.let { window -> onDragMoved?.invoke(window) }
        val away = outsideTest?.invoke(point, container.size) ?: Reorder.isOutside(
            point.x, point.y, 0f, 0f, container.size.width.toFloat(), container.size.height.toFloat(), cancelMarginPx,
        )
        val previous = order
        if (!external && otherTarget != null && overOtherTarget(point)) {
            // Over another place that takes it (the dock): this list's preview goes back to how it was.
            if (order != original) order = original
            targetSlot = null
            clearDwell()
            outside = false
            return
        }
        free?.let { slots ->
            // Free placement: nothing moves while dragging; only the slot it would land in is marked.
            // Only the grid's own slots: a key new to the page trails past them in [shownKeys], and its slot
            // isn't laid out until the next frame. Waiting for it kept a new item from ever finding its
            // place in the same event that started the drag (a dock favorite never showed Home's grid).
            val rects = slotList(original.size) ?: return
            val over = if (away) null else Reorder.slotAt(point.x, point.y, rects)
            val target = over?.let { freeTarget(slots, key, it) }
            if (order == null) order = if (key in original) original else original + key
            if (previewSwap && !external && enabled) {
                order = Reorder.insertPreview(original, original.indexOf(key), target, slots.isEmpty)
            }
            outside = away || (external && target == null)
            trackDwell(slots, key, if (away) null else target, point)
            if (target != targetSlot) {
                targetSlot = target
                if (target != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            return
        }
        // Away from the list the preview goes back to how it was, showing that a drop there cancels.
        val next = if (external) {
            externalPreview(key, point, away) ?: return
        } else if (away) {
            original
        } else {
            val target = Reorder.slotAt(point.x, point.y, slotList() ?: return) ?: return
            Reorder.move(original, original.indexOf(key), target)
        }
        outside = away
        if (next != previous) {
            order = next
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    /**
     * Where a free drag over slot [over] lands: that slot when it is empty or holds an item already on
     * this page (they swap); for an item new to the page, the empty slot nearest to it, or null when
     * there is none.
     */
    private fun freeTarget(slots: FreeSlots<K>, key: K, over: Int): Int? {
        val list = original
        if (slots.isBlocked(list[over])) {
            // Over a widget: an item of this page stays where it was; one new to the page takes the nearest empty slot.
            if (key in list) return null
        } else if (key in list || slots.isEmpty(list[over]) || acceptsOnto(key, list[over], slots)) {
            return over
        }
        val rects = slotList(original.size) ?: return null
        val centre = rects[over]
        return list.indices.filter { slots.isEmpty(list[it]) }.minByOrNull { i ->
            val dx = rects[i].centerX - centre.centerX
            val dy = rects[i].centerY - centre.centerY
            dx * dx + dy * dy
        }
    }

    /**
     * An external drag's preview: [key] at the slot under [point], or when [away] the list as it was
     * (a new key trailing at the end, so it still follows the finger). Null while a slot isn't laid out yet.
     */
    private fun externalPreview(key: K, point: Offset, away: Boolean): List<K>? {
        val base = original.filter { it != key } + key
        if (away) return if (key in original) original else base
        val target = Reorder.slotAt(point.x, point.y, slotList() ?: return null) ?: return null
        return Reorder.move(base, base.lastIndex, target.coerceAtMost(base.lastIndex))
    }

    /** Puts the lifted slot down: keeps the previewed order, or drops it when [cancel] or it ended outside. */
    internal fun drop(cancel: Boolean = false) {
        handOff?.let { carried ->
            handOff = null
            // Not taken where it went: the slot shows in its old place again.
            if (!carried.end(cancel)) {
                pending = null
                pendingBase = null
            }
            return
        }
        val key = lifted ?: return
        val other = otherTarget
        if (other != null && !external && toWindow(pointer)?.let { other(it, true, cancel) } == true) {
            // Taken by the other place (moved to the dock): it leaves this list, its slot left empty.
            lifted = null
            order = null
            outside = false
            targetSlot = null
            settleJob?.cancel()
            settleKey = null
            pending = without(key)
            pendingBase = upstream
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            return
        }
        val released = onDragReleased
        if (released != null && !external && released(cancel)) {
            // Taken somewhere else (a dock favorite dropped on Home): it leaves this list, its slot left empty.
            lifted = null
            order = null
            outside = false
            targetSlot = null
            settleJob?.cancel()
            settleKey = null
            pending = without(key)
            pendingBase = upstream
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            return
        }
        val wasExternal = external
        external = false
        externalWindowPoint = null
        val dropOutside = onDropOutside
        // Decided before anything below resets [outside] (issue #47 review).
        val release = Reorder.release(cancel, outside, wasExternal, dropOutside != null)
        lastRelease = release
        if (release == Reorder.Release.REMOVE && dropOutside != null) {
            // Let go outside a list that removes on drop: the slot leaves at once.
            lifted = null
            order = null
            outside = false
            targetSlot = null
            pending = without(key)
            pendingBase = upstream
            dropOutside(key)
            haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            return
        }
        val target = targetSlot
        targetSlot = null
        val slots = free
        // Let go over an item that takes it (#143): a folder takes it, another app only after a dwell over its
        // center; otherwise it swaps (or inserts) as usual, and no folder is made.
        val onto = if (slots != null && target != null && !cancel && !outside && enabled) {
            original.getOrNull(target)?.takeIf { acceptsOnto(key, it, slots) && dwellSatisfied(it, target) }
        } else null
        clearDwell()
        val intoOther = onDropOnto
        if (onto != null && intoOther != null) {
            lifted = null
            order = null
            outside = false
            settleJob?.cancel()
            settleKey = null
            if (key in original) commit(without(key)) else {
                pending = null
                haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
            }
            intoOther(key, onto)
            return
        }
        val final = when {
            cancel || outside || !enabled -> original
            // Never overwrites an item: one already on the grid moves, a displaced one is relocated (#90).
            // The dock (#126): an item already in it inserts at the target and shifts the ones between.
            slots != null && previewSwap && !wasExternal && target != null && key in original ->
                Reorder.insertShift(original, original.indexOf(key), target, slots.isEmpty)
            slots != null -> target?.let { Reorder.placeFree(original, key, it, slots.isEmpty, slotDistance()) } ?: original
            else -> order ?: original
        }
        val index = final.indexOf(key)
        // Where the slot is drawn now, relative to where it belongs: it eases home from there.
        val residual = liftOffset(key, index)
        lifted = null
        order = null
        outside = false
        if (final != original) commit(final) else pending = null
        if (index >= 0) {
            if (release == Reorder.Release.SETTLE_BACK) {
                settle(key, residual)
            } else {
                // Put down by the user: no settle from the finger, and no ease from its old slot.
                settleJob?.cancel()
                settleKey = null
                markDropped(key)
            }
        }
    }

    /**
     * Remembers [key] as just dropped. It stays so until the next drag or Move action starts (see [pickUp],
     * [beginExternal], [handOff], [moveBy]), not just for the frames that lay the drop out: the store catches up
     * with a drop later, and in a Dynamic dock that can re-lay the rows out, which must not animate the item
     * the user put down (#87).
     */
    private fun markDropped(key: K) {
        droppedKey = key
    }

    /** True when [key] takes its place without easing: it is lifted, or the user just dropped it. */
    internal fun snapsIntoPlace(key: K): Boolean = Reorder.snapsIntoPlace(key, lifted, droppedKey)

    /** How far apart two slots are on screen (centre to centre), or in the list while they aren't laid out. */
    private fun slotDistance(): (Int, Int) -> Float {
        val rects = slotList(original.size) ?: return { a, b -> kotlin.math.abs(a - b).toFloat() }
        return { a, b ->
            val dx = rects[a].centerX - rects[b].centerX
            val dy = rects[a].centerY - rects[b].centerY
            dx * dx + dy * dy
        }
    }

    /** The list as it was without [key]: a packed list closes the gap, a free grid leaves the slot empty. */
    private fun without(key: K): List<K> {
        val slots = free ?: return original.filter { it != key }
        return original.map { if (it == key) slots.newEmpty() else it }
    }

    private fun commit(newOrder: List<K>) {
        pending = newOrder
        pendingBase = upstream
        onReorder(newOrder)
        haptics.performHapticFeedback(HapticFeedbackType.GestureEnd)
    }

    private fun settle(key: K, from: Offset) {
        settleJob?.cancel()
        settleKey = key
        settleOffset = from
        settleJob = scope.launch {
            animate(Offset.VectorConverter, from, Offset.Zero, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                settleOffset = value
            }
            settleKey = null
        }
    }

    /** The distance [key], drawn at slot number [index], is from its slot: the drag, or the settling after it. */
    internal fun liftOffset(key: K, index: Int): Offset = when (key) {
        lifted -> {
            val rect = slotRect(index)
            when {
                rect == null -> Offset.Zero
                // Dragged in from outside: the slot is centred under the finger.
                external -> pointer - Offset(rect.centerX, rect.centerY)
                else -> pointer - grab - Offset(rect.left, rect.top)
            }
        }
        settleKey -> settleOffset
        else -> Offset.Zero
    }

    internal fun isSettling(key: K): Boolean = key == settleKey

    internal fun isOutsideNow(): Boolean = outside
}

/**
 * The state of one reorderable list. [keys] are the items' keys in the order they are drawn;
 * [onReorder] receives them in the new order when a drag ends inside the list or an accessibility
 * action moves one. A tap calls [onClick]; pressing and holding without moving calls [onLongClick]
 * when the finger lifts (a lifted slot and a menu can't both be on screen). [enabled] false turns
 * dragging off: taps and long-presses still work, and [onBlocked] is called when a drag is tried.
 */
@Composable
fun <K : Any> rememberReorderState(
    keys: List<K>,
    enabled: Boolean,
    onReorder: (List<K>) -> Unit,
    onClick: (K) -> Unit,
    onLongClick: (K) -> Unit,
    onBlocked: () -> Unit = {},
    cancelMargin: Dp = 48.dp,
): ReorderState<K> {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val marginPx = with(LocalDensity.current) { cancelMargin.toPx() }
    val state = remember { ReorderState<K>(scope, haptics, marginPx) }
    state.update(keys, enabled, haptics, marginPx, onReorder, onClick, onLongClick, onBlocked)
    return state
}

private enum class FirstPhase { Tap, Cancelled }

/** Puts the whole gesture on the container: tap, press-and-hold (menu), or pick up and drag. */
fun <K : Any> Modifier.reorderContainer(state: ReorderState<K>): Modifier =
    this
        .onGloballyPositioned { state.reportContainer(it) }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val origin = down.position
                val key = state.keyAt(down.position)
                if (key != null) {
                    state.press(key)
                    try {
                        gesture(state, down.id, origin, key)
                    } finally {
                        state.press(null)
                        // A gesture cut short (the list changed, the pointer was lost) puts a lifted slot back.
                        state.drop(cancel = true)
                    }
                }
            }
        }

private suspend fun <K : Any> AwaitPointerEventScope.gesture(
    state: ReorderState<K>,
    id: PointerId,
    start: Offset,
    key: K,
) {
    val slop = viewConfiguration.touchSlop
    fun PointerInputChange.far() = (position - start).getDistance() > slop

    // Until the long-press time: a lift of the finger is a tap; sliding away is not ours.
    val first = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        var result: FirstPhase? = null
        while (result == null) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == id }
            result = when {
                change == null || change.isConsumed -> FirstPhase.Cancelled
                !change.pressed -> FirstPhase.Tap.also { change.consume() }
                change.far() -> FirstPhase.Cancelled
                else -> null
            }
        }
        result
    }
    when (first) {
        FirstPhase.Tap -> { state.tap(key); return }
        FirstPhase.Cancelled -> return
        null -> Unit
    }

    // Held long enough: the hold registers and the slot lifts as the cue; the menu waits for the release (#118).
    val hold = HoldGesture()
    hold.holdReached()
    state.pickUp(key, start)
    state.holdRegistered(key)
    fun apply(action: HoldGesture.Action, position: Offset) {
        when (action) {
            HoldGesture.Action.SHOW_MENU -> {
                // Let go without moving past the slop: the lift ends and the menu opens.
                state.drop(cancel = true)
                state.longPress(key)
            }
            HoldGesture.Action.START_DRAG -> {
                // Moved past the slop: the drag goes on from here, with no menu shown.
                if (!state.canReorder && !state.dragOutWhenDisabled && state.blockedByCaller) state.blocked()
                if (state.canLift) state.dragTo(position)
            }
            HoldGesture.Action.DRAG_TO -> if (state.canLift || state.isHandedOff) state.dragTo(position)
            HoldGesture.Action.DROP -> state.drop()
            HoldGesture.Action.CANCEL_DROP -> state.drop(cancel = true)
            else -> Unit
        }
    }
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == id }
            if (change == null) {
                apply(hold.cancelled(), Offset.Zero)
                return
            }
            if (!change.pressed) {
                change.consume()
                apply(hold.released(), change.position)
                return
            }
            val action = hold.moved(change.far())
            apply(action, change.position)
            if (hold.phase == HoldGesture.Phase.DRAGGING) change.consume()
        }
    } finally {
        MenuHold.fingerDown = false
    }
}

/**
 * One slot of a reorderable list at drawing position [index]: [content] sits in a box that follows
 * the reorder. Put your own size, clip and background in [modifier]; they lift together. [shape] is
 * the slot's outline, used for the drag shadow. [label] is spoken by screen readers; [onClick] and
 * [onLongClick] are what their double-tap and long-press do. [moveActions] adds the accessibility
 * alternatives to dragging (for example "Move left").
 */
@Composable
fun <K : Any> ReorderSlot(
    state: ReorderState<K>,
    key: K,
    index: Int,
    shape: Shape,
    label: String,
    modifier: Modifier = Modifier,
    moveActions: List<CustomAccessibilityAction> = emptyList(),
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val lifted = state.isLifted(key)
    val busy = lifted || state.isSettling(key)
    val lift by animateFloatAsState(if (lifted) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "lift")
    val pressed = state.pressedKey == key && !lifted
    // The hold registered: the slot grows a little, so the user knows they can drag or release for the menu (#118).
    val held by animateFloatAsState(if (state.isHeld(key) && !lifted) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "held")
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "press")
    val placement = rememberPlacementAnimation()
    Box(
        modifier = Modifier
            // The lifted (or settling) slot above everything; a slot easing to a new place (the one a swap
            // displaced) above the rest, the dropped one included, so it is seen sliding the whole way (#87).
            .zIndex(
                when {
                    busy -> 2f
                    placement.isMoving -> 1f
                    else -> 0f
                },
            )
            .onPlaced { coords -> state.reportSlot(index, coords) }
            .then(with(placement) { Modifier.animate(snap = { state.snapsIntoPlace(key) }) })
            .graphicsLayer {
                val move = state.liftOffset(key, index)
                translationX = move.x
                translationY = move.y
                val scale = 1f + (LIFT_SCALE - 1f) * lift - 0.05f * press * (1f - held) + HELD_SCALE * held
                scaleX = scale
                scaleY = scale
                alpha = when {
                    lifted && state.hideLifted() -> 0f
                    lifted && state.isOutsideNow() && !state.outsideAccepted() -> 0.6f
                    else -> 1f
                }
                shadowElevation = LiftShadow.toPx() * lift
                this.shape = shape
                clip = false
            }
            .then(modifier)
            .semantics(mergeDescendants = false) {
                contentDescription = label
                role = Role.Button
                onClick { state.tap(key); true }
                onLongClick { state.longPress(key); true }
                if (moveActions.isNotEmpty()) customActions = moveActions
            },
        contentAlignment = contentAlignment,
        content = content,
    )
}

/**
 * Eases a slot to its new place when the others shift around it, instead of jumping. [snap] true (the slot is in
 * the user's hand, or the user just dropped it) follows the layout at once. Must be on a direct child of the
 * container. [isMoving] is true while it eases, so the slot can be drawn above the others meanwhile (#87).
 */
@Stable
internal class PlacementAnimation(private val scope: CoroutineScope) {
    private var target: IntOffset? = null
    private val animated = Animatable(IntOffset.Zero, IntOffset.VectorConverter, visibilityThreshold = IntOffset(1, 1))
    private var ready by mutableStateOf(false)

    val isMoving: Boolean get() = animated.isRunning

    /**
     * Read in the placement pass itself, from the place the parent just gave the slot: the frame that lays it out
     * in a new slot already draws it at its old place, easing from there. Reading it later (after placement, as
     * an onPlaced callback does) drew one frame in the new slot, then jumped back to ease (#87).
     */
    fun Modifier.animate(snap: () -> Boolean): Modifier = this.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            val coords = coordinates
            if (coords == null) {
                placeable.place(0, 0)
                return@layout
            }
            // Slots sit on the bottom of their container. When the dock grows upwards while a drag is on (its
            // unused rows show, #77), every slot's y in the container grows by the same amount while it stays
            // where it is on screen. Measured from the bottom, that is no move, so nothing eases (#87).
            val parentHeight = coords.parentLayoutCoordinates?.size?.height ?: 0
            val place = coords.positionInParent().round().let { IntOffset(it.x, it.y - parentHeight) }
            val snapNow = snap()
            if (place != target) {
                val first = target == null
                target = place
                if (first || snapNow) {
                    scope.launch {
                        animated.snapTo(place)
                        ready = true
                    }
                } else {
                    scope.launch { animated.animateTo(place, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset(1, 1))) }
                }
            }
            // A snapping slot (lifted, or just dropped) is drawn where it is laid out now; any other is drawn
            // where its ease has got to, which in the frame of the move is still its old place.
            placeable.place(Reorder.placementShift(snapNow, ready, animated.value, target))
        }
    }
}

@Composable
internal fun rememberPlacementAnimation(): PlacementAnimation {
    val scope = rememberCoroutineScope()
    return remember { PlacementAnimation(scope) }
}
