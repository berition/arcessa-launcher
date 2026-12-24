package com.psyberition.arcessa.data

/**
 * Dragging a favorite out of the dock (Grid home mode has a Home grid to drop it on). The dock and Home are
 * separate lists, so a drop on Home is a move: the favorite leaves the dock and its slot stays empty.
 */
object DockToHome {
    /** What letting go of a favorite dragged from the dock does. */
    enum class Drop {
        /** Over a Home cell that can take it: it moves to that cell and leaves the dock. */
        PLACE_ON_HOME,
        /** Over the dock: the dock's own drop (reorder or swap). */
        REORDER,
        /** Anywhere else, or in History home mode: it eases back to its dock slot. */
        SETTLE_BACK,
    }

    /**
     * Where a favorite dragged from the dock ends up when it is let go. [homeGrid] is false in History and
     * History home mode, which has no Home grid. [overHomeCell] is true when the finger is over a Home cell
     * the favorite can land in; [overDock] when the release counts as a drop on the dock. A Home cell wins
     * over the dock's margin, which reaches a little past the dock itself.
     */
    fun drop(homeGrid: Boolean, overHomeCell: Boolean, overDock: Boolean): Drop = when {
        homeGrid && overHomeCell -> Drop.PLACE_ON_HOME
        overDock -> Drop.REORDER
        else -> Drop.SETTLE_BACK
    }

    /** The dock's stored slots with [key] moved out: its slot is left empty (#empty), nothing else moves. */
    fun leaveDock(stored: List<String>, key: String, links: LinkState): List<String> =
        DockSlots.remove(stored, key, links)
}
