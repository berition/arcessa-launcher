package com.psyberition.arcessa.data

/**
 * Dragging a card from the history or the search results onto Grid home (#172).
 *
 * Only Grid home takes such a drag: the history and search cards get the drag-onto-Home gesture only while
 * Grid home is the home mode, the same gating the drawer uses.
 *
 * The history over Grid home sits in the history slider. Starting a drag swaps that slider for the plain
 * list, which disposes the card and cancels its gesture, so a drag that starts there is carried onto Home by
 * the screen around the pages (as a drawer drag is). Search results stay composed while they are dragged,
 * so they keep following the card.
 */
object GridHomeDrag {
    /** History and search cards can be dragged onto Home only in Grid home mode. */
    fun canDragToHome(mode: HomeMode): Boolean = mode == HomeMode.Grid

    /**
     * A drag that starts on a history or search card is carried onto Home instead of followed by the card.
     * [historyOverHome]: the history is up over Grid home and nothing is typed.
     * [draggingIn]: a drag onto Home is already on (it began before this recomposition).
     */
    fun carryHistoryDrag(grid: Boolean, historyOverHome: Boolean, draggingIn: Boolean): Boolean =
        grid && historyOverHome && !draggingIn

    /** Search results on Grid home follow the card: the list stays composed during the drag. */
    fun carrySearchDrag(): Boolean = false

    /**
     * Where the history over Grid home ends up once a drag onto Home is over. A drop hides it, so the item is
     * seen where it landed; a drag let go elsewhere (or cancelled) brings back what was showing before.
     */
    fun historyRevealedAfterDrag(dropped: Boolean, revealedBefore: Boolean): Boolean =
        if (dropped) false else revealedBefore
}
