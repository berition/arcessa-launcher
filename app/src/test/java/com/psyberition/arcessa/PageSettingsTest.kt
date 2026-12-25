package com.psyberition.arcessa

import com.psyberition.arcessa.data.AppRepository
import com.psyberition.arcessa.data.CellState
import com.psyberition.arcessa.data.DockFull
import com.psyberition.arcessa.data.DockGrid
import com.psyberition.arcessa.data.DockRows
import com.psyberition.arcessa.data.GridCardState
import com.psyberition.arcessa.data.GridCards
import com.psyberition.arcessa.data.GridEnv
import com.psyberition.arcessa.data.GridPicker
import com.psyberition.arcessa.data.GridSettings
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.GridSpec
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.ScreenSpecs
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.SettingId
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.ui.buildSettingEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The per-page grid size cards (#49), the Dock category (#45) and the dock-full jump (#52). */
class PageSettingsTest {
    private val app = AppInfo("Arcessa Launcher", "1.5.0", 40, "com.psyberition.arcessa")
    private val env = GridEnv(maxColumns = 6, smallestWidthDp = 360, autoSingleColumn = false, dockRows = 2, dockRowsMax = 3, dockFitPerRow = 5)
    private fun entries(settings: GridSettings = GridSettings(), env: GridEnv = this.env) =
        buildSettingEntries(isDefaultLauncher = true, iconPackLabel = "System icons", style = IconStyle(), app = app, gridSettings = settings, gridEnv = env)

    private fun card(surface: GridSurface, settings: GridSettings = GridSettings()) = GridCards.state(surface, settings, env)

    // ---- Auto logic ----

    @Test fun columnsAndRowsHaveSeparateAutoSwitches() {
        val home = card(GridSurface.Home, GridSettings().with(GridSurface.Home, GridSpec(columns = 4, rows = null)))
        assertEquals(4, home.columns)
        assertNull(home.rows)
        // Turning rows Auto off settles on the default rows, leaving the columns alone.
        assertEquals(5, GridPicker.toggleRowsAuto(home))
        assertNull(GridPicker.toggleColumnsAuto(home))
        val both = card(GridSurface.Home, GridSettings().with(GridSurface.Home, GridSpec(columns = 4, rows = 6)))
        assertNull(GridPicker.toggleRowsAuto(both))
        assertNull(GridPicker.toggleColumnsAuto(both))
    }

    @Test fun autoOffKeepsWhatAutoMeant() {
        // A card list on Auto is two columns here (not single column); turning Auto off keeps two.
        val drawer = card(GridSurface.Drawer)
        assertNull(drawer.columns)
        assertEquals(2, GridPicker.toggleColumnsAuto(drawer))
        assertEquals(1, GridPicker.toggleColumnsAuto(GridCards.state(GridSurface.Drawer, GridSettings(), env.copy(autoSingleColumn = true))))
        // The dock's Auto columns are what a row holds right now; Auto rows are what the screen allows.
        val dock = card(GridSurface.Dock)
        assertEquals(5, GridPicker.toggleColumnsAuto(dock))
        assertEquals(1, GridPicker.toggleRowsAuto(dock.copy(rows = null, autoRows = null, defaultRows = 1)))
    }

    @Test fun aTapLeavesAnAutoAxisAlone() {
        val bothAuto = card(GridSurface.Home)
        assertEquals(3 to 4, GridPicker.pick(bothAuto, 3, 4))
        val columnsOnly = bothAuto.copy(columns = 5, rows = null)
        assertEquals(2 to null, GridPicker.pick(columnsOnly, 2, 4))
        val rowsOnly = bothAuto.copy(columns = null, rows = 5)
        assertEquals(null to 2, GridPicker.pick(rowsOnly, 4, 2))
        val manual = bothAuto.copy(columns = 5, rows = 5)
        assertEquals(2 to 3, GridPicker.pick(manual, 2, 3))
        // Lists have no rows to pick.
        assertEquals(1 to null, GridPicker.pick(card(GridSurface.History), 1, 1))
    }

    @Test fun tapsStayWithinWhatThisScreenOffers() {
        val home = card(GridSurface.Home)
        assertEquals(6 to GridSize.MAX_HOME_ROWS, GridPicker.pick(home, 99, 99))
        assertEquals(DockRows.MAX, card(GridSurface.Dock).maxRows)
    }

    @Test fun theDefaultSizeIsMarkedPerSurface() {
        val home = card(GridSurface.Home)
        assertTrue(GridPicker.isDefault(home, 4, 5))
        assertFalse(GridPicker.isDefault(home, 4, 4))
        assertEquals("4 × 5", GridPicker.defaultLabel(home))
        val large = GridCards.state(GridSurface.Home, GridSettings(), env.copy(smallestWidthDp = 900, maxColumns = 10))
        assertEquals("8 × 6", GridPicker.defaultLabel(large))
        // A list's default is its Auto columns; the dock's is one row of what fits.
        assertTrue(GridPicker.isDefault(card(GridSurface.Drawer), 2, 1))
        assertTrue(GridPicker.isDefault(card(GridSurface.Dock), 5, 1))
    }

    @Test fun cellsAreLitByWhatIsPickedOrWhatAutoCovers() {
        val manual = card(GridSurface.Home).copy(columns = 3, rows = 2)
        assertEquals(CellState.On, GridPicker.cell(manual, 3, 2))
        assertEquals(CellState.Off, GridPicker.cell(manual, 4, 1))
        assertEquals(CellState.Off, GridPicker.cell(manual, 1, 3))
        assertEquals(CellState.Auto, GridPicker.cell(manual.copy(rows = null), 3, 7))
        assertEquals(CellState.Auto, GridPicker.cell(card(GridSurface.Drawer), 2, 1))
        assertEquals(CellState.Off, GridPicker.cell(card(GridSurface.Drawer), 3, 1))
    }

    @Test fun valuesReadAsASize() {
        assertEquals("Auto", GridPicker.valueLabel(card(GridSurface.Home)))
        assertEquals("4 × Auto", GridPicker.valueLabel(card(GridSurface.Home).copy(columns = 4)))
        assertEquals("Auto × 3", GridPicker.valueLabel(card(GridSurface.Home).copy(rows = 3)))
        assertEquals("Auto (2)", GridPicker.valueLabel(card(GridSurface.Drawer)))
        assertEquals("3", GridPicker.valueLabel(card(GridSurface.Results).copy(columns = 3)))
    }

    @Test fun dockRowsAutoIsOffByDefaultAndTakesTheScreensMostWhenOn() {
        val off = GridCards.state(GridSurface.Dock, GridSettings(), env.copy(dockRowsAuto = false, dockRows = 2))
        assertEquals(2, off.rows)
        assertNull(GridCards.state(GridSurface.Dock, GridSettings(), env.copy(dockRowsAuto = true)).rows)
        assertEquals(2, DockRows.effective(chosen = 2, auto = false, max = 3))
        assertEquals(3, DockRows.effective(chosen = 1, auto = true, max = 3))
        assertEquals(1, DockRows.effective(chosen = 3, auto = false, max = 1))
        assertEquals(1, DockRows.effective(chosen = 1, auto = true, max = 0))
    }

    @Test fun theDefaultSizeIsFixedAndDoesNotFollowAManualSetOrAnAutoToggle() {
        for (surface in GridSurface.entries.filter { it.configurable }) {
            val fresh = card(surface)
            val manual = GridSettings().with(surface, GridSpec(columns = 2, labels = fresh.labels, rows = if (fresh.rowsChoosable) 2 else null))
            val afterManual = card(surface, manual)
            assertEquals("$surface default columns after a manual set", fresh.defaultColumns, afterManual.defaultColumns)
            assertEquals("$surface default rows after a manual set", fresh.defaultRows, afterManual.defaultRows)
            assertEquals("$surface default label after a manual set", GridPicker.defaultLabel(fresh), GridPicker.defaultLabel(afterManual))
            // Auto toggled off on each axis, then back on.
            val toggled = afterManual.spec(columns = GridPicker.toggleColumnsAuto(afterManual), rows = GridPicker.toggleRowsAuto(afterManual))
            val afterToggle = card(surface, manual.with(surface, toggled))
            assertEquals("$surface default columns after an Auto toggle", fresh.defaultColumns, afterToggle.defaultColumns)
            assertEquals("$surface default rows after an Auto toggle", fresh.defaultRows, afterToggle.defaultRows)
            val back = afterToggle.spec(columns = GridPicker.toggleColumnsAuto(afterToggle), rows = GridPicker.toggleRowsAuto(afterToggle))
            val afterBack = card(surface, manual.with(surface, back))
            assertEquals("$surface default columns after Auto is back on", fresh.defaultColumns, afterBack.defaultColumns)
            assertEquals("$surface default rows after Auto is back on", fresh.defaultRows, afterBack.defaultRows)
        }
    }

    @Test fun theDockDefaultIsWhatFitsARowAndOneRowWhateverIsChosen() {
        // Auto showed 5 × 1, then a manual 2 columns showed 2 × 1. It stays 5 × 1.
        val two = card(GridSurface.Dock, GridSettings().with(GridSurface.Dock, GridSpec(columns = 2)))
        assertEquals("5 × 1", GridPicker.defaultLabel(card(GridSurface.Dock)))
        assertEquals("5 × 1", GridPicker.defaultLabel(two))
        assertEquals(5, two.autoColumns)
        assertTrue(GridPicker.isDefault(two, 5, 1))
        assertFalse(GridPicker.isDefault(two, 2, 1))
        // Rows set by hand, or rows on Auto, don't move it either.
        assertEquals("5 × 1", GridPicker.defaultLabel(GridCards.state(GridSurface.Dock, GridSettings(), env.copy(dockRows = 3, dockRowsAuto = true))))
        assertEquals("5 × 1", GridPicker.defaultLabel(GridCards.state(GridSurface.Dock, GridSettings(), env.copy(dockRows = 2))))
    }

    @Test fun listAndHomeDefaultsAreTheOutOfBoxSizes() {
        for (surface in listOf(GridSurface.History, GridSurface.Drawer, GridSurface.Results, GridSurface.HiddenApps)) {
            assertEquals("$surface", "2", GridPicker.defaultLabel(card(surface)))
            assertEquals("$surface", "1", GridPicker.defaultLabel(GridCards.state(surface, GridSettings().with(surface, GridSpec(columns = 4)), env.copy(autoSingleColumn = true))))
        }
        assertEquals("4 × 5", GridPicker.defaultLabel(card(GridSurface.Home, GridSettings().with(GridSurface.Home, GridSpec(columns = 6, rows = 3)))))
    }

    // ---- Settings structure ----






    @Test fun cardsAreFoundBySearch() {
        val all = entries()
        assertTrue(com.psyberition.arcessa.ui.filterSettings(all, "dock grid size").any { it.id == SettingId.gridCard(GridSurface.Dock) })
        assertTrue(com.psyberition.arcessa.ui.filterSettings(all, "columns rows auto").size >= 5)
    }

    // ---- Preference keys stay as they were ----

    @Test fun preferenceKeysAreUnchanged() {
        assertEquals("grid_columns_home", GridSize.columnsKey(GridSurface.Home))
        assertEquals("grid_columns_dock", GridSize.columnsKey(GridSurface.Dock))
        assertEquals("grid_columns_history", GridSize.columnsKey(GridSurface.History))
        assertEquals("grid_columns_drawer", GridSize.columnsKey(GridSurface.Drawer))
        assertEquals("grid_columns_results", GridSize.columnsKey(GridSurface.Results))
        assertEquals("grid_columns_hidden_apps", GridSize.columnsKey(GridSurface.HiddenApps))
        assertEquals("grid_rows_home", GridSize.rowsKey(GridSurface.Home))
        assertEquals("grid_labels_dock", GridSize.labelsKey(GridSurface.Dock))
        assertEquals("grid_labels_hidden_apps", GridSize.labelsKey(GridSurface.HiddenApps))
        assertEquals("grid_size_migrated", GridSize.PREF_MIGRATED)
        assertEquals("grid_hidden_migrated", GridSize.PREF_HIDDEN_MIGRATED)
        assertEquals("dock_rows", DockRows.PREF)
        assertEquals("dock_sort", AppRepository.PREF_DOCK_SORT)
        assertEquals("exclude_favorites", AppRepository.PREF_EXCLUDE_FAVORITES)
        assertEquals("home_mode", AppRepository.PREF_HOME_MODE)
        assertEquals("left_handed", AppRepository.PREF_LEFT_HANDED)
        assertEquals("colored_cards", AppRepository.PREF_COLORED_CARDS)
        // The one new key is the dock rows' Auto flag; it is off unless the user switches it on.
        assertEquals("dock_rows_auto", DockRows.PREF_AUTO)
    }

    @Test fun settingRowIdsOfTheMovedSettingsAreUnchanged() {
        assertEquals("dock_order", SettingId.DockOrder)
        assertEquals("exclude_favorites", SettingId.ExcludeFavorites)
        assertEquals("show_history_on_open", SettingId.ShowHistoryOnOpen)
        assertEquals("hidden_apps", SettingId.HiddenApps)
    }

    // ---- The full-dock snackbar (#52) ----


    // ---- Turning Auto off keeps the size on screen (#58 review) ----

    @Test fun turningDockAutoOffKeepsTheSizeShown() {
        // Auto rows drawn as 4 x 2 (the Auto max is 3): off keeps 2 rows, not the 3 the card sends.
        val dock = card(GridSurface.Dock)
        val rowsOff = dock.spec(rows = GridPicker.toggleRowsAuto(dock.copy(rows = null)))
        assertEquals(3, rowsOff.rows)
        val kept = GridPicker.dockAutoOff(columnsWereAuto = true, rowsWereAuto = true, next = rowsOff, shownRows = 2, maxRows = 3)
        assertEquals(GridSpec(columns = null, rows = 2, labels = rowsOff.labels), kept)
        // A tap that takes both axes off Auto picks the tapped cell.
        val tap = GridSpec(columns = 2, rows = 3, labels = dock.labels)
        assertEquals(tap, GridPicker.dockAutoOff(true, true, tap, shownRows = 2, maxRows = 3))
        // Turning Auto on, or changing a fixed size, is left alone; unmeasured keeps what the card sent.
        val on = GridSpec(columns = null, rows = null, labels = dock.labels)
        assertEquals(on, GridPicker.dockAutoOff(false, false, on, 2, 3))
        assertEquals(rowsOff, GridPicker.dockAutoOff(true, true, rowsOff, shownRows = null, maxRows = 3))
    }

    @Test fun turningAutoColumnsOffOnAOneRowDockKeepsTheAutoLabelNumber() {
        // Manny's repro: 1-row dock, Columns "Auto (5)", Home draws one row with all 8 favorites.
        // The drawn width is 8 slots there, which used to be clamped to the max, 6 x 1.
        // The dock's rows live in their own setting (env.dockRows), not in the grid spec.
        val oneRow = env.copy(dockRows = 1, dockRowsAuto = false)
        val dock = GridCards.state(GridSurface.Dock, GridSettings().with(GridSurface.Dock, GridSpec(columns = null)), oneRow)
        assertEquals("Auto (5)", GridPicker.columnsLabel(dock))
        assertEquals(1, dock.rows)
        val drawnOnOneAutoRow = DockGrid.of(content = 8, fixedColumns = null, perRow = 5, rows = 1).columns
        assertEquals(8, drawnOnOneAutoRow)
        val colsOff = dock.spec(columns = GridPicker.toggleColumnsAuto(dock))
        val saved = GridPicker.dockAutoOff(columnsWereAuto = true, rowsWereAuto = false, next = colsOff, shownRows = 1, maxRows = 3)
        assertEquals(5, saved.columns)
        assertEquals(1, saved.rows)
    }

    @Test fun theFrozenColumnsAlwaysEqualTheAutoLabelNumber() {
        for (fit in 1..6) {
            for (rows in listOf(null, 1, 2, 3)) {
                val dock = card(GridSurface.Dock, GridSettings().with(GridSurface.Dock, GridSpec(columns = null, rows = rows)))
                    .let { GridCards.state(GridSurface.Dock, GridSettings().with(GridSurface.Dock, GridSpec(columns = null, rows = rows)), env.copy(dockFitPerRow = fit, dockRowsAuto = rows == null)) }
                val label = GridPicker.columnsLabel(dock)
                if (!label.startsWith("Auto (")) continue
                val labelNumber = label.removePrefix("Auto (").removeSuffix(")").toInt()
                val colsOff = dock.spec(columns = GridPicker.toggleColumnsAuto(dock))
                for (shownRows in listOf(null, 1, 2, 3)) {
                    val saved = GridPicker.dockAutoOff(true, dock.rows == null, colsOff, shownRows, 3)
                    assertEquals("fit $fit rows $rows shown $shownRows", labelNumber, saved.columns)
                }
            }
        }
    }
}
