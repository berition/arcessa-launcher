package com.psyberition.arcessa.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.HistorySheet
import com.psyberition.arcessa.data.HistorySheetNestedPull
import com.psyberition.arcessa.data.MinimalHome
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The Minimal home mode: with [shown] false the area above the dock is empty but for a small handle,
 * and a swipe up on it calls [onShow]. With [shown] true the [history] fills it; pulling down past
 * its end calls [onHide] (Back does too, see the caller). For the screen reader the empty home is one
 * element with a Show history action, and the open history carries a Hide history action, so the
 * gestures are never the only way. The rules and distances are in [MinimalHome].
 *
 * The history is a sheet (#169): it follows the finger while it is swiped up or pulled down, then
 * settles open or closed with a spring ([HistorySheet]). Grid home (#150) uses the same sheet, with
 * its pages as the [underlay].
 */
@Composable
fun MinimalHomePage(
    shown: Boolean,
    onShow: () -> Unit,
    onHide: () -> Unit,
    contentPadding: PaddingValues,
    /** False when [shown] goes off out of sight (the launcher stopped): the history is gone at once, with no exit animation. */
    animate: Boolean = true,
    /** Press and hold the bare home (#145): its menu, Wallpaper. */
    onMenu: () -> Unit = {},
    /**
     * Grid home (#150): the home pages drawn under the slider while the history is hidden. Null for
     * Minimal, whose home is empty but for the handle. With it, the swipe up is only watched, never taken,
     * so the pages keep their swipes, drags and menus, and the screen reader keeps the pages' own elements.
     */
    underlay: (@Composable () -> Unit)? = null,
    history: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val currentShow by rememberUpdatedState(onShow)
    val currentHide by rememberUpdatedState(onHide)
    val currentShown by rememberUpdatedState(shown)
    val currentAnimate by rememberUpdatedState(animate)
    val motionOn by rememberUpdatedState(animationsEnabled)
    val scope = rememberCoroutineScope()

    // 0 = closed (below the bottom), 1 = open.
    val sheet = remember { Animatable(if (shown) 1f else 0f) }
    // The finger's progress, written at once (the animation's own value follows a frame later).
    var fingerProgress by remember { mutableFloatStateOf(if (shown) 1f else 0f) }
    var travelPx by remember { mutableIntStateOf(0) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    // A finger is moving the sheet.
    var dragging by remember { mutableStateOf(false) }
    var dragStart by remember { mutableFloatStateOf(0f) }
    // The open history was pulled down past its end during this gesture.
    var pulled by remember { mutableStateOf(false) }
    // The caller changed [shown] while a finger was on the sheet: applied once the finger lifts.
    var shownChangedMidDrag by remember { mutableStateOf(false) }

    fun settle(open: Boolean) {
        settleJob?.cancel()
        settleJob = scope.launch {
            val target = if (open) 1f else 0f
            if (HistorySheet.animatesSettle(motionOn, currentAnimate, open)) {
                sheet.animateTo(target, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow))
            } else {
                sheet.snapTo(target)
            }
        }
    }

    fun beginDrag() {
        settleJob?.cancel()
        dragging = true
        dragStart = sheet.value
        fingerProgress = sheet.value
        pulled = false
    }

    fun dragBy(upPx: Float) {
        val next = HistorySheet.progressAfterDrag(dragStart, upPx, travelPx.toFloat())
        fingerProgress = next
        scope.launch { sheet.snapTo(next) }
    }

    fun endDrag(velocityUp: Float, cancelled: Boolean) {
        if (!dragging) return
        dragging = false
        val open = HistorySheet.settlesOpen(
            progress = fingerProgress,
            startProgress = dragStart,
            velocityUpPxPerSecond = velocityUp,
            travelPx = travelPx.toFloat(),
            distanceThresholdPx = with(density) { HistorySheet.SETTLE_DISTANCE_DP.dp.toPx() },
            flingThresholdPxPerSecond = with(density) { HistorySheet.FLING_DP_PER_SECOND.dp.toPx() },
            cancelled = cancelled,
        )
        if (open != currentShown) {
            // The caller's state change runs the settle below.
            if (open) currentShow() else currentHide()
        } else {
            settle(open)
        }
        shownChangedMidDrag = false
    }

    var lastShown by remember { mutableStateOf(shown) }
    LaunchedEffect(shown) {
        if (shown == lastShown) return@LaunchedEffect
        lastShown = shown
        if (dragging) {
            shownChangedMidDrag = true
        } else {
            settle(shown)
        }
    }
    SideEffect {
        if (shownChangedMidDrag && !dragging) {
            shownChangedMidDrag = false
            settle(shown)
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { travelPx = it.height }) {
        if (underlay != null && HistorySheet.underlayVisible(sheet.value)) {
            // Grid home: the pages stay underneath and keep their own gestures; the swipe up is watched.
            // They fade out as the sheet slides up and are not composed once it is open, so they never
            // show through the open history list, which sits over the wallpaper.
            val watch = remember { MinimalHome.SwipeUpWatch() }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                            watch.start()
                            val tracker = VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, down.position)
                            var last = down.position
                            var upPx = 0f
                            var following = false
                            var cancelled = false
                            while (true) {
                                // Final pass: everything on the page has had its say, so a move it took is seen as consumed.
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    watch.takenByOther()
                                    cancelled = true
                                    break
                                }
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (event.changes.count { it.pressed } > 1) {
                                    watch.takenByOther()
                                    cancelled = true
                                }
                                if (change.positionChanged()) {
                                    val dy = change.position.y - last.y
                                    watch.onMove(dy / density.density, consumed = change.isConsumed)
                                    if (change.isConsumed) cancelled = true
                                    upPx -= dy
                                }
                                last = change.position
                                if (!currentShown && !cancelled) {
                                    if (!following && upPx > viewConfiguration.touchSlop && sheet.value < 1f) {
                                        following = true
                                        beginDrag()
                                    }
                                    if (following) dragBy(upPx - viewConfiguration.touchSlop)
                                } else if (following && cancelled) {
                                    // Something else took the drag (a page swipe, an item drag): the sheet goes back.
                                    endDrag(0f, cancelled = true)
                                    following = false
                                }
                                if (!change.pressed) {
                                    val reveal = watch.end()
                                    if (following) {
                                        endDrag(-tracker.calculateVelocity().y, cancelled = false)
                                    } else if (reveal && !currentShown) {
                                        currentShow()
                                    }
                                    break
                                }
                            }
                            if (following && dragging) endDrag(0f, cancelled = true)
                        }
                    }
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(MinimalHome.SHOW_ACTION) { currentShow(); true })
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = HistorySheet.underlayAlpha(sheet.value) },
                ) {
                    underlay()
                }
                if (!HistorySheet.underlayInteractive(sheet.value)) {
                    // The sheet is sliding over the pages: they neither show fully nor take touches.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    down.consume()
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        event.changes.forEach { it.consume() }
                                        if (event.changes.all { !it.pressed }) break
                                    }
                                }
                            },
                    )
                }
                if (sheet.value < 1f) HistoryHandle(contentPadding)
            }
        } else if (sheet.value < 1f || !shown) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val tracker = VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, down.position)
                            var upPx = 0f
                            var following = false
                            var last = down.position
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (change.positionChanged()) upPx -= change.position.y - last.y
                                last = change.position
                                if (!following && upPx > viewConfiguration.touchSlop) {
                                    following = true
                                    beginDrag()
                                }
                                if (following) {
                                    change.consume()
                                    dragBy(upPx - viewConfiguration.touchSlop)
                                }
                                if (!change.pressed) {
                                    if (following) endDrag(-tracker.calculateVelocity().y, cancelled = false)
                                    break
                                }
                            }
                            if (following && dragging) endDrag(0f, cancelled = true)
                        }
                    }
                    .homeMenuOnEmptySpace(onMenu)
                    .semantics(mergeDescendants = true) {
                        contentDescription = MinimalHome.HOME_DESCRIPTION
                        onClick(label = MinimalHome.SHOW_ACTION) { currentShow(); true }
                        customActions = listOf(CustomAccessibilityAction(MinimalHome.SHOW_ACTION) { currentShow(); true })
                    },
            ) {
                HistoryHandle(contentPadding)
            }
        }

        if (sheet.value > 0f || shown) {
            // A pull down past the end of the history moves the sheet down with the finger. A list that
            // scrolls takes the vertical drags itself and hands on only what it cannot use, past its end,
            // through nested scrolling ([pull]); a history that all fits does not scroll, so its pull is
            // read from the drag itself, as is a drag on empty space.
            var pulledPx by remember { mutableFloatStateOf(0f) }
            val nestedPull = remember { HistorySheetNestedPull() }
            val pull = remember {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        // The sheet is part way down from a pull: an upward move pushes it back up first.
                        val taken = nestedPull.onPreScroll(
                            availableY = available.y,
                            userInput = source == NestedScrollSource.UserInput,
                            sheetProgress = fingerProgress,
                        )
                        if (taken == 0f) return Offset.Zero
                        dragBy(-nestedPull.pulledDownPx)
                        return Offset(0f, taken)
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        // Pulled down past the list's end: the leftover moves the sheet down.
                        val wasPulling = nestedPull.pulling
                        val taken = nestedPull.onPostScroll(
                            availableY = available.y,
                            userInput = source == NestedScrollSource.UserInput,
                            sheetShown = currentShown || fingerProgress < 1f,
                        )
                        if (taken == 0f) return Offset.Zero
                        if (!wasPulling) beginDrag()
                        dragBy(-nestedPull.pulledDownPx)
                        return Offset(0f, taken)
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (!nestedPull.pulling) return Velocity.Zero
                        nestedPull.onScrollStopped()
                        // The sheet settles from the fling; the list does not fling under it.
                        endDrag(-available.y, cancelled = false)
                        return available
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (nestedPull.onScrollStopped()) endDrag(-available.y, cancelled = false)
                        return Velocity.Zero
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - sheet.value) * size.height
                    }
                    .nestedScroll(pull)
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onDragEnd = {
                                if (pulled) {
                                    pulled = false
                                    endDrag(-tracker.calculateVelocity().y, cancelled = false)
                                }
                            },
                            onDragCancel = {
                                if (pulled) {
                                    pulled = false
                                    endDrag(0f, cancelled = true)
                                }
                            },
                            onVerticalDrag = { change, dy ->
                                tracker.addPosition(change.uptimeMillis, change.position)
                                // Moves the scrolling history used are consumed, so scrolling it never moves the sheet.
                                if (change.isConsumed) return@detectVerticalDragGestures
                                if (!pulled && dy > 0f && currentShown) {
                                    beginDrag()
                                    pulled = true
                                    pulledPx = 0f
                                }
                                if (pulled) {
                                    pulledPx += dy
                                    dragBy(-pulledPx)
                                }
                            },
                        )
                    }
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(MinimalHome.HIDE_ACTION) { currentHide(); true })
                    },
            ) { history() }
        }
    }
}

/** A quiet handle just above the dock: there is something up here. */
@Composable
private fun BoxScope.HistoryHandle(contentPadding: PaddingValues) {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = contentPadding.calculateBottomPadding() + 10.dp)
            .width(36.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.4f)),
    )
}
