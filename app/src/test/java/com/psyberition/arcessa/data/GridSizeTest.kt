package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GridSizeTest {
    /** An in-memory [GridStore] that counts writes. */
    private class MapStore(val values: MutableMap<String, Any> = mutableMapOf()) : GridStore {
        var edits = 0
        override fun contains(key: String) = key in values
        override fun getInt(key: String) = values[key] as Int
        override fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
        override fun hasAny() = values.isNotEmpty()
        override fun edit(block: GridStoreEditor.() -> Unit) {
            edits++
            object : GridStoreEditor {
                override fun putInt(key: String, value: Int) { values[key] = value }
                override fun putBoolean(key: String, value: Boolean) { values[key] = value }
                override fun remove(key: String) { values.remove(key) }
            }.block()
        }
    }

    private val lists = listOf(GridSurface.History, GridSurface.Drawer, GridSurface.Results)

    @Test fun singleColumnOnBecomesOneColumnOnEveryCardList() {
        val settings = GridSettingsStore(MapStore()).load(singleColumnChoice = true)
        for (surface in lists) assertEquals(1, settings[surface].columns)
        assertNull(settings[GridSurface.Home].columns)
        assertNull(settings[GridSurface.Dock].columns)
    }

    @Test fun singleColumnOffBecomesTwoColumns() {
        val settings = GridSettingsStore(MapStore()).load(singleColumnChoice = false)
        for (surface in lists) assertEquals(2, settings[surface].columns)
    }

    @Test fun neverSetStaysAutoSoTheScreenSizeDefaultStillApplies() {
        val store = MapStore()
        val settings = GridSettingsStore(store).load(singleColumnChoice = null)
        for (surface in GridSurface.entries.filter { it.configurable }) assertNull(settings[surface].columns)
        assertEquals(1, settings[GridSurface.Settings].columns)
        assertEquals(true, store.values[GridSize.PREF_MIGRATED])
        // Auto resolves exactly like the old setting did when never set.
        assertEquals(1, GridSize.listColumns(settings[GridSurface.History], autoSingleColumn = true, smallestWidthDp = 360))
        assertEquals(2, GridSize.listColumns(settings[GridSurface.History], autoSingleColumn = false, smallestWidthDp = 412))
    }

    @Test fun migratedLayoutsMatchTheOldColumnsExactly() {
        for (choice in listOf(true, false)) {
            val settings = GridSettingsStore(MapStore()).load(choice)
            for (surface in lists) {
                // Whatever the screen's Auto default, the old explicit choice wins, as it used to.
                for (auto in listOf(true, false)) {
                    assertEquals(SingleColumn.resolve(choice, 412), GridSize.listColumns(settings[surface], auto, 412) == 1)
                }
            }
        }
    }

    @Test fun migrationRunsOnlyOnce() {
        val store = MapStore()
        val grid = GridSettingsStore(store)
        grid.load(singleColumnChoice = true)
        grid.save(GridSurface.History, GridSpec(columns = 4, labels = false))
        grid.saveLabels(GridSurface.History, false)
        // A later launch, with the old key still saying single column, keeps the user's new choice.
        val again = grid.load(singleColumnChoice = true)
        assertEquals(GridSpec(4, false), again[GridSurface.History])
        assertEquals(1, again[GridSurface.Drawer].columns)
        // The first load writes the hidden apps copy and the grid size migration; the second writes nothing.
        // (plus the one-time name tags migrations, including the beta.6 Off defaults, and the explicit name tags save)
        assertEquals(6, store.edits)
    }

    @Test fun migrationKeepsAValueAlreadyThere() {
        val store = MapStore(mutableMapOf(GridSize.columnsKey(GridSurface.Drawer) to 3))
        val settings = GridSettingsStore(store).load(singleColumnChoice = false)
        assertEquals(3, settings[GridSurface.Drawer].columns)
        assertEquals(2, settings[GridSurface.History].columns)
    }

    @Test fun nameTagDefaults() {
        // Beta.6 (#94): a fresh install starts with name tags Off on the dock and Grid home, saved as Off.
        val settings = GridSettingsStore(MapStore()).load(null)
        assertFalse(settings[GridSurface.Home].labels)
        assertEquals(false, settings.labelChoice(GridSurface.Home))
        assertFalse(settings[GridSurface.Dock].labels)
        assertEquals(false, settings.labelChoice(GridSurface.Dock))
        // An install from before 1.6 keeps its dock without names.
        val existing = GridSettingsStore(MapStore(mutableMapOf(GridSize.PREF_MIGRATED to true))).load(null)
        assertFalse(existing[GridSurface.Dock].labels)
        assertEquals(false, existing.labelChoice(GridSurface.Dock))
        for (surface in lists) assertTrue(settings[surface].labels)
    }

    @Test fun anUpgradeFrom140KeepsItsDockWithoutNames() {
        // 1.4.0 wrote none of the grid keys or grid_size_migrated. Its prefs hold what it did write, such as
        // the seen packages, the history and the basics tutorial flag.
        val from140 = mutableMapOf<String, Any>(
            "seen_launchable_packages" to "com.example.one\ncom.example.two",
            "history" to "com.example.one",
            "tutorial_seen_basics" to true,
        )
        val upgraded = GridSettingsStore(MapStore(from140), existingInstall = true).load(singleColumnChoice = null)
        assertFalse(upgraded[GridSurface.Dock].labels)
        assertEquals(false, upgraded.labelChoice(GridSurface.Dock))
        // The same prefs without the app's word: anything stored already marks an existing install.
        val stored = GridSettingsStore(MapStore(HashMap(from140))).load(singleColumnChoice = null)
        assertFalse(stored[GridSurface.Dock].labels)
    }

    @Test fun anUpdatedInstallWithNothingStoredKeepsItsDockWithoutNames() {
        // Updated from 1.4.0 but nothing stored yet: the app knows it from the package's update time.
        val upgraded = GridSettingsStore(MapStore(), existingInstall = true).load(null)
        assertFalse(upgraded[GridSurface.Dock].labels)
    }

    @Test fun aFreshInstallStartsTheDockOffAndKeepsItOffWhenLoadedAgain() {
        val store = MapStore()
        val first = GridSettingsStore(store, existingInstall = false).load(null)
        assertFalse(first[GridSurface.Dock].labels)
        // The first load wrote its migration flags; a second load must not take those for earlier data.
        val again = GridSettingsStore(store, existingInstall = false).load(null)
        assertFalse(again[GridSurface.Dock].labels)
        assertEquals(false, again.labelChoice(GridSurface.Dock))
    }

    @Test fun beta6TurnsOffUnsetDockAndGridHomeNameTagsButKeepsExplicitChoices() {
        // An install already on 1.6: the 1.6 migration ran, the dock and Home are on Auto, the drawer was set On.
        val store = MapStore(mutableMapOf<String, Any>(
            GridSize.PREF_MIGRATED to true,
            NameTags.PREF_AUTO_MIGRATED to true,
            GridSize.labelsKey(GridSurface.Drawer) to true,
        ))
        val loaded = GridSettingsStore(store, existingInstall = true).load(null)
        assertEquals(false, loaded.labelChoice(GridSurface.Dock))
        assertEquals(false, loaded.labelChoice(GridSurface.Home))
        assertFalse(loaded[GridSurface.Dock].labels)
        assertFalse(loaded[GridSurface.Home].labels)
        assertEquals(true, loaded.labelChoice(GridSurface.Drawer))
        assertNull(loaded.labelChoice(GridSurface.History))
        assertTrue(loaded[GridSurface.History].labels)

        // Explicit choices are kept, including an explicit On.
        val chosen = MapStore(mutableMapOf<String, Any>(
            NameTags.PREF_AUTO_MIGRATED to true,
            GridSize.labelsKey(GridSurface.Dock) to true,
            GridSize.labelsKey(GridSurface.Home) to true,
        ))
        val kept = GridSettingsStore(chosen, existingInstall = true).load(null)
        assertTrue(kept[GridSurface.Dock].labels)
        assertTrue(kept[GridSurface.Home].labels)
    }

    @Test fun beta6DefaultRunsOnceSoAutoCanBePickedAfterwards() {
        val store = MapStore()
        val grid = GridSettingsStore(store, existingInstall = false)
        grid.load(null)
        grid.saveLabels(GridSurface.Dock, null)
        grid.saveLabels(GridSurface.Home, null)
        val again = GridSettingsStore(store, existingInstall = false).load(null)
        assertNull(again.labelChoice(GridSurface.Dock))
        assertNull(again.labelChoice(GridSurface.Home))
        assertTrue(again[GridSurface.Dock].labels)
        assertTrue(again[GridSurface.Home].labels)
    }

    @Test fun autoIsSavedAsNoValue() {
        val store = MapStore()
        val grid = GridSettingsStore(store)
        grid.save(GridSurface.Home, GridSpec(5, true))
        assertEquals(5, store.values[GridSize.columnsKey(GridSurface.Home)])
        grid.save(GridSurface.Home, GridSpec(null, true))
        assertFalse(store.contains(GridSize.columnsKey(GridSurface.Home)))
    }

    @Test fun columnsAreCappedPerFormFactor() {
        assertEquals(6, GridSize.maxColumns(360))
        assertEquals(6, GridSize.maxColumns(599))
        assertEquals(8, GridSize.maxColumns(600))
        assertEquals(10, GridSize.maxColumns(840))
        assertEquals(6, GridSize.clamp(9, 411))
        assertEquals(1, GridSize.clamp(0, 411))
        assertNull(GridSize.clamp(null, 411))
        assertEquals(6, GridSize.listColumns(GridSpec(8), autoSingleColumn = false, smallestWidthDp = 411))
    }

    @Test fun iconsShrinkOnlyAtHighColumnCounts() {
        for (c in 1..2) assertEquals(1f, GridSize.iconScale(c))
        var last = 1f
        for (c in 3..10) {
            val scale = GridSize.iconScale(c)
            assertTrue(scale <= last && scale > 0.5f)
            last = scale
        }
        assertFalse(GridSize.isTile(2))
        assertTrue(GridSize.isTile(3))
        assertTrue(GridSize.isTile(4))
    }

    @Test fun dockCardsKeepAutoSizeWhenColumnsAreChosen() {
        // Auto (typically 5) leaves the icon full size. A chosen 5 or 6 must not shrink the dock cards (#190).
        assertEquals(1f, GridSize.dockIconScale(null))
        assertEquals(1f, GridSize.dockIconScale(5))
        assertEquals(1f, GridSize.dockIconScale(6))
        // Card lists still shrink at those column counts.
        assertEquals(0.8f, GridSize.iconScale(5))
        assertEquals(0.72f, GridSize.iconScale(6))
    }

    @Test fun stepGoesFromAutoThroughOneToTheMaximum() {
        assertEquals(1, GridSize.step(null, up = true, max = 6))
        assertEquals(2, GridSize.step(1, up = true, max = 6))
        assertEquals(6, GridSize.step(6, up = true, max = 6))
        assertEquals(5, GridSize.step(6, up = false, max = 6))
        assertNull(GridSize.step(1, up = false, max = 6))
        assertNull(GridSize.step(null, up = false, max = 6))
    }

    @Test fun homeIconsShrinkOnlyWhenCellsGetTooNarrow() {
        // Auto columns always leave room, so the icon keeps its size.
        val auto = HomeGrid.columns(411f, HomeGrid.minCellWidth(48f))
        assertEquals(48f, HomeGrid.iconSize(48f, 411f, auto))
        // A chosen column count shrinks the icon only when it no longer fits the cell with its padding.
        assertEquals(48f, HomeGrid.iconSize(48f, 360f, 6))
        assertTrue(HomeGrid.iconSize(56f, 360f, 6) < 56f)
        assertTrue(HomeGrid.iconSize(56f, 360f, 6) >= 48f)
    }

    @Test fun hiddenAppsKeepTheDrawerGridSizeTheyFollowed() {
        val store = MapStore(mutableMapOf(GridSize.columnsKey(GridSurface.Drawer) to 3, GridSize.labelsKey(GridSurface.Drawer) to false, GridSize.PREF_MIGRATED to true))
        val settings = GridSettingsStore(store).load(null)
        assertEquals(GridSpec(3, false), settings[GridSurface.HiddenApps])
        // From then on it is its own setting.
        GridSettingsStore(store).save(GridSurface.Drawer, GridSpec(5, true))
        assertEquals(GridSpec(3, false), GridSettingsStore(store).load(null)[GridSurface.HiddenApps])
    }

    @Test fun settingsIsOneColumnAndNotAnOption() {
        val store = MapStore()
        val grid = GridSettingsStore(store)
        grid.save(GridSurface.Settings, GridSpec(2, false))
        assertFalse(store.contains(GridSize.columnsKey(GridSurface.Settings)))
        val settings = grid.load(null)
        assertEquals(1, settings[GridSurface.Settings].columns)
        assertFalse(GridSurface.Settings.configurable)
        // It no longer follows the drawer.
        assertEquals(1, ScreenSpecs.listColumns(GridSurface.Settings, settings[GridSurface.Settings], autoSingleColumn = false, smallestWidthDp = 412))
    }

    @Test fun rowsAreSavedPerScreen() {
        val store = MapStore()
        val grid = GridSettingsStore(store)
        grid.save(GridSurface.Home, GridSpec(4, true, rows = 5))
        assertEquals(GridSpec(4, false, 5), grid.load(null)[GridSurface.Home])
        grid.save(GridSurface.Home, GridSpec(4, true, rows = null))
        assertNull(grid.load(null)[GridSurface.Home].rows)
        assertEquals("4 × 5", GridSize.sizeLabel(4, 5))
        assertEquals("Auto", GridSize.sizeLabel(null, null))
    }
}
