package com.psyberition.arcessa.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Grid size Auto rows and the screen-size maximum (#166). */
class GridAutoRowsTest {
    /** The Grid home's own fit-rows calculation (FreeArrangeHome), written out independently. */
    private fun homeFitRows(widthDp: Float, heightDp: Float, fixedColumns: Int?, iconDp: Float, labels: Boolean): Int {
        val columns = fixedColumns?.coerceAtLeast(1)
            ?: HomeGrid.columns(widthDp, HomeGrid.minCellWidth(iconDp), 12f)
        val shownLabels = NameTags.visible(labels, columns)
        val tileIcon = HomeGrid.iconSize(iconDp, widthDp, columns, 12f, 7f)
        val naturalCellHeight = tileIcon + if (shownLabels) 18f else 12f
        return HomeGrid.rows(heightDp, naturalCellHeight).coerceAtLeast(1)
    }

    // Grid areas roughly as drawn: a compact phone, a Pixel 9 Pro XL (448 x 997 dp screen), and tablets.
    private val areas = listOf(
        360f to 640f,
        411f to 760f,
        448f to 820f,
        600f to 860f,
        840f to 1100f,
        997f to 300f,
    )

    @Test fun autoRowsMatchTheHomeGridsFitRows() {
        for ((w, h) in areas) {
            for (columns in listOf(null, 1, 2, 3, 4, 5, 6, 8)) {
                for (icon in listOf(44f, 56f)) {
                    for (labels in listOf(true, false)) {
                        assertEquals(
                            "$w x $h, columns $columns, icon $icon, labels $labels",
                            homeFitRows(w, h, columns, icon, labels),
                            GridSize.homeAutoRows(w, h, columns, icon, labels),
                        )
                    }
                }
            }
        }
    }

    @Test fun autoRowsAreAtLeastOneInAnEmptyArea() {
        assertEquals(1, GridSize.homeAutoRows(448f, 0f, null, 44f, true))
    }

    @Test fun previewAutoRowsAreWhatAutoDrawsNotTheLastChosenCount() {
        // Pixel 9 Pro XL grid area; Auto fits more than the old 8-row maximum.
        val auto = GridSize.homeAutoRows(448f, 820f, 4, 44f, true)
        assertTrue("Auto fits more than 8 rows here: $auto", auto > 8)
        val env = GridEnv(maxColumns = GridSize.maxColumns(448), smallestWidthDp = 448, homeAutoRows = auto, maxHomeRows = GridSize.maxHomeRows(997, auto, null))

        // Rows on Auto: the card shows the Auto rows.
        val onAuto = GridCards.state(GridSurface.Home, GridSettings(), env)
        assertNull(onAuto.rows)
        assertEquals(auto, onAuto.autoRows)
        assertEquals(auto, onAuto.shownRows)

        // A fixed row count is drawn as chosen, and the card's Auto value stays the Auto rows.
        val fixed = GridSettings().with(GridSurface.Home, GridSpec(columns = 4, rows = 5))
        val chosen = GridCards.state(GridSurface.Home, fixed, env.copy(homeShownRows = 5))
        assertEquals(5, chosen.rows)
        assertEquals(5, chosen.shownRows)
        assertEquals(auto, chosen.autoRows)

        // Switching back to Auto: even though the last Home draw had 5 rows, Auto is what Auto fits.
        val backToAuto = GridCards.state(GridSurface.Home, GridSettings().with(GridSurface.Home, GridSpec(columns = 4)), env.copy(homeShownRows = 5))
        assertNull(backToAuto.rows)
        assertEquals(auto, backToAuto.autoRows)
        assertEquals(auto, backToAuto.shownRows)
        assertTrue(backToAuto.maxRows >= auto)
    }

    @Test fun withoutComputedAutoRowsTheLastDrawnSizeStandsIn() {
        val state = GridCards.state(GridSurface.Home, GridSettings(), GridEnv(homeShownRows = 6))
        assertNull(state.autoRows)
        assertEquals(6, state.shownRows)
        assertEquals(GridSize.MAX_HOME_ROWS, state.maxRows)
    }

    @Test fun savedHomeRowsAboveEightAreKept() {
        val saved = GridSettings().with(GridSurface.Home, GridSpec(rows = 12))
        val state = GridCards.state(GridSurface.Home, saved, GridEnv(maxHomeRows = GridSize.maxHomeRows(800, null, 12)))
        assertEquals(12, state.rows)
        assertEquals(12, state.shownRows)
        assertTrue(state.maxRows >= 12)
    }

    @Test fun maximaScaleWithTheScreen() {
        // Compact phone: the old limits stay.
        assertEquals(6, GridSize.maxColumns(360))
        assertEquals(15, GridSize.maxHomeRows(800))
        // Large / high-resolution phone, Pixel 9 Pro XL at 448 x 997 dp.
        assertEquals(8, GridSize.maxColumns(448))
        assertEquals(19, GridSize.maxHomeRows(997))
        // Tablets.
        assertEquals(11, GridSize.maxColumns(600))
        assertEquals(18, GridSize.maxHomeRows(960))
        assertEquals(16, GridSize.maxColumns(840))
        assertEquals(25, GridSize.maxHomeRows(1340))
        // Never below the old limits.
        for (w in 200..1400 step 20) {
            assertTrue(GridSize.maxColumns(w) >= 6)
            assertTrue(GridSize.maxHomeRows(w) >= GridSize.MAX_HOME_ROWS)
        }
    }

    @Test fun maximaNeverCutOffAutoOrSavedRows() {
        // The screen's own maximum (one row per 52 dp of height) when it is higher...
        assertEquals(15, GridSize.maxHomeRows(800, autoRows = 14))
        assertEquals(15, GridSize.maxHomeRows(800, savedRows = 12))
        assertEquals(19, GridSize.maxHomeRows(997, autoRows = 15, savedRows = 11))
        // ...and Auto or a saved choice when that is higher than the screen's maximum.
        assertEquals(22, GridSize.maxHomeRows(800, autoRows = 22))
        assertEquals(21, GridSize.maxHomeRows(800, savedRows = 21))
        val state = GridCards.state(
            GridSurface.Home,
            GridSettings().with(GridSurface.Home, GridSpec(rows = 12)),
            GridEnv(homeAutoRows = 14, maxHomeRows = GridSize.maxHomeRows(800, 14, 12)),
        )
        assertEquals(15, state.maxRows)
        assertEquals(12, state.rows)
    }

    @Test fun typedCountAcceptsUpToTheAxisMaximum() {
        assertEquals(12, TypedCount.max(6))
        assertEquals(12, TypedCount.max(12))
        assertEquals(19, TypedCount.max(19))
        // No maximum given: 1 to 12, as before.
        assertEquals(12, TypedCount.parse("12"))
        assertNull(TypedCount.parse("13"))
        // A screen maximum below 12 still accepts up to 12.
        assertEquals(12, TypedCount.parse("12", 8))
        assertNull(TypedCount.parse("13", 8))
        // A higher screen maximum accepts up to it.
        assertEquals(19, TypedCount.parse(" 19 ", 19))
        assertNull(TypedCount.parse("20", 19))
        assertNull(TypedCount.parse("0", 19))
        assertNull(TypedCount.parse("x", 19))
    }
}
