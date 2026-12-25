package com.psyberition.arcessa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.MinimalHome
import androidx.compose.ui.unit.Velocity

/**
 * The Minimal home mode: with [shown] false the area above the dock is empty but for a small handle,
 * and a swipe up on it calls [onShow]. With [shown] true the [history] fills it; pulling down past
 * its end calls [onHide] (Back does too, see the caller). For the screen reader the empty home is one
 * element with a Show history action, and the open history carries a Hide history action, so the
 * gestures are never the only way. The rules and distances are in [MinimalHome].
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
    Box(Modifier.fillMaxSize()) {
        if (!shown && underlay != null) {
            val watch = remember { MinimalHome.SwipeUpWatch() }
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                            watch.start()
                            var last = down.position
                            while (true) {
                                // Final pass: everything on the page has had its say, so a move it took is seen as consumed.
                                val event = awaitPointerEvent(PointerEventPass.Final)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null) {
                                    watch.takenByOther()
                                    break
                                }
                                if (event.changes.count { it.pressed } > 1) watch.takenByOther()
                                if (change.positionChanged()) {
                                    watch.onMove((change.position.y - last.y) / density.density, consumed = change.isConsumed)
                                }
                                last = change.position
                                if (!change.pressed) {
                                    if (watch.end()) currentShow()
                                    break
                                }
                            }
                        }
                    }
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(MinimalHome.SHOW_ACTION) { currentShow(); true })
                    },
            ) {
                underlay()
                HistoryHandle(contentPadding)
            }
        } else if (!shown) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        var total = 0f
                        detectVerticalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (MinimalHome.revealsOnSwipe(total / density.density)) currentShow()
                                total = 0f
                            },
                            onDragCancel = { total = 0f },
                            onVerticalDrag = { _, dy -> total += dy },
                        )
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
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = if (animate) fadeOut() + slideOutVertically { it / 8 } else ExitTransition.None,
        ) {
            // A list that scrolls hands the pull past its end up through nested scrolling; a history
            // that all fits does not scroll, so its pull is read from the drag itself.
            val dragPull = remember { MinimalHome.PullToHide() }
            val pull = remember {
                object : NestedScrollConnection {
                    var pulledPx = 0f
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (available.y < 0f) pulledPx = 0f
                        // The list is working on this drag: it is a scroll, and only what it leaves over is a pull.
                        if (source == NestedScrollSource.UserInput && available.y != 0f) dragPull.listTookPart()
                        return Offset.Zero
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (source == NestedScrollSource.UserInput && available.y > 0f) {
                            pulledPx += available.y
                            if (MinimalHome.hidesOnPull(pulledPx / density.density)) {
                                pulledPx = 0f
                                currentHide()
                            }
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        pulledPx = 0f
                        return Velocity.Zero
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(pull)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragPull.start() },
                            onDragEnd = { dragPull.start() },
                            onDragCancel = { dragPull.start() },
                            onVerticalDrag = { _, dy ->
                                if (dragPull.onDrag(dy / density.density)) currentHide()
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

/** Gap between the bottom of the area above the dock (and the search pill) and the history drag pill. */
internal val HistoryHandleBottomGap = 10.dp

/** Height of the history drag pill. */
internal val HistoryHandleHeight = 4.dp

/** From the bottom of the area above the dock (and the search pill) to the top of the history drag pill. */
internal val HistoryHandleTop: Dp = HistoryHandleBottomGap + HistoryHandleHeight

/** A quiet handle just above the dock: there is something up here. */
@Composable
private fun BoxScope.HistoryHandle(contentPadding: PaddingValues) {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = contentPadding.calculateBottomPadding() + HistoryHandleBottomGap)
            .width(36.dp)
            .height(HistoryHandleHeight)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.4f)),
    )
}
