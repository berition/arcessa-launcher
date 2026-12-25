package com.psyberition.arcessa.data

/**
 * The rules of the history slider on Grid home (#150): the history stays out of the way until it is
 * asked for. (It began as the Minimal home mode, removed in #188; Grid home kept the slider.) Kept free of Compose so the rules can be unit tested.
 */
object MinimalHome {
    /** How far up (dp) a swipe on the home screen must travel to reveal the history. */
    const val SWIPE_UP_DP = 48f

    /** How far down (dp) a pull on the open history must travel, past its end, to hide it again. */
    const val PULL_DOWN_DP = 64f

    /** Screen reader wording for the gesture's alternative. */
    const val HOME_DESCRIPTION = "Home screen. History is hidden"
    const val SHOW_ACTION = "Show history"
    const val HIDE_ACTION = "Hide history"

    /**
     * Whether the history is on screen while nothing is typed: after a swipe up or Show history
     * ([revealed]), or while the search bar is focused (the user is about to type).
     */
    fun historyShown(revealed: Boolean, searchFocused: Boolean): Boolean = revealed || searchFocused

    /**
     * Whether leaving the launcher (it stops: an app was launched, or the user went elsewhere) resets the
     * home screen right then, while it can't be seen, instead of when it comes back (where the reset would
     * show as the history animating away). Not for a configuration change, and not when the user is only
     * stepping out to a system screen (App info, uninstall) and expects to come back to where they were.
     */
    fun resetsOnStop(changingConfigurations: Boolean, toSystemScreen: Boolean): Boolean =
        !changingConfigurations && !toSystemScreen

    /** What the home screen looks like after that reset: history collapsed, nothing focused, no query. */
    data class Reset(val revealed: Boolean = false, val searchFocused: Boolean = false, val query: String = "", val animateHide: Boolean = false)

    /** The state set when the launcher stops (see [resetsOnStop]); the hide is not animated. */
    val onStop = Reset()

    /**
     * The resets to run the moment the launcher stops, in [MainActivity.onStop] itself, so that the state
     * they change is already reset in the first frame after coming back (a reset run from a Compose effect
     * would only be applied once the screen is on again). Each screen registers its own under an [owner].
     */
    class StopResets {
        private val actions = LinkedHashMap<Any, () -> Unit>()

        /** Runs [action] on every [run] until [unregister]; one per [owner] (registering again replaces it). */
        fun register(owner: Any, action: () -> Unit) { actions[owner] = action }

        fun unregister(owner: Any) { actions.remove(owner) }

        /** Runs every registered reset, in the order they were registered. */
        fun run() { actions.values.toList().forEach { it() } }
    }

    /** A vertical drag of [totalDragDp] (up is negative, as on screen) reveals the history. */
    fun revealsOnSwipe(totalDragDp: Float): Boolean = totalDragDp <= -SWIPE_UP_DP

    /**
     * Whether the modes whose home is not the history itself (Grid, #150) keep the history
     * out of the way until it is asked for with the swipe up, Show history or the search bar.
     * History mode always shows it.
     */
    fun hasSlider(mode: HomeMode): Boolean = mode == HomeMode.Grid

    /**
     * One drag on a Grid home page, watched without taking it, so the pages, items, widgets and the page
     * menu keep their own gestures. The swipe up reveals the history only if nothing else used the drag:
     * a page swipe, an item or widget drag, or a scroll consumes its moves.
     */
    class SwipeUpWatch {
        private var totalDp = 0f
        private var takenByOther = false

        fun start() {
            totalDp = 0f
            takenByOther = false
        }

        /** A move of [dyDp] (up is negative). [consumed] when something else already handled it. */
        fun onMove(dyDp: Float, consumed: Boolean) {
            if (consumed) takenByOther = true
            totalDp += dyDp
        }

        /** Something else used the drag (a consumed move, or it was cancelled). */
        fun takenByOther() {
            takenByOther = true
        }

        /** The finger lifted: whether this drag reveals the history. Starts the next drag. */
        fun end(): Boolean {
            val reveal = !takenByOther && revealsOnSwipe(totalDp)
            start()
            return reveal
        }
    }

    /** A downward pull of [pulledDp] beyond the end of the open history hides it. */
    fun hidesOnPull(pulledDp: Float): Boolean = pulledDp >= PULL_DOWN_DP

    /**
     * Whether the history stays revealed after Back: a typed query is cleared first and leaves the
     * history as it was; with nothing typed, Back closes it.
     */
    fun revealedAfterBack(queryNotEmpty: Boolean, revealed: Boolean): Boolean =
        if (queryNotEmpty) revealed else false

    /**
     * Reads a downward pull on the open history from the drag itself, for a history that does not scroll
     * (a list that scrolls hands its pull past its end up through nested scrolling instead). A drag the
     * list took part in, even for a moment, never counts: scrolling the history down must not close it.
     * One drag at a time: call [start] when a drag begins.
     */
    class PullToHide {
        private var pulledDp = 0f
        private var listTookPart = false

        fun start() {
            pulledDp = 0f
            listTookPart = false
        }

        /** The list is scrolling (or tried to) in this drag, so it is not a pull past its end. */
        fun listTookPart() {
            listTookPart = true
            pulledDp = 0f
        }

        /** A drag of [dyDp] (down is positive). True when the pull is now long enough to hide the history. */
        fun onDrag(dyDp: Float): Boolean {
            if (listTookPart) return false
            pulledDp += dyDp
            if (!hidesOnPull(pulledDp)) return false
            pulledDp = 0f
            return true
        }
    }
}
