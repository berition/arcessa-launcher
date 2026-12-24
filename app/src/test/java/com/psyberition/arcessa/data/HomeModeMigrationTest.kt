package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Home modes after the rename to Minimal, History and Grid, and Grid as the new-install default. */
class HomeModeMigrationTest {
    @Test fun legacyIdsStillReadAsTheSameMode() {
        assertEquals(HomeMode.History, HomeMode.fromId("off"))
        assertEquals(HomeMode.Grid, HomeMode.fromId("free_arrange"))
        assertEquals(HomeMode.Grid, HomeMode.fromId("minimal"))
        assertEquals(HomeMode.History, HomeMode.fromId(null))
        // A saved Minimal mode is read as Grid, so that install lands on Grid (#188).
        assertEquals(HomeMode.Grid, HomeMode.fromId(HomeMode.LEGACY_MINIMAL_ID))
    }

    @Test fun existingUsersKeepTheirMode() {
        for (id in listOf("off", "free_arrange", "minimal")) {
            val plan = HomeModeMigration.plan(migrated = false, savedId = id, newInstall = false)
            assertNull(plan.write)
            assertFalse(plan.firstRun)
        }
        // Never chosen on an existing install: the History page they always had is saved.
        val never = HomeModeMigration.plan(migrated = false, savedId = null, newInstall = false)
        assertEquals(HomeMode.History, never.write)
        assertFalse(never.firstRun)
    }

    @Test fun newInstallsStartInGridWithAFirstRun() {
        val plan = HomeModeMigration.plan(migrated = false, savedId = null, newInstall = true)
        assertEquals(HomeMode.Grid, plan.write)
        assertTrue(plan.firstRun)
        assertEquals(HomeMode.Grid, HomeMode.NEW_INSTALL)
    }

    @Test fun runsOnlyOnce() {
        val plan = HomeModeMigration.plan(migrated = true, savedId = null, newInstall = true)
        assertNull(plan.write)
        assertFalse(plan.firstRun)
    }

    @Test fun newInstallNeedsEmptyPrefsAndNoUpdate() {
        assertTrue(HomeModeMigration.isNewInstall(prefsEmpty = true, firstInstallTime = 5, lastUpdateTime = 5))
        assertFalse(HomeModeMigration.isNewInstall(prefsEmpty = false, firstInstallTime = 5, lastUpdateTime = 5))
        assertFalse(HomeModeMigration.isNewInstall(prefsEmpty = true, firstInstallTime = 5, lastUpdateTime = 9))
    }

    @Test fun firstRunGridSizeFitsTheScreen() {
        assertEquals(GridSpec(4, true, 5), GridSize.firstRunHome(412))
        assertEquals(GridSpec(4, true, 5), GridSize.firstRunHome(360))
        assertEquals(GridSpec(6, true, 5), GridSize.firstRunHome(600))
        assertEquals(GridSpec(8, true, 6), GridSize.firstRunHome(840))
    }

    @Test fun seedIsDefaultsThenAppsWithoutTheDock() {
        // The dock's favorites are on screen already, so they are not seeded: defaults first, then the apps A to Z.
        assertEquals(listOf("dial", "sms", "x"), HomeSeed.pick(listOf("a", "b"), listOf("dial", "a", "sms"), listOf("a", "b", "x"), 4))
        assertEquals(listOf("dial", "x", "y"), HomeSeed.pick(emptyList(), listOf("dial"), listOf("x", "y"), 4))
        assertEquals(listOf("sms"), HomeSeed.pick(listOf("dial"), listOf("dial", "sms"), listOf("dial", "sms"), 4))
        assertEquals(listOf("dial", "sms"), HomeSeed.pick(emptyList(), listOf("dial", "sms", "web"), emptyList(), 2))
        assertTrue(HomeSeed.pick(emptyList(), emptyList(), emptyList(), 4).isEmpty())
    }

    @Test fun firstRunLandsOnAFilledGrid() {
        // A new install: Grid, a 4 x 5 grid on a phone, and a first page seeded with one row.
        val plan = HomeModeMigration.plan(migrated = false, savedId = null, newInstall = true)
        assertEquals(HomeMode.Grid, plan.write)
        val spec = GridSize.firstRunHome(412)
        val seed = HomeSeed.pick(dock = emptyList(), defaults = listOf("app:dialer/D#0"), apps = listOf("app:a/A#0", "app:b/B#0", "app:c/C#0", "app:d/D#0"), count = spec.columns ?: 0)
        assertEquals(4, seed.size)
        assertEquals("app:dialer/D#0", seed.first())
        // Stored as page 0, the seed fills the bottom row from the thumb corner, with no empty slot between.
        val pages = listOf(seed)
        val slots = HomeLayout.slotKeys(pages, LinkState(), emptySet(), emptySet())
        assertTrue(slots.all { it != null })
        assertEquals(pages, HomeLayout.decode(HomeLayout.encode(pages)))
    }
}
