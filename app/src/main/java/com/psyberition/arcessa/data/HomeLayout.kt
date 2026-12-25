package com.psyberition.arcessa.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * What the area above the dock shows while nothing is typed (Settings > Home mode). Typing always
 * switches to the search results, whatever the mode; in Grid the history also comes up when the
 * search bar is tapped. The saved ids are the ones used before the modes were renamed ("off" was the
 * History page, "free_arrange" the arranged home), so a saved mode is read as the same mode.
 */
enum class HomeMode(val id: String, val label: String, val summary: String) {
    Minimal("minimal", "Minimal", "Just your dock and the search bar. Swipe up or start typing for history"),
    History("off", "History", "Your recent apps, contacts and shortcuts above the search bar"),
    Grid("free_arrange", "Grid", "A home grid you arrange yourself, slot by slot. Long-press anything and drag it there. Swipe up or tap the search bar to see your history"),
    ;

    companion object {
        /** The mode a new install starts in (see [HomeModeMigration]); existing users keep theirs. */
        val NEW_INSTALL: HomeMode = Grid

        /** What a mode nobody chose means on an existing install: the History page, as it always was. */
        val DEFAULT: HomeMode = History

        /** The mode saved as [id] (current or legacy); anything unknown (or nothing saved) is [DEFAULT]. */
        fun fromId(id: String?): HomeMode = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

/**
 * The one-time home mode decision when Grid became the default for new installs. Existing users keep
 * the mode they had, including one never chosen (the History page); only a new install starts in Grid,
 * with a grid size for its screen and a first page seeded so it never opens on an empty grid.
 */
object HomeModeMigration {
    /** Set once the decision has been made, so it never runs again. */
    const val PREF_MIGRATED = "home_mode_migrated"

    /** Set on a new install until its first Grid page has been seeded (apps have to be loaded first). */
    const val PREF_SEED_PENDING = "home_seed_pending"

    /** What to write: the mode to save (null = keep what is saved), and whether this is a new install's first run. */
    data class Plan(val write: HomeMode?, val firstRun: Boolean)

    /**
     * [migrated]: the flag is set already. [savedId]: the saved mode, null when never chosen.
     * [newInstall]: nothing was stored before this launch and the app was never updated.
     */
    fun plan(migrated: Boolean, savedId: String?, newInstall: Boolean): Plan = when {
        migrated -> Plan(null, firstRun = false)
        savedId != null -> Plan(null, firstRun = false)
        newInstall -> Plan(HomeMode.NEW_INSTALL, firstRun = true)
        else -> Plan(HomeMode.DEFAULT, firstRun = false)
    }

    /** A new install: no preferences were stored before this launch and the package was never updated. */
    fun isNewInstall(prefsEmpty: Boolean, firstInstallTime: Long, lastUpdateTime: Long): Boolean =
        prefsEmpty && firstInstallTime == lastUpdateTime
}

/**
 * What a new install's first Grid page holds, so it never opens empty: the device's default apps (phone,
 * messages, browser, camera) first, then the other apps A to Z, up to [count] (one row of the grid). The
 * dock's favorites ([dock]) are left out: they are on screen in the dock already. Keys are kept once, in
 * that order; slot 0 is the thumb corner. [apps] come in the order wanted (A to Z).
 */
object HomeSeed {
    fun pick(dock: List<String>, defaults: List<String>, apps: List<String>, count: Int): List<String> {
        val inDock = dock.toHashSet()
        return (defaults + apps).filter { it.isNotBlank() && it !in inDock }.distinct().take(count.coerceAtLeast(0))
    }
}

/**
 * "Show history on open" (Settings > Home, #200) replaces the Home mode setting. Home is always the Grid
 * home; when this is on, opening Home or coming back to it starts with the history sheet open over the
 * grid, and it can still be swiped down to reach the grid (and swiped up again later).
 *
 * Default off for a new install. An existing install that was on History mode (saved "off", or never
 * chosen, which was the History page) gets it on; Grid and Minimal get it off.
 */
object ShowHistoryOnOpen {
    const val PREF = "show_history_on_open"

    /** New installs start with the history closed. */
    const val DEFAULT = false

    /**
     * The toggle an install gets from its Home mode when the toggle was never saved.
     * [savedHomeMode]: the saved home_mode id (current or legacy), null when never chosen.
     * [newInstall]: nothing was stored before this launch and the app was never updated.
     */
    fun fromLegacy(savedHomeMode: String?, newInstall: Boolean): Boolean = when {
        savedHomeMode != null -> HomeMode.fromId(savedHomeMode) == HomeMode.History
        else -> !newInstall
    }

    /** The history is open when Home opens exactly when the toggle is on. */
    fun revealedOnOpen(showHistoryOnOpen: Boolean): Boolean = showHistoryOnOpen
}

/**
 * The geometry of the free-arranged home page: an ordered list of items laid on a snapping grid.
 * The order follows [HandOrder]: slot 0 sits in the bottom corner on the thumb's side (bottom-right
 * for right-handed, bottom-left for left-handed); slots fill the bottom row away from the thumb, then the row above. So
 * the first items are always the easiest to reach, and the grid grows upwards only as needed.
 */
object HomeGrid {
    private const val MIN_COLUMNS = 3
    private const val MAX_COLUMNS = 8

    /** How many columns fit [widthDp] (inside [sideMarginDp] on each side) with cells at least [minCellDp] wide. */
    fun columns(widthDp: Float, minCellDp: Float, sideMarginDp: Float = 12f): Int {
        if (minCellDp <= 0f) return MIN_COLUMNS
        return ((widthDp - sideMarginDp * 2) / minCellDp).toInt().coerceIn(MIN_COLUMNS, MAX_COLUMNS)
    }

    /** The narrowest a cell may be for icons of [iconDp]: the icon plus room for a short label. */
    fun minCellWidth(iconDp: Float): Float = iconDp + 36f

    /**
     * The icon size on a grid [columns] wide across [widthDp]: [iconDp], or smaller only when a chosen
     * column count makes cells too narrow for it with [paddingDp] kept on each side (see [SlotMetrics.homeIcon]).
     */
    fun iconSize(iconDp: Float, widthDp: Float, columns: Int, sideMarginDp: Float = 12f, paddingDp: Float = 4f): Float {
        val cell = (widthDp - sideMarginDp * 2) / columns.coerceAtLeast(1)
        return SlotMetrics.homeIcon(iconDp, cell, paddingDp)
    }

    /** How many whole rows of [cellDp] fit [heightDp]. */
    fun rows(heightDp: Float, cellDp: Float): Int =
        if (cellDp <= 0f || heightDp <= 0f) 0 else (heightDp / cellDp).toInt()

    /**
     * The height of each of [rows] rows that together fill [heightDp] exactly, so the grid always fills its
     * whole area. With no rows (or no height) it is 0.
     */
    fun stretchedCellHeight(heightDp: Float, rows: Int): Float =
        if (rows < 1 || heightDp <= 0f) 0f else heightDp / rows

    /** A cell: [row] 0 is the bottom row; [column] 0 is the leftmost column. */
    data class Cell(val row: Int, val column: Int)

    /**
     * The cell of slot [index] on a grid [columns] wide, by the app's one handedness rule
     * ([HandOrder]): bottom row first, starting in the thumb corner.
     */
    fun cellOf(index: Int, columns: Int, leftHanded: Boolean): Cell {
        val cols = columns.coerceAtLeast(1)
        // Within a row the column doesn't depend on how many items follow, so the grid is sized to this one.
        val column = HandOrder.slotOf(index, index + 1, cols, leftHanded) % cols
        return Cell(row = index / cols, column = column)
    }

    /** The slot shown in [cell], the inverse of [cellOf]. */
    fun indexOf(cell: Cell, columns: Int, leftHanded: Boolean): Int {
        val cols = columns.coerceAtLeast(1)
        // In a grid of exactly cell.row + 1 rows, the cell's row is the top one (drawing row 0).
        return HandOrder.indexAt(cell.column, (cell.row + 1) * cols, cols, leftHanded)
    }

    enum class Direction { Left, Right, Up, Down }

    /**
     * The slot next to [index] on screen in [direction], among [count] filled slots, or null at an
     * edge. Used by the screen reader's Move actions, so "Move left" always moves left on screen.
     */
    fun neighbor(index: Int, direction: Direction, columns: Int, count: Int, leftHanded: Boolean): Int? {
        if (index !in 0 until count) return null
        val cols = columns.coerceAtLeast(1)
        val cell = cellOf(index, cols, leftHanded)
        val next = when (direction) {
            Direction.Left -> cell.copy(column = cell.column - 1)
            Direction.Right -> cell.copy(column = cell.column + 1)
            Direction.Up -> cell.copy(row = cell.row + 1)
            Direction.Down -> cell.copy(row = cell.row - 1)
        }
        if (next.column !in 0 until cols || next.row < 0) return null
        return indexOf(next, cols, leftHanded).takeIf { it in 0 until count }
    }
}

/** The home page's items by page: each inner list is one page in slot order. Always at least one page. */
typealias HomePages = List<List<String>>

/** Where an item sat on the home page ([page], then [index] within it), so an undo can put it back. */
data class HomeSlot(val page: Int, val index: Int)

/**
 * The rules of the home page's contents, as plain functions over stored link keys (see [ItemKeys])
 * in slot order, one list per page ([HomePages]). Pages are swiped left to right in list order (the
 * same in either hand); every function takes the page it works on.
 *
 * Hidden apps keep their place in the stored list but are never shown while hidden, so unhiding puts
 * them back where they were. That means a hidden app does not take a cell: unhiding one on a full grid
 * leaves the last item stored but past what fits, until something is removed. Nothing here touches the
 * platform.
 */
object HomeLayout {
    /** The first page, the one the launcher opens on. */
    const val FIRST_PAGE = 0

    /** The most pages the home screen may have. */
    const val MAX_PAGES = 10

    /** Stored on a line of its own between pages. No key starts with '#', so it can't clash with one. */
    const val PAGE_SEPARATOR = "#page"

    /** An empty slot of a page, in memory. */
    const val EMPTY = ""

    /** An empty slot of a page, as stored on a line of its own. Like [PAGE_SEPARATOR] it can't clash with a key. */
    const val EMPTY_LINE = "#empty"

    /**
     * Marks a page the user added from the page menu, on a line of its own like [PAGE_SEPARATOR] (#140).
     * Such a page stays even when it is empty and left; an empty page made by carrying an item past the
     * last page has no mark and is still cleaned up when left empty. Travels with its page.
     */
    const val KEPT_LINE = "#kept"

    /**
     * Marks the user's primary home page, the one returning to the launcher lands on, on a line of its own
     * like [KEPT_LINE] (#147). Only written once a page is inserted before it (a page added to its left when
     * right-handed), so it keeps landing on the same page after that page's index moves. Without the mark
     * the landing page is [FIRST_PAGE]. Travels with its page, also through export and import.
     */
    const val HOME_LINE = "#home"

    /** What a key can be resolved against right now, for [prune]. Null sets are "not known now, keep everything". */
    class Catalog(
        /** [AppEntry.linkKey] of every installed launchable app, hidden ones included. */
        val appKeys: Set<String>,
        /** Packages with an installed app. */
        val installedPackages: Set<String>,
        /** Shortcut keys, or null while shortcuts are off or not loaded. */
        val shortcutKeys: Set<String>? = null,
        /** Contact keys, or null while contacts are off or not loaded. */
        val contactKeys: Set<String>? = null,
        /** Device setting keys the launcher knows (the whole catalog, not only the searchable ones). */
        val deviceSettingKeys: Set<String> = emptySet(),
        /** Custom link keys that exist, or null while links are not loaded. */
        val customKeys: Set<String>? = null,
        /**
         * Whether a package missing from [installedPackages] is still on the device (asked of the
         * system), so an app that is only being updated or is briefly disabled keeps its place.
         */
        val stillInstalled: (String) -> Boolean = { false },
        /**
         * The user id (the part after '#' in app and shortcut keys) of the profile the launcher runs in.
         * Only keys of that user are ever pruned: [installedPackages] and [stillInstalled] describe that
         * user alone, and a work profile or Private Space that is locked or paused lists no apps for a
         * while without them being gone. Null prunes every user, which is only right when the lists cover all.
         */
        val mainUser: String? = null,
        /** Every tag that exists (#143: folder tiles), or null while not known. A folder of a deleted tag is gone. */
        val tagNames: Set<String>? = null,
    )

    /** What [key] is stored as: a linked item counts as its contact, but a custom link stays its own tile. */
    fun canonicalKey(key: String, links: LinkState): String =
        if (ItemKeys.isCustom(key)) key else History.canonicalKey(key, links)

    /**
     * [pages] with keys canonical and no duplicates anywhere (the first one wins; a later copy leaves its
     * slot empty, so nothing else moves). Empty slots stay where they are; empty slots at the end of a
     * page are dropped. At least one page.
     */
    fun normalize(pages: HomePages, links: LinkState): HomePages {
        val seen = HashSet<String>()
        return pages.map { page ->
            withHome(withKept(trimSlots(slotsOf(page).map { if (it == EMPTY) EMPTY else canonicalKey(it, links) }.map { if (it == EMPTY || seen.add(it)) it else EMPTY }), isKept(page)), isHome(page))
        }.ifEmpty { listOf(emptyList()) }
    }

    /** Whether [page] is marked as added by the user from the page menu (see [KEPT_LINE]). */
    fun isKept(page: List<String>): Boolean = KEPT_LINE in page

    /** The slots of [page], without its kept mark. */
    fun slotsOf(page: List<String>): List<String> =
        if (isKept(page) || isHome(page)) page.filter { it != KEPT_LINE && it != HOME_LINE } else page

    /** Whether [page] is marked as the primary home page (see [HOME_LINE]). */
    fun isHome(page: List<String>): Boolean = HOME_LINE in page

    /**
     * The page returning to the launcher lands on: the one marked [HOME_LINE], else [FIRST_PAGE]. Never a page
     * added to the left of the primary home page (#147).
     */
    fun landingPage(pages: HomePages): Int = pages.indexOfFirst(::isHome).takeIf { it >= 0 } ?: FIRST_PAGE

    /** [page] with the primary home mark set to [home] (after its slots and kept mark). */
    fun withHome(page: List<String>, home: Boolean): List<String> {
        val rest = page.filter { it != HOME_LINE }
        return if (home) rest + HOME_LINE else rest
    }

    /** [page] with its kept mark set to [kept] (after its slots). */
    fun withKept(page: List<String>, kept: Boolean): List<String> =
        (if (kept) slotsOf(page) + KEPT_LINE else slotsOf(page)) + (if (isHome(page)) listOf(HOME_LINE) else emptyList())

    /**
     * Page [page] as the slots of a grid of [capacity] (null = empty), from what is stored, without its kept mark:
     * the kept mark is never a slot, even on a short kept page (#142 with #140).
     */
    fun gridSlots(page: List<String>, capacity: Int): List<String?> {
        val stored = slotsOf(page)
        return List(capacity.coerceAtLeast(0)) { i -> stored.getOrNull(i)?.takeIf { it != EMPTY } }
    }

    /**
     * [page] with its first slots replaced by [slots] (null = empty), keeping the slots stored past them and its
     * kept mark (#140), so a widget placing or moving items on a kept page never drops the mark.
     */
    fun withGridSlots(page: List<String>, slots: List<String?>): List<String> {
        val stored = slotsOf(page)
        return withHome(withKept(trimSlots(slots.map { it ?: EMPTY } + stored.drop(slots.size)), isKept(page)), isHome(page))
    }

    /** [pages] with the kept marks of [before], page by page; pages added past [before]'s end are not kept. */
    private fun carryKept(before: HomePages, pages: HomePages): HomePages =
        if (before.none { isKept(it) || isHome(it) }) pages else pages.mapIndexed { i, page ->
            val was = before.getOrNull(i)
            withHome(withKept(page, was?.let(::isKept) ?: false), was?.let(::isHome) ?: false)
        }

    /** [page] without the empty slots at its end (they are implied); a kept mark stays. */
    fun trimSlots(page: List<String>): List<String> =
        if (isKept(page) || isHome(page)) {
            slotsOf(page).dropLastWhile { it == EMPTY } + (if (isKept(page)) listOf(KEPT_LINE) else emptyList()) +
                (if (isHome(page)) listOf(HOME_LINE) else emptyList())
        } else page.dropLastWhile { it == EMPTY }

    /**
     * The key in each slot of [page] (slot 0 is the thumb corner, see [HomeGrid.cellOf]), null for an empty
     * slot. A hidden app (or a shortcut of a fully hidden package) keeps its slot but shows as empty.
     */
    fun slotKeys(
        pages: HomePages,
        links: LinkState,
        hidden: Set<String>,
        concealedPackages: Set<String>,
        page: Int = FIRST_PAGE,
    ): List<String?> {
        val keys = slotsOf(normalize(pages, links).getOrElse(page) { emptyList() })
        val visible = AppVisibility.dockKeys(keys.filter { it != EMPTY }, hidden, concealedPackages).toHashSet()
        return keys.map { key -> key.takeIf { it != EMPTY && it in visible } }
    }

    /**
     * Today's packed pages as slots that look the same: before free placement, the shown items of a page
     * filled slots 0, 1, 2... in order, and keys not shown (hidden apps, items that can't be shown) took
     * no slot. So the shown keys keep their order from slot 0 and the others follow them. Run once.
     */
    fun packedToSlots(pages: HomePages, shown: (String) -> Boolean): HomePages =
        pages.map { marked ->
            val page = slotsOf(marked)
            val keys = page.filter { it != EMPTY }
            val (on, off) = keys.partition(shown)
            withHome(withKept(on + off, isKept(marked)), isHome(marked))
        }.ifEmpty { listOf(emptyList()) }

    /** The keys of [page] to show, in slot order: without hidden apps and shortcuts of fully hidden packages. */
    fun shownKeys(
        pages: HomePages,
        links: LinkState,
        hidden: Set<String>,
        concealedPackages: Set<String>,
        page: Int = FIRST_PAGE,
    ): List<String> =
        AppVisibility.dockKeys(slotsOf(normalize(pages, links).getOrElse(page) { emptyList() }).filter { it != EMPTY }, hidden, concealedPackages)

    /** The page [key] (or what it counts as) is on, or null if it is on none. */
    fun pageOf(pages: HomePages, key: String, links: LinkState): Int? {
        val canonical = canonicalKey(key, links)
        return normalize(pages, links).indexOfFirst { canonical in it }.takeIf { it >= 0 }
    }

    /** True when [key] (or what it counts as now) is on any page. */
    fun contains(pages: HomePages, key: String, links: LinkState): Boolean = pageOf(pages, key, links) != null

    /**
     * [pages] with [key] put on [page] in slot [at] when that slot is free, otherwise in the first free slot
     * (null [at] = the first free slot); nothing else moves. Unchanged if it is on a page already. A page
     * past the end is created.
     */
    fun add(pages: HomePages, key: String, links: LinkState, at: Int? = null, page: Int = FIRST_PAGE): HomePages {
        val canonical = canonicalKey(key, links)
        val current = normalize(pages, links)
        if (current.any { canonical in it }) return current
        return carryKept(current, addToSlots(current.map(::slotsOf), canonical, at, page))
    }

    private fun addToSlots(current: HomePages, canonical: String, at: Int?, page: Int): HomePages {
        val target = page.coerceAtLeast(0)
        val grown = current + List((target + 1 - current.size).coerceAtLeast(0)) { emptyList<String>() }
        val onPage = grown[target].toMutableList()
        // Slot [at] when it is free, otherwise the first free slot (the one nearest the thumb), otherwise the next one.
        val slot = at?.takeIf { it >= 0 && (it >= onPage.size || onPage[it] == EMPTY) }
            ?: onPage.indexOf(EMPTY).takeIf { it >= 0 }
            ?: onPage.size
        while (onPage.size <= slot) onPage.add(EMPTY)
        onPage[slot] = canonical
        return grown.mapIndexed { i, keys -> if (i == target) onPage else keys }
    }

    /** [pages] without [key] (or what counts as it), plus the slot it had (null if it wasn't there), for undo. */
    fun remove(pages: HomePages, key: String, links: LinkState): Pair<HomePages, HomeSlot?> {
        val canonical = canonicalKey(key, links)
        val current = normalize(pages, links)
        val page = current.indexOfFirst { canonical in it }
        if (page < 0) return current to null
        val index = current[page].indexOf(canonical)
        // Its slot is left empty; nothing else moves.
        return current.mapIndexed { i, keys ->
            if (i == page) withHome(withKept(trimSlots(slotsOf(keys).mapIndexed { j, k -> if (j == index) EMPTY else k }), isKept(keys)), isHome(keys)) else keys
        } to HomeSlot(page, index)
    }

    /** Undo of [remove]: [key] back at [slot] (the end of the first page when it has none). */
    fun restore(pages: HomePages, key: String, slot: HomeSlot?, links: LinkState): HomePages =
        add(pages, key, links, at = slot?.index, page = slot?.page ?: FIRST_PAGE)

    /**
     * [pages] with [page]'s slots as on screen after a drag, a drop or a Move action: [slots] is every slot
     * of the grid on screen, slot 0 first, null for an empty one. A key that was on another page (carried
     * over, or dropped in from search) leaves that page, whose slot is left empty. Keys stored on [page]
     * but not on screen (hidden apps, items not loaded, slots past the grid) keep their slot when it is
     * still free; otherwise they are displaced to the next truly free slot of the visible grid ([capacity]
     * slots, [slots].size when null): on this page, then the next pages, then a new page, then earlier pages,
     * so nothing ends up where it can't be seen. Only past the grid when every page is full.
     */
    fun applySlots(pages: HomePages, slots: List<String?>, links: LinkState, page: Int = FIRST_PAGE, capacity: Int? = null): HomePages {
        val marked = normalize(pages, links)
        val normalized = marked.map(::slotsOf)
        val grown = normalized + List((page + 1 - normalized.size).coerceAtLeast(0)) { emptyList<String>() }
        val cap = (capacity ?: slots.size).coerceAtLeast(1)
        val seen = HashSet<String>()
        val wanted = slots.map { key -> key?.let { canonicalKey(it, links) }?.takeIf(seen::add) }
        val moving = wanted.filterNotNull().toSet()
        val cleared = grown.mapIndexed { i, keys -> if (i == page) keys else trimSlots(keys.map { if (it in moving) EMPTY else it }) }
        val result = wanted.map { it ?: EMPTY }.toMutableList()
        val bumped = ArrayList<String>()
        cleared[page].forEachIndexed { i, key ->
            if (key == EMPTY || key in moving) return@forEachIndexed
            when {
                i >= result.size -> { while (result.size <= i) result.add(EMPTY); result[i] = key }
                result[i] == EMPTY -> result[i] = key
                else -> bumped += key
            }
        }
        val out = cleared.toMutableList<List<String>>()
        out[page] = result.toList()
        for (key in bumped) {
            if (!spill(out, key, cap, page)) out[page] = out[page] + key
        }
        return carryKept(marked, out.map(::trimSlots))
    }

    /** The first slot of the visible grid ([capacity] slots) of [page] with nothing in it (a hidden or unloaded item is something). */
    private fun firstFreeSlot(page: List<String>, capacity: Int): Int? =
        (0 until capacity).firstOrNull { it >= page.size || page[it] == EMPTY }

    /**
     * Puts [key] in the next truly free slot of the visible grid: on page [from], then the pages after it, then
     * a new page (up to [MAX_PAGES]), then the pages before it. False when every page is full.
     */
    private fun spill(pages: MutableList<List<String>>, key: String, capacity: Int, from: Int): Boolean {
        fun tryPage(p: Int): Boolean {
            val slot = firstFreeSlot(pages[p], capacity) ?: return false
            val list = pages[p].toMutableList()
            while (list.size <= slot) list.add(EMPTY)
            list[slot] = key
            pages[p] = list
            return true
        }
        for (p in from.coerceAtLeast(0) until pages.size) if (tryPage(p)) return true
        if (pages.size < MAX_PAGES) {
            pages.add(emptyList())
            return tryPage(pages.lastIndex)
        }
        for (p in 0 until from.coerceAtMost(pages.size)) if (tryPage(p)) return true
        return false
    }

    /**
     * [pages] for a grid that went from [oldColumns] columns to [newColumns] columns with [newCapacity] slots.
     * Slots count from the thumb corner (see [HomeGrid.cellOf]), so each item keeps its row and its column
     * counted from the thumb's side when that cell still exists; only what no longer fits moves, to the next
     * free slot of the page, or of the next page (a new one if need be). Nothing is hidden or dropped.
     */
    fun resize(pages: HomePages, oldColumns: Int, newColumns: Int, newCapacity: Int, links: LinkState): HomePages {
        val oldCols = oldColumns.coerceAtLeast(1)
        val newCols = newColumns.coerceAtLeast(1)
        val cap = newCapacity.coerceAtLeast(1)
        val marked = normalize(pages, links)
        val current = marked.map(::slotsOf)
        val out = ArrayList<List<String>>()
        val overflow = ArrayList<List<String>>()
        for (page in current) {
            val placed = ArrayList<String>()
            val over = ArrayList<String>()
            page.forEachIndexed { i, key ->
                if (key == EMPTY) return@forEachIndexed
                val column = i % oldCols
                val slot = (i / oldCols) * newCols + column
                if (column < newCols && slot < cap) {
                    while (placed.size <= slot) placed.add(EMPTY)
                    placed[slot] = key
                } else {
                    over += key
                }
            }
            out += placed
            overflow += over
        }
        overflow.forEachIndexed { p, keys ->
            for (key in keys) if (!spill(out, key, cap, p)) out[p] = out[p] + key
        }
        return carryKept(marked, out.map(::trimSlots))
    }

    /** How many slots of each page's visible grid ([capacity] slots) hold something: hidden and unloaded items count, they are there. */
    fun usedCounts(pages: HomePages, links: LinkState, capacity: Int): List<Int> =
        normalize(pages, links).map { slotsOf(it).take(capacity.coerceAtLeast(0)).count { it != EMPTY } }

    /** Whether a source (contacts, shortcuts) is on, allowed to read, and has not delivered anything yet: its items will appear. */
    fun sourceLoading(enabled: Boolean, permitted: Boolean, loaded: Boolean): Boolean = enabled && permitted && !loaded

    /**
     * Whether [key] took a slot before free placement, when the shown items of a page filled slots 0, 1, 2...
     * [resolves]: it can be shown now. A contact or shortcut that can't be found yet only counts while
     * its source is on and still loading ([contactsLoading], [shortcutsLoading]); with the source off (or
     * its permission or access gone) it was never shown, so it took no slot.
     */
    fun tookSlotBeforeFreePlacement(
        resolves: Boolean,
        isContact: Boolean,
        isShortcut: Boolean,
        contactsLoading: Boolean,
        shortcutsLoading: Boolean,
    ): Boolean = resolves || (isContact && contactsLoading) || (isShortcut && shortcutsLoading)

    /**
     * [pages] with [key] (or what counts as it) moved to the first free slot of page [to] (or slot [at] there
     * when free), leaving its old slot empty; a page past the end is created. Unchanged when it is on no page or already on [to].
     */
    fun moveToPage(pages: HomePages, key: String, links: LinkState, to: Int, at: Int? = null): HomePages {
        val current = normalize(pages, links)
        val from = pageOf(current, key, links) ?: return current
        if (from == to || to < 0) return current
        val (without, _) = remove(current, key, links)
        return add(without, key, links, at = at, page = to)
    }

    /** [pages] with slots [from] and [to] of [page] swapped (either may be empty); nothing else moves. */
    fun swapSlots(pages: HomePages, page: Int, from: Int, to: Int): HomePages {
        if (page !in pages.indices || from < 0 || to < 0 || from == to) return pages
        val slots = slotsOf(pages[page]).toMutableList()
        while (slots.size <= maxOf(from, to)) slots.add(EMPTY)
        val moving = slots[from]
        slots[from] = slots[to]
        slots[to] = moving
        return pages.mapIndexed { i, keys -> if (i == page) withHome(withKept(trimSlots(slots), isKept(keys)), isHome(keys)) else keys }
    }

    /**
     * [pages] with an empty page inserted at [at] (clamped; null = after the last). Unchanged at [MAX_PAGES].
     * [kept]: the user added it from the page menu, so it stays even when left empty (see [KEPT_LINE]).
     */
    fun addPage(pages: HomePages, at: Int? = null, kept: Boolean = false): HomePages {
        val current = pages.ifEmpty { listOf(emptyList()) }
        if (current.size >= MAX_PAGES) return current
        val index = (at ?: current.size).coerceIn(0, current.size)
        // Inserted at or before the landing page: mark that page so returning home still lands on it (#147).
        val landing = landingPage(current)
        val base = if (index <= landing && current.none(::isHome)) {
            current.mapIndexed { i, page -> if (i == landing) withHome(page, true) else page }
        } else current
        return base.toMutableList().also { it.add(index, if (kept) listOf(KEPT_LINE) else emptyList()) }
    }

    /**
     * Where a page the user adds from the menu of page [page] goes (#147): on the side of it farther from the
     * active hand. Pages run left to right in list order in either hand. Right-handed, the thumb is on the right,
     * so the new page goes to the left of [page] (at [page], which moves one to the right). Left-handed (Lefty
     * Mode), the thumb is on the left, so it goes to the right of [page] (at [page] + 1).
     */
    fun newPageAt(page: Int, leftHanded: Boolean): Int = if (leftHanded) page + 1 else page

    /**
     * [pages] without page [page], plus the keys it held (for undo; with its kept mark, so undo keeps it).
     * The last page left is emptied
     * instead, so there is always one page. Unchanged (and no keys) for a page that doesn't exist.
     */
    fun removePage(pages: HomePages, page: Int): Pair<HomePages, List<String>> {
        if (page !in pages.indices) return pages.ifEmpty { listOf(emptyList()) } to emptyList()
        val keys = pages[page]
        if (pages.size == 1) return listOf(withHome(withKept(emptyList(), isKept(keys)), isHome(keys))) to keys
        val rest = pages.filterIndexed { i, _ -> i != page }
        // The landing page is removed: the page that takes its place (the one to its right, else its left) becomes
        // the landing page, unless nothing is marked and it is page 0 anyway (#147).
        if (isHome(keys) && rest.none(::isHome)) {
            val next = page.coerceAtMost(rest.lastIndex)
            if (next != FIRST_PAGE) return rest.mapIndexed { i, p -> if (i == next) withHome(p, true) else p } to keys
        }
        return rest to keys
    }

    /** Undo of [removePage]: [keys] back as page [page] (clamped), leaving out any that is on a page again. */
    fun insertPage(pages: HomePages, page: Int, keys: List<String>, links: LinkState): HomePages {
        val current = normalize(pages, links)
        val elsewhere = current.flatten().filter { it != EMPTY }.toSet()
        val seen = HashSet<String>()
        // Keys back in their slots; one that is on a page again leaves its slot empty.
        val kept = isKept(keys)
        val home = isHome(keys)
        val back = withHome(withKept(trimSlots(
            slotsOf(keys).map { if (it == EMPTY) EMPTY else canonicalKey(it, links) }
                .map { if (it == EMPTY || (it !in elsewhere && seen.add(it))) it else EMPTY },
        ), kept), home)
        // The only page was emptied rather than removed: fill it again.
        if (current.size == 1 && slotsOf(current[0]).isEmpty()) {
            return listOf(withHome(withKept(back, kept || isKept(current[0])), home || isHome(current[0])))
        }
        val index = page.coerceIn(0, current.size)
        // A landing page coming back takes the mark over from the page that stood in for it.
        val base = if (home) current.map { withHome(it, false) } else current
        return base.toMutableList().also { it.add(index, withHome(back, home)) }
    }

    /** [pages] with page [from] moved to position [to] (both clamped); the others keep their order. */
    fun movePage(pages: HomePages, from: Int, to: Int): HomePages {
        if (from !in pages.indices) return pages
        val target = to.coerceIn(0, pages.lastIndex)
        if (from == target) return pages
        return pages.toMutableList().also { it.add(target, it.removeAt(from)) }
    }

    /**
     * [pages] without the empty pages at the end, except up to page [keep] (the one on screen, which may
     * have just been made to drop something on), and except pages the user added from the page menu
     * (kept, see [KEPT_LINE]). Empty pages between filled ones stay: the user removes those. There is
     * always at least one page.
     */
    fun trimEmptyTail(pages: HomePages, keep: Int = FIRST_PAGE): HomePages {
        var end = pages.size
        // A page the user added (kept) ends the tail: it and nothing before it goes.
        while (end > 1 && end - 1 > keep && !isKept(pages[end - 1]) && !isHome(pages[end - 1]) &&
            slotsOf(pages[end - 1]).all { it == EMPTY }
        ) end--
        return if (end == pages.size) pages.ifEmpty { listOf(emptyList()) } else pages.take(end)
    }

    /**
     * Where something added from a menu goes: [preferred] (the page on screen) when it has room, else the
     * first page with room, else a new page after the last (index [shownCounts].size), or null when every
     * page is full and there are already [MAX_PAGES]. [shownCounts] is how many slots of each page's grid are taken
     * (see [usedCounts]): a hidden app or an item not loaded takes its slot too, only empty slots are room.
     */
    fun pageWithRoom(shownCounts: List<Int>, capacity: Int, preferred: Int): Int? {
        if (preferred in shownCounts.indices && shownCounts[preferred] < capacity) return preferred
        val first = shownCounts.indexOfFirst { it < capacity }
        if (first >= 0) return first
        return shownCounts.size.takeIf { it < MAX_PAGES }
    }

    /**
     * [pages] without what is gone for good: uninstalled apps, shortcuts of uninstalled packages or
     * that their app removed, deleted contacts, deleted custom links and device settings the launcher no
     * longer knows. Anything that can't be checked right now (a source switched off, not loaded, or
     * another profile than [Catalog.mainUser]) is kept. Call only once apps are loaded ([Catalog.appKeys] not empty).
     */
    fun prune(pages: HomePages, catalog: Catalog): HomePages {
        if (catalog.appKeys.isEmpty()) return pages
        // A gone key leaves its slot empty, so nothing else on the page moves.
        return pages.map { marked -> withHome(withKept(trimSlots(slotsOf(marked).map { key -> if (key != EMPTY && isGone(key, catalog)) EMPTY else key }), isKept(marked)), isHome(marked)) }
    }

    private fun isGone(key: String, catalog: Catalog): Boolean {
        val user = catalog.mainUser
        if (user != null && (ItemKeys.isShortcut(key) || key.startsWith(ItemKeys.APP)) && userOf(key) != user) return false
        return when {
            key.startsWith(ItemKeys.APP) -> !(
                key in catalog.appKeys ||
                    appPackage(key)?.let { it in catalog.installedPackages || catalog.stillInstalled(it) } ?: false
                )
            ItemKeys.isShortcut(key) -> {
                val pkg = AppVisibility.shortcutPackage(key)
                when {
                    pkg != null && pkg !in catalog.installedPackages -> !catalog.stillInstalled(pkg)
                    catalog.shortcutKeys != null -> key !in catalog.shortcutKeys
                    else -> false
                }
            }
            ItemKeys.isContact(key) -> catalog.contactKeys?.let { key !in it } ?: false
            ItemKeys.isDeviceSetting(key) -> key !in catalog.deviceSettingKeys
            ItemKeys.isCustom(key) -> catalog.customKeys?.let { key !in it } ?: false
            HomeFolders.isFolder(key) -> HomeFolders.tagOf(key)?.let { tag -> catalog.tagNames?.let { tag !in it } ?: false } ?: true
            else -> false
        }
    }

    /** The user id of an app or shortcut key (the part after the last '#'), or null if it has none. */
    fun userOf(key: String): String? = key.substringAfterLast('#', "").takeIf { it.isNotEmpty() }

    /** Package of an app key (`app:package/activity#user`), otherwise null. */
    fun appPackage(key: String): String? {
        val rest = AppVisibility.appKeyOf(key) ?: return null
        val slash = rest.indexOf('/')
        return rest.take(slash).takeIf { slash > 0 }
    }

    /**
     * The stored text: the keys one per line, pages told apart by a [PAGE_SEPARATOR] line. One page is
     * just the keys, which is also the format saved before pages existed.
     */
    fun encode(pages: HomePages): String =
        pages.joinToString("\n$PAGE_SEPARATOR\n") { page -> trimSlots(page).joinToString("\n") { if (it == EMPTY) EMPTY_LINE else it } }

    /** The pages in [text]. Text saved before pages existed (no separator line) is one page, page 0. A key is kept once. */
    fun decode(text: String?): HomePages {
        // Empty slots stay as written (see [EMPTY_LINE]); text from before free placement has none.
        val seen = HashSet<String>()
        val pages = ArrayList<MutableList<String>>().apply { add(ArrayList()) }
        for (line in text.orEmpty().split('\n')) {
            when {
                line == PAGE_SEPARATOR -> pages.add(ArrayList())
                line == EMPTY_LINE -> pages.last().add(EMPTY)
                line == KEPT_LINE -> if (KEPT_LINE !in pages.last()) pages.last().add(KEPT_LINE)
                line == HOME_LINE -> if (HOME_LINE !in pages.last()) pages.last().add(HOME_LINE)
                line.isNotBlank() && seen.add(line) -> pages.last().add(line)
            }
        }
        return pages
    }
}

/**
 * The persisted home page, in slot order per page, in the launcher's main preferences (so it is backed
 * up and restored with the favorites and other layout; see backup_rules.xml). Small, read at once.
 */
class HomeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("arcessa", Context.MODE_PRIVATE)
    private val _entries = MutableStateFlow(HomeLayout.decode(prefs.getString(PREF_HOME, null)))

    /** Stored keys per page, in slot order. */
    val entries: StateFlow<HomePages> = _entries

    init {
        // Nothing stored yet: there is nothing to turn into slots, and what gets stored from now on already is.
        if (!prefs.getBoolean(PREF_CELLS_MIGRATED, false) && !prefs.contains(PREF_HOME)) {
            prefs.edit().putBoolean(PREF_CELLS_MIGRATED, true).apply()
        }
    }

    /** Whether the pages are stored as slots (free placement) already; see [HomeLayout.packedToSlots]. */
    val cellsMigrated: Boolean get() = prefs.getBoolean(PREF_CELLS_MIGRATED, false)

    /** Stores the pages as slots once: [transform] turns today's packed pages into the same-looking slots. */
    fun migrateCells(transform: (HomePages) -> HomePages) {
        if (cellsMigrated) return
        change(transform)
        prefs.edit().putBoolean(PREF_CELLS_MIGRATED, true).apply()
    }

    fun change(transform: (HomePages) -> HomePages) {
        val before = _entries.value
        _entries.update(transform)
        if (_entries.value != before) prefs.edit().putString(PREF_HOME, HomeLayout.encode(_entries.value)).apply()
    }

    private companion object {
        const val PREF_HOME = "home_layout"
        const val PREF_CELLS_MIGRATED = "home_cells_migrated"
    }
}
