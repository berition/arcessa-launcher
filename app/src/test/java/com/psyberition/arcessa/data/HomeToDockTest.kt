
package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeToDockTest {
    private fun placed(d: HomeToDock.Drop): List<String?> = (d as HomeToDock.Drop.Place).slots

    @Test fun emptySlotTakesTheItemThere() {
        val dock = listOf("browser", null, null, null)
        assertEquals(listOf("browser", null, "clock", null), placed(HomeToDock.drop(dock, "clock", 2, canReorder = true, dynamic = false, capacity = 4)))
    }

    @Test fun occupiedSlotMovesWhatIsThereToTheNearestEmptySlot() {
        val dock = listOf("browser", "maps", null, null)
        assertEquals(listOf("clock", "maps", "browser", null), placed(HomeToDock.drop(dock, "clock", 0, canReorder = true, dynamic = false, capacity = 4)))
    }

    @Test fun occupiedSlotInADockThatCanGrowMovesWhatIsThereToANewSlot() {
        // One row on Auto: only the filled slot is drawn, and the row can still widen.
        assertEquals(listOf("clock", "browser"), placed(HomeToDock.drop(listOf("browser"), "clock", 0, canReorder = true, dynamic = false, capacity = 5)))
    }

    @Test fun fullDockRefusesANewItem() {
        val dock = listOf("browser", "maps", "a", "b")
        assertTrue(HomeToDock.drop(dock, "clock", 1, canReorder = true, dynamic = false, capacity = 4) is HomeToDock.Drop.Full)
        assertTrue(HomeToDock.drop(listOf("browser"), "clock", 0, canReorder = true, dynamic = false, capacity = 1) is HomeToDock.Drop.Full)
    }

    @Test fun appAlreadyInTheDockIsRepositionedWithoutADuplicate() {
        val dock = listOf("browser", null, "clock", null)
        assertEquals(listOf("clock", null, "browser", null), placed(HomeToDock.drop(dock, "clock", 0, canReorder = true, dynamic = false, capacity = 4)))
        assertEquals(listOf("browser", "clock", null, null), placed(HomeToDock.drop(dock, "clock", 1, canReorder = true, dynamic = false, capacity = 4)))
    }

    @Test fun sortedDockKeepsAnAppAlreadyThereAndAddsANewOneToTheFirstEmptySlot() {
        val dock = listOf("browser", null, "clock")
        assertTrue(HomeToDock.drop(dock, "clock", 0, canReorder = false, dynamic = false, capacity = 4) is HomeToDock.Drop.AlreadyThere)
        assertEquals(listOf("browser", "maps", "clock"), placed(HomeToDock.drop(dock, "maps", 2, canReorder = false, dynamic = false, capacity = 4)))
    }

    @Test fun dynamicDockInsertsAtTheHoveredSlot() {
        assertEquals(listOf("browser", "clock", "maps"), placed(HomeToDock.drop(listOf("browser", "maps"), "clock", 1, canReorder = true, dynamic = true, capacity = 5)))
    }

    @Test fun overTheDockButNoSlotGoesToTheFirstEmptySlot() {
        assertEquals(listOf("browser", "clock", null), placed(HomeToDock.drop(listOf("browser", null, null), "clock", null, canReorder = true, dynamic = false, capacity = 3)))
    }

    @Test fun nothingIsEverLost() {
        val dock = listOf("browser", null, "maps", "clock")
        for (target in listOf(null, 0, 1, 2, 3)) for (key in listOf("clock", "new")) {
            val d = HomeToDock.drop(dock, key, target, canReorder = true, dynamic = false, capacity = 4)
            if (d is HomeToDock.Drop.Place) {
                assertTrue(d.slots.containsAll(listOf("browser", "maps", "clock")))
                assertTrue(key in d.slots)
                assertEquals(d.slots.filterNotNull().size, d.slots.filterNotNull().toSet().size)
            }
        }
    }

    @Test fun oneRowAutoDockDrawsOnlyItsFavoriteButHasRoom() {
        // Manny's repro: 1-row Auto dock with Browser only. It draws 1 slot, but holds several: not full.
        val dock = listOf("browser")
        assertEquals(listOf("clock", "browser"), placed(HomeToDock.drop(dock, "clock", 0, canReorder = true, dynamic = false, capacity = 5)))
        assertEquals(listOf("browser", "clock"), placed(HomeToDock.drop(dock, "clock", null, canReorder = true, dynamic = false, capacity = 5)))
    }

    @Test fun dynamicDockWithRoomTakesTheItemAndGrowsByOneSlot() {
        val dock = listOf("browser")
        val out = placed(HomeToDock.drop(dock, "clock", 0, canReorder = true, dynamic = true, capacity = 10))
        assertEquals(listOf("clock", "browser"), out)
        assertEquals(dock.size + 1, out.size)
    }

    @Test fun dynamicDropOnATemporaryPageKeepsTheEmptySlots() {
        // Temp page open: slots include the empty page. A drop there must not pack the dock (#192).
        val dock = listOf("a", "b", "c", null, null, null, null, null, null, null)
        val out = placed(HomeToDock.drop(dock, "new", 5, canReorder = true, dynamic = true, capacity = 50))
        assertEquals("new", out[5])
        assertEquals(listOf("a", "b", "c"), out.take(3))
        assertTrue(out.size > 5)
    }

    @Test fun genuinelyFullDockIsStillRefused() {
        assertTrue(HomeToDock.drop(listOf("browser", "maps", "a", "b", "c"), "clock", 0, canReorder = true, dynamic = false, capacity = 5) is HomeToDock.Drop.Full)
        assertTrue(HomeToDock.drop(listOf("browser"), "clock", 0, canReorder = true, dynamic = true, capacity = 1) is HomeToDock.Drop.Full)
        // One row on Auto, full: as many favorites as fit.
        assertTrue(HomeToDock.drop(listOf("a", "b", "c", "d", "e"), "clock", 2, canReorder = true, dynamic = false, capacity = 5) is HomeToDock.Drop.Full)
    }
}
