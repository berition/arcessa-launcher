package com.psyberition.arcessa.data

/** What the screen and the launcher say about the sizes a grid card can offer. Nothing here depends on a grid size the user chose. */
data class GridEnv(
    /** The most columns a surface may have on this screen (see [GridSize.maxColumns]). */
    val maxColumns: Int = GridSize.PHONE_MAX_COLUMNS,
    /** The screen's smallest width in dp, which picks the Home default. */
    val smallestWidthDp: Int = 360,
    /** What Auto means for a card list's columns: 1 when true, 2 when false. */
    val autoSingleColumn: Boolean = false,
    /** The dock's chosen rows, whether they are Auto, and the most this screen allows. */
    val dockRows: Int = DockRows.DEFAULT,
    val dockRowsAuto: Boolean = false,
    val dockRowsMax: Int = 1,
    /** How many favorites fit in one dock row on this screen: the dock's Auto columns and its default columns. */
    val dockFitPerRow: Int? = null,
    /** The Grid home's size as drawn on screen (columns, rows), which leaving Auto on its wheels starts from. */
    val homeShownColumns: Int? = null,
    val homeShownRows: Int? = null,
    /** The dock's size as drawn on screen (columns, rows), which leaving Auto on its wheels starts from. */
    val dockShownColumns: Int? = null,
    val dockShownRows: Int? = null,
    /** Whether "Large icons" is on: the preview draws icons as the screens do. */
    val largeIcons: Boolean = false,
    /**
     * The rows Auto gives the Grid home right now, worked out as the home grid does it (#166); null when
     * not known, and the last drawn size ([homeShownRows]) stands in.
     */
    val homeAutoRows: Int? = null,
    /** The most rows the Grid home's picker offers on this screen (#166). */
    val maxHomeRows: Int = GridSize.MAX_HOME_ROWS,
)

/**
 * One surface's grid size card in Settings: what is chosen ([columns] and [rows], null = Auto), what
 * Auto means right now ([autoColumns], [autoRows], null when it has no fixed number), the size a
 * fresh install has ([defaultColumns], [defaultRows]) and how far the picker goes.
 */
data class GridCardState(
    val surface: GridSurface,
    val columns: Int?,
    val rows: Int?,
    val labels: Boolean,
    val autoColumns: Int?,
    val autoRows: Int?,
    val defaultColumns: Int?,
    val defaultRows: Int?,
    val maxColumns: Int,
    val maxRows: Int,
    val rowsChoosable: Boolean,
    /** The size this surface is drawn at on screen right now, for an axis on Auto; null when not known. */
    val shownColumns: Int? = null,
    val shownRows: Int? = null,
    /** Whether "Large icons" is on: the preview draws icons as the screens do. */
    val largeIcons: Boolean = false,
) {
    /** The picked sizes as a [GridSpec], keeping the name tag choice. */
    fun spec(columns: Int? = this.columns, rows: Int? = this.rows): GridSpec =
        GridSpec(columns = columns, labels = labels, rows = if (rowsChoosable) rows else null)
}

/** The grid size cards: what each shows, and what a tap or an Auto switch changes. */
object GridCards {
    /** The card of [surface] for the saved [settings] on the screen described by [env]. */
    fun state(surface: GridSurface, settings: GridSettings, env: GridEnv): GridCardState {
        val spec = settings[surface]
        val maxColumns = env.maxColumns.coerceAtLeast(1)
        val home = GridSize.firstRunHome(env.smallestWidthDp)
        val autoColumns = when {
            surface.isCardList -> if (env.autoSingleColumn) 1 else 2
            surface == GridSurface.Dock -> env.dockFitPerRow
            else -> null
        }
        return when (surface) {
            GridSurface.Home -> {
                // Auto rows are what the home grid fits now, not the rows of the last Home draw, which may
                // have been a chosen count (#166).
                val autoRows = env.homeAutoRows
                GridCardState(
                    surface, spec.columns?.coerceAtMost(maxColumns), spec.rows, spec.labels,
                    autoColumns = null, autoRows = autoRows,
                    defaultColumns = home.columns, defaultRows = home.rows,
                    maxColumns = maxColumns,
                    maxRows = maxOf(env.maxHomeRows, GridSize.MAX_HOME_ROWS, autoRows ?: 0, spec.rows ?: 0),
                    rowsChoosable = true,
                    shownColumns = spec.columns ?: env.homeShownColumns,
                    shownRows = spec.rows ?: autoRows ?: env.homeShownRows,
                    largeIcons = env.largeIcons,
                )
            }
            GridSurface.Dock -> {
                val maxRows = env.dockRowsMax.coerceIn(1, DockRows.MAX)
                GridCardState(
                    surface, spec.columns?.coerceAtMost(maxColumns), if (env.dockRowsAuto) null else DockRows.clamp(env.dockRows, maxRows), spec.labels,
                    autoColumns = autoColumns, autoRows = maxRows,
                    // The out-of-box dock: Auto columns (what fits a row) and one row. Never the chosen size.
                    defaultColumns = env.dockFitPerRow, defaultRows = DockRows.DEFAULT,
                    maxColumns = maxColumns, maxRows = maxRows, rowsChoosable = true,
                    shownColumns = spec.columns ?: env.dockShownColumns ?: autoColumns,
                    shownRows = (if (env.dockRowsAuto) null else env.dockRows) ?: env.dockShownRows,
                largeIcons = env.largeIcons,
                )
            }
            else -> GridCardState(
                surface, spec.columns?.coerceAtMost(maxColumns), null, spec.labels,
                autoColumns = autoColumns, autoRows = null,
                // The out-of-box list: Auto columns, which is one or two by screen size and font size.
                defaultColumns = autoColumns, defaultRows = null,
                maxColumns = maxColumns, maxRows = 1, rowsChoosable = false,
                shownColumns = spec.columns ?: autoColumns,
                largeIcons = env.largeIcons,
            )
        }
    }
}

/** How a cell of the picker is drawn. */
enum class CellState { Off, Auto, On }

/** The rules of the grid size card: the Auto switches, what a tap on a cell changes, and how cells are lit. */
object GridPicker {
    /** The columns after the Auto switch is flipped: Auto settles on what Auto means now (or the default), a number goes back to Auto. */
    fun toggleColumnsAuto(state: GridCardState): Int? =
        if (state.columns == null) (state.autoColumns ?: state.defaultColumns ?: 1).coerceIn(1, state.maxColumns) else null

    /** The rows after the Auto switch is flipped, the same way; null for a surface whose rows can't be chosen. */
    fun toggleRowsAuto(state: GridCardState): Int? = when {
        !state.rowsChoosable -> null
        state.rows == null -> (state.autoRows ?: state.defaultRows ?: 1).coerceIn(1, state.maxRows)
        else -> null
    }

    /**
     * The columns and rows after a tap on the cell [column] by [row]. An axis that is on Auto stays Auto
     * until its switch is turned off, so a tap only picks the other one; with both on Auto, the tap
     * picks both. A surface whose rows can't be chosen only picks columns.
     */
    fun pick(state: GridCardState, column: Int, row: Int): Pair<Int?, Int?> {
        val columnAuto = state.columns == null
        val rowAuto = state.rowsChoosable && state.rows == null
        val c = column.coerceIn(1, state.maxColumns)
        val r = row.coerceIn(1, state.maxRows)
        return when {
            !state.rowsChoosable -> c to null
            columnAuto && rowAuto -> c to r
            columnAuto -> null to r
            rowAuto -> c to null
            else -> c to r
        }
    }

    /** How the cell [column] by [row] is drawn: On inside a picked size, Auto inside what Auto covers, otherwise Off. */
    fun cell(state: GridCardState, column: Int, row: Int): CellState {
        val columnAuto = state.columns == null
        val rowAuto = state.rowsChoosable && state.rows == null
        val columnIn = (state.columns ?: state.autoColumns)?.let { column <= it } ?: true
        val rowIn = if (!state.rowsChoosable) true else (state.rows ?: state.autoRows)?.let { row <= it } ?: true
        return when {
            !columnIn || !rowIn -> CellState.Off
            columnAuto || rowAuto -> CellState.Auto
            else -> CellState.On
        }
    }

    /** Whether the cell [column] by [row] is the surface's default size. */
    fun isDefault(state: GridCardState, column: Int, row: Int): Boolean =
        state.defaultColumns == column && (!state.rowsChoosable || state.defaultRows == row)

    /** The columns as shown: "4", or "Auto (2)" / "Auto". */
    fun columnsLabel(state: GridCardState): String =
        state.columns?.toString() ?: state.autoColumns?.let { "Auto ($it)" } ?: "Auto"

    /** The rows as shown: "5", or "Auto". */
    fun rowsLabel(state: GridCardState): String =
        state.rows?.toString() ?: state.autoRows?.takeIf { state.surface == GridSurface.Dock }?.let { "Auto (up to $it)" } ?: "Auto"

    /** The whole size as shown: "4 × 5", "4 × Auto", or just the columns for a surface without rows. */
    fun valueLabel(state: GridCardState): String = when {
        !state.rowsChoosable -> columnsLabel(state)
        state.columns == null && state.rows == null -> "Auto"
        else -> "${state.columns?.toString() ?: "Auto"} × ${state.rows?.toString() ?: "Auto"}"
    }

    /** The default size as shown, or null when it has no fixed number. */
    fun defaultLabel(state: GridCardState): String? {
        val c = state.defaultColumns ?: return null
        return if (state.rowsChoosable) "$c × ${state.defaultRows ?: 1}" else c.toString()
    }

    /**
     * The dock's grid size as saved when its card changes to [next]. Turning Auto columns off keeps what the
     * card sent, which is the number in the Columns label "Auto (N)" ([toggleColumnsAuto]). Turning Auto rows
     * off keeps the rows the dock is drawn with right now ([shownRows]), not the Auto maximum ("Auto (up to N)").
     * A tap that takes both axes off Auto at once picks the tapped cell as it is. Null [shownRows] (the dock
     * not measured yet) keeps what the card sent.
     */
    fun dockAutoOff(
        columnsWereAuto: Boolean,
        rowsWereAuto: Boolean,
        next: GridSpec,
        shownRows: Int?,
        maxRows: Int,
    ): GridSpec {
        val columnsOff = columnsWereAuto && next.columns != null
        val rowsOff = rowsWereAuto && next.rows != null
        if (columnsOff && rowsOff) return next
        if (rowsOff && shownRows != null) return next.copy(rows = shownRows.coerceIn(1, maxRows.coerceAtLeast(1)))
        return next
    }
}
