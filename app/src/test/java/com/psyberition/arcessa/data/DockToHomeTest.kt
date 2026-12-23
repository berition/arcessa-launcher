package com.psyberition.arcessa.data

import com.psyberition.arcessa.data.DockToHome.Drop
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a favorite dragged out of the dock ends up when it is let go. */
class DockToHomeTest {
    private val none = LinkState()

    @Test fun overAHomeCellInGridModeGoesToHome() {
        assertEquals(Drop.PLACE_ON_HOME, DockToHome.drop(homeGrid = true, overHomeCell = true, overDock = false))
    }

    @Test fun aHomeCellWinsOverTheDocksMargin() {
        assertEquals(Drop.PLACE_ON_HOME, DockToHome.drop(homeGrid = true, overHomeCell = true, overDock = true))
    }

    @Test fun overTheDockReorders() {
        assertEquals(Drop.REORDER, DockToHome.drop(homeGrid = true, overHomeCell = false, overDock = true))
        assertEquals(Drop.REORDER, DockToHome.drop(homeGrid = false, overHomeCell = false, overDock = true))
    }

    @Test fun outsideBothSettlesBack() {
        assertEquals(Drop.SETTLE_BACK, DockToHome.drop(homeGrid = true, overHomeCell = false, overDock = false))
    }

    @Test fun historySnapsBackEvenOverWhereHomeWouldBe() {
        assertEquals(Drop.SETTLE_BACK, DockToHome.drop(homeGrid = false, overHomeCell = true, overDock = false))
    }

    @Test fun movingToHomeLeavesTheDockSlotEmpty() {
        assertEquals(
            listOf("app:a", DockSlots.EMPTY, "app:c"),
            DockToHome.leaveDock(listOf("app:a", "app:b", "app:c"), "app:b", none),
        )
    }

    @Test fun aGapAlreadyInTheDockStaysWhenAnotherFavoriteMovesOut() {
        assertEquals(
            listOf("app:a", DockSlots.EMPTY, DockSlots.EMPTY, "app:d"),
            DockToHome.leaveDock(listOf("app:a", DockSlots.EMPTY, "app:c", "app:d"), "app:c", none),
        )
    }
}
