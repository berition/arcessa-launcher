package com.psyberition.arcessa.ui
import com.psyberition.arcessa.data.GridSettings
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.GridSpec
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.HomeSeed
import com.psyberition.arcessa.data.CellRect
import com.psyberition.arcessa.data.HomeWidget
import com.psyberition.arcessa.data.WidgetLayout
import com.psyberition.arcessa.data.WidgetStore
import com.psyberition.arcessa.data.WidgetSurface
import com.psyberition.arcessa.data.SurfaceStyle

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.psyberition.arcessa.data.AppEntry
import com.psyberition.arcessa.data.AppVisibility
import com.psyberition.arcessa.data.AppVisibilityStore
import com.psyberition.arcessa.data.ActionOption
import com.psyberition.arcessa.data.ActionShortcut
import com.psyberition.arcessa.data.AppRepository
import com.psyberition.arcessa.data.ContactAction
import com.psyberition.arcessa.data.ContactActionOptions
import com.psyberition.arcessa.data.LauncherDefaultApps
import com.psyberition.arcessa.data.LauncherDefaultsStore
import com.psyberition.arcessa.data.LinkedShortcut
import com.psyberition.arcessa.data.ShortcutFolding
import kotlinx.coroutines.withContext
import com.psyberition.arcessa.data.ContactAddresses
import com.psyberition.arcessa.data.ContactDetails
import com.psyberition.arcessa.data.DemoMode
import com.psyberition.arcessa.data.DeviceSetting
import com.psyberition.arcessa.data.ContactEntry
import com.psyberition.arcessa.data.Favorites
import com.psyberition.arcessa.data.DockOrder
import com.psyberition.arcessa.data.DockGrid
import com.psyberition.arcessa.data.DockSlots
import com.psyberition.arcessa.data.GridResize
import com.psyberition.arcessa.data.DockSort
import com.psyberition.arcessa.data.FavoritesStore
import com.psyberition.arcessa.data.Reorder
import com.psyberition.arcessa.data.LaunchCounts
import com.psyberition.arcessa.data.LaunchCountsStore
import com.psyberition.arcessa.data.HiddenLockMode
import com.psyberition.arcessa.data.HiddenLockStore
import com.psyberition.arcessa.data.History
import com.psyberition.arcessa.data.HistoryStore
import com.psyberition.arcessa.data.DeviceSettings
import com.psyberition.arcessa.data.CustomLink
import com.psyberition.arcessa.data.DockFullPrompt
import com.psyberition.arcessa.data.DockRows
import com.psyberition.arcessa.data.HomeGrid
import com.psyberition.arcessa.data.HomeFolders
import com.psyberition.arcessa.data.HomeLayout
import com.psyberition.arcessa.data.cleanTag
import com.psyberition.arcessa.data.HomePages
import com.psyberition.arcessa.data.HomeSlot
import com.psyberition.arcessa.data.HomeMode
import com.psyberition.arcessa.data.HomeStore
import com.psyberition.arcessa.data.IconShape
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.data.ItemKeys
import com.psyberition.arcessa.data.LinkState
import com.psyberition.arcessa.data.PhotoPicks
import com.psyberition.arcessa.data.PhotoSource
import com.psyberition.arcessa.data.PictureChoice
import com.psyberition.arcessa.data.RenderedIcon
import com.psyberition.arcessa.data.SearchRepository
import com.psyberition.arcessa.data.ShortcutChoices
import com.psyberition.arcessa.data.ShortcutEntry
import com.psyberition.arcessa.data.TagBook
import com.psyberition.arcessa.data.TutorialStore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import com.psyberition.arcessa.data.SEARCH_APP_ICON_PREFIX
import com.psyberition.arcessa.data.SearchApp
import com.psyberition.arcessa.data.SearchAppLauncher
import com.psyberition.arcessa.data.SearchApps
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The history page's cards, and whether they are final (saved history and apps both loaded). */
data class HistoryState(val items: List<HomeItem>, val ready: Boolean)

/** Exposes the app list, optional contacts and shortcuts, and the links between them to the UI. */
class AppListViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AppRepository(application, viewModelScope)
    private val search = SearchRepository(application, viewModelScope, repository.apps)

    private val historyStore = HistoryStore(application, viewModelScope)
    private val favoriteStore = FavoritesStore(application, capacity = {
        // Read by the one-time order migration, while the view model is still being built.
        Favorites.capacity(
            widthDp = application.resources.configuration.screenWidthDp.toFloat(),
            iconDp = (if (repository.iconStyle.value.large) CardIconSizeLarge else CardIconSize).value,
        )
    })
    private val homeStore = HomeStore(application)
    private val launchCounts = LaunchCountsStore(application)
    private val visibility = AppVisibilityStore(application)
    private val hiddenLock = HiddenLockStore(application)
    private val tutorials = TutorialStore(application)

    private val _tutorial = MutableStateFlow<String?>(null)

    /** The tutorial on screen (an id such as [TutorialStore.BASICS]), or null. */
    val tutorial: StateFlow<String?> = _tutorial.asStateFlow()

    /** Shows the tutorial [id] if it hasn't been seen yet (for the first time its screen opens). */
    fun showTutorialIfUnseen(id: String) {
        if (!TutorialStore.TUTORIAL_ENABLED) return // #136: tutorials temporarily disabled
        if (_tutorial.value == null && !tutorials.isSeen(id)) _tutorial.value = id
    }

    /** Skip, Done or Back: closes the tutorial on screen and marks it seen. */
    fun finishTutorial() {
        _tutorial.value?.let(tutorials::markSeen)
        _tutorial.value = null
    }

    /** Settings > System > Replay tutorial: shows the basics tour again. */
    fun replayBasicsTutorial() {
        if (!TutorialStore.TUTORIAL_ENABLED) return // #136: tutorials temporarily disabled
        tutorials.reset(TutorialStore.BASICS)
        _tutorial.value = TutorialStore.BASICS
    }

    val apps: StateFlow<List<AppEntry>> = repository.apps

    val iconPack: StateFlow<String?> = repository.iconPack
    val iconEpoch: StateFlow<Int> = repository.iconEpoch

    val iconStyle: StateFlow<IconStyle> = repository.iconStyle

    val contactsEnabled: StateFlow<Boolean> = search.contactsEnabled
    val shortcutsEnabled: StateFlow<Boolean> = search.shortcutsEnabled
    val shortcutsAccess: StateFlow<Boolean> = search.shortcutsAccess

    /** Every shortcut that was read, including the ones switched off (the Shortcuts page lists them all). */
    val allShortcuts: StateFlow<List<ShortcutEntry>> = search.allShortcuts

    /** What the user switched off on the Shortcuts page. */
    val shortcutChoices: StateFlow<ShortcutChoices> = search.shortcutChoices
    val deviceSettingsEnabled: StateFlow<Boolean> = search.deviceSettingsEnabled

    /** [AppEntry.key] values the user has hidden. */
    val hiddenAppKeys: StateFlow<Set<String>> = visibility.hidden

    /** [AppEntry.key] values excluded from history, separate from [hiddenAppKeys]. */
    val historyExcludedAppKeys: StateFlow<Set<String>> = visibility.historyExcluded

    /** All searchable things plus the links between them, as one snapshot. */
    val directory: StateFlow<Directory> = combine(
        combine(repository.apps, search.contacts, search.shortcuts, search.links, search.deviceSettings) { apps, contacts, shortcuts, links, deviceSettings ->
            Catalog(apps, contacts, shortcuts, links, deviceSettings)
        },
        visibility.hidden,
        visibility.historyExcluded,
        repository.customNamesFlow,
        repository.tags.book,
    ) { catalog, hidden, excluded, names, book ->
        // Custom names of contacts, shortcuts and custom links (#65) are laid over the sources here, so
        // automatic linking and the stored links still see the default names.
        Directory(
            catalog.apps,
            catalog.contacts.map { c -> names[c.key]?.let { c.copy(name = it) } ?: c },
            catalog.shortcuts.map { s -> names[s.key]?.let { s.withLabel(it) } ?: s },
            catalog.links.let { l ->
                l.copy(custom = l.custom.mapValues { (id, link) -> names[ItemKeys.custom(id)]?.let { link.copy(label = it) } ?: link })
            },
            hidden, excluded, catalog.deviceSettings,
            tagNames = book.names.toSet(),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Directory(emptyList(), emptyList(), emptyList(), LinkState()))

    /** The history page: recent launches as cards, built off the main thread whenever something changes. */
    val history: StateFlow<HistoryState> = combine(
        directory, historyStore.entries, historyStore.loaded, favoriteStore.entries, repository.excludeFavorites,
    ) { dir, stored, loaded, favorites, excludeFavorites ->
        HistoryState(items = dir.history(stored, favorites, showFavorites = !excludeFavorites), ready = loaded && dir.apps.isNotEmpty())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, HistoryState(emptyList(), false))

    /** How the dock's favorites are ordered (Settings > Dock order). */
    val dockSort: StateFlow<DockSort> = repository.dockSort
    fun setDockSort(mode: DockSort) = repository.setDockSort(mode)

    /**
     * The favorites dock's items, first slot first, built off the main thread whenever something
     * changes. In Custom that is the user's saved order; Recent and Most used only arrange a copy of it,
     * so Custom comes back untouched. The dock draws the list from the thumb's side (see [DockOrder.visual]).
     */
    val dockSlots: StateFlow<List<HomeItem?>> = combine(
        directory, favoriteStore.entries, historyStore.entries, launchCounts.counts, dockSort,
    ) { dir, stored, recent, counts, mode ->
        val links = dir.links
        // The first time apps are loaded after the update, today's packed order is stored as the same-looking slots.
        val slots = if (!favoriteStore.slotsMigrated && dir.apps.isNotEmpty()) migrateFavoriteSlots(dir, stored) else stored
        if (mode == DockSort.Custom) {
            dir.favoriteSlots(slots)
        } else {
            // A sorted dock is a view of the filled slots, packed from the thumb's corner; the slots themselves stay as they are.
            val custom = DockSlots.keys(Favorites.normalize(slots, links))
            dir.favorites(DockOrder.sort(custom, mode, History.visibleKeys(recent, links), LaunchCounts.merged(counts, links)))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The favorites the dock shows, in slot order (without the empty slots): the dock's items as a plain list. */
    val favorites: StateFlow<List<HomeItem>> = dockSlots
        .map { slots -> slots.filterNotNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Today's packed dock as slots that look the same: what it shows fills slots 0, 1, 2... as it was drawn, and
     * what it doesn't show (hidden apps, items that can't be found) follows. Contacts and shortcuts that aren't
     * loaded yet count as shown, as they will be, but only while their source is on (and its permission or
     * access is there): with it off or revoked they were never shown and took no slot.
     */
    private fun migrateFavoriteSlots(dir: Directory, stored: List<String>): List<String> {
        val contactsLoading = HomeLayout.sourceLoading(search.contactsEnabled.value, search.hasContactsPermission(), dir.contacts.isNotEmpty())
        val shortcutsLoading = HomeLayout.sourceLoading(search.shortcutsEnabled.value, search.shortcutsAccess.value, dir.shortcuts.isNotEmpty())
        val shown: (String) -> Boolean = { key ->
            AppVisibility.dockKeys(listOf(key), dir.hiddenAppKeys, dir.concealedPackages).isNotEmpty() &&
                HomeLayout.tookSlotBeforeFreePlacement(
                    resolves = dir.favoriteItem(key) != null,
                    isContact = ItemKeys.isContact(key),
                    isShortcut = ItemKeys.isShortcut(key),
                    contactsLoading = contactsLoading,
                    shortcutsLoading = shortcutsLoading,
                )
        }
        val migrated = DockSlots.fromPacked(stored, dir.links, shown)
        favoriteStore.migrateSlots { migrated }
        return migrated
    }

    /** How many favorites one dock row holds on this screen at the current icon size. */
    fun favoriteRowCapacity(): Int = Favorites.capacity(
        widthDp = getApplication<Application>().resources.configuration.screenWidthDp.toFloat(),
        iconDp = (if (iconStyle.value.large) CardIconSizeLarge else CardIconSize).value,
    )

    /**
     * How many favorites the dock holds on this screen: its columns for each row it has right now. A fixed
     * axis uses its set value (a fixed 4-column dock holds 4 a row, even if 5 fit); only an Auto axis uses
     * what fits (columns) or what the screen allows (rows).
     */
    fun favoriteCapacity(): Int = DockRows.capacity(
        // Dynamic ignores the fixed columns: a row holds what fits.
        if (repository.dockDynamic.value) favoriteRowCapacity() else dockColumns(repository.gridSettings.value[GridSurface.Dock]),
        dockRowsNow(),
    )

    /** The dock's rows as chosen in Settings > Grid size (the screen may allow fewer; see [dockRowsMax]). */
    val dockRows: StateFlow<Int> = repository.dockRows
    fun setDockRows(rows: Int) {
        val spec = repository.gridSettings.value[GridSurface.Dock]
        val oldRows = dockRowsNow()
        val prev = dockSaved()
        repository.setDockRows(rows)
        resizeDock(dockColumns(spec), oldRows, dockColumns(spec), dockRowsNow(), spec, prev)
    }

    /** The dock's rows right now: the screen's most on Auto ([DockRows.effective]), otherwise the chosen rows within it. */
    private fun dockRowsNow(): Int = DockRows.effective(repository.dockRows.value, repository.dockRowsAuto.value, _dockRowsMax.value)

    /** The dock's saved rows choice and Auto flag, for undoing a size change. */
    private class DockSaved(val rows: Int, val auto: Boolean)
    private fun dockSaved() = DockSaved(repository.dockRows.value, repository.dockRowsAuto.value)

    /** The columns a dock row has with [spec]: the chosen grid size, or for Auto what fits one row. */
    private fun dockColumns(spec: GridSpec): Int = DockRows.columns(
        GridSize.clamp(spec.columns, getApplication<Application>().resources.configuration.smallestScreenWidthDp),
        favoriteRowCapacity(),
    )

    /** What the dock was before a size change, kept for a moment so two changes made together undo as one. */
    private class DockSizeBase(val stored: List<String>, val spec: GridSpec, val saved: DockSaved, val at: Long)

    private var dockSizeBase: DockSizeBase? = null

    /**
     * The dock changed from [oldColumns] x [oldRows] to [newColumns] x [newRows] (the new size is already
     * saved): favorites that no longer fit move at once to the next free slot (see [DockSlots.resize]), and a
     * notice with Undo puts back the size and the positions. [prevSpec] and [prevRows] are what was saved before.
     */
    private fun resizeDock(oldColumns: Int, oldRows: Int, newColumns: Int, newRows: Int, prevSpec: GridSpec, prevSaved: DockSaved) {
        val now = System.nanoTime()
        val base = dockSizeBase?.takeIf { now - it.at < SIZE_BASE_WINDOW_NS }?.let { DockSizeBase(it.stored, it.spec, it.saved, now) }
            ?: DockSizeBase(favoriteStore.entries.value, prevSpec, prevSaved, now)
        dockSizeBase = base
        if (!favoriteStore.slotsMigrated || (oldColumns == newColumns && oldRows == newRows)) return
        val links = directory.value.links
        favoriteStore.change { DockSlots.resize(Favorites.normalize(it, links), oldColumns, newColumns, newRows, links) }
        val moved = GridResize.moved(listOf(Favorites.normalize(base.stored, links)), listOf(favoriteStore.entries.value))
        if (moved == 0) return
        showSizeNotice(GridResize.message(if (moved == 1) "favorite" else "favorites", moved)) {
            // The raw setters: putting the size back must not move anything again.
            favoriteStore.change { base.stored }
            repository.setGridSpec(GridSurface.Dock, base.spec)
            repository.setDockRows(base.saved.rows)
            repository.setDockRowsAuto(base.saved.auto)
        }
    }

    /** A size change that moved things, offered for undo until [id] is dismissed (see [undoSizeChange]). */
    class SizeNotice(val message: String, val id: Long, val undo: () -> Unit)

    private val _sizeNotice = MutableStateFlow<SizeNotice?>(null)
    val sizeNotice: StateFlow<SizeNotice?> = _sizeNotice.asStateFlow()

    private fun showSizeNotice(message: String, undo: () -> Unit) {
        _sizeNotice.value = SizeNotice(message, System.nanoTime(), undo)
    }

    fun undoSizeChange() {
        val notice = _sizeNotice.value ?: return
        _sizeNotice.value = null
        dockSizeBase = null
        notice.undo()
    }

    fun dismissSizeNotice(id: Long) {
        if (_sizeNotice.value?.id == id) _sizeNotice.value = null
    }

    /** Whether the dock's rows are on Auto (as many as the screen allows). */
    val dockRowsAuto: StateFlow<Boolean> = repository.dockRowsAuto
    fun setDockRowsAuto(auto: Boolean) {
        val spec = repository.gridSettings.value[GridSurface.Dock]
        val oldRows = dockRowsNow()
        val prev = dockSaved()
        repository.setDockRowsAuto(auto)
        // Auto rows uses as many rows as fit; what no longer fits follows the resize rule.
        resizeDock(dockColumns(spec), oldRows, dockColumns(spec), dockRowsNow(), spec, prev)
    }

    private val _dockRowsMax = MutableStateFlow(
        DockRows.maxRows(getApplication<Application>().resources.configuration.screenHeightDp.toFloat(), CardIconSize.value + 24f),
    )

    /** The most dock rows this screen allows, as the home page last measured it. */
    val dockRowsMax: StateFlow<Int> = _dockRowsMax.asStateFlow()
    private val _dockRowsShown = MutableStateFlow(1)

    private val _dockColumnsShown = MutableStateFlow(1)

    /** How many dock positions a row has right now, which is what Auto columns means for the dock. */
    val dockPerRow: StateFlow<Int> = _dockColumnsShown.asStateFlow()

    private val _dockColumnsDrawn = MutableStateFlow<Int?>(null)
    private val _dockRowsDrawn = MutableStateFlow<Int?>(null)

    /** The dock's size as drawn right now (columns, rows), which is what turning an Auto switch off keeps. */
    val dockShownSize: Pair<Int, Int>?
        get() {
            val c = _dockColumnsDrawn.value ?: return null
            val r = _dockRowsDrawn.value ?: return null
            return c to r
        }

    /** The home page measured the dock: at most [max] rows fit and it has [rows] of them, with [perRow] positions a row. */
    fun reportDockRows(max: Int, rows: Int, perRow: Int, drawnColumns: Int = perRow, drawnRows: Int = rows) {
        _dockRowsMax.value = max
        _dockRowsShown.value = rows
        _dockColumnsShown.value = perRow.coerceAtLeast(1)
        _dockColumnsDrawn.value = drawnColumns.coerceAtLeast(1)
        _dockRowsDrawn.value = drawnRows.coerceAtLeast(1)
    }


    /** Whether [item] is in the dock (a linked item counts as its contact). */
    fun isFavorite(item: HomeItem, stored: List<String>): Boolean =
        History.canonicalKey(item.historyKey, directory.value.links) in Favorites.normalize(stored, directory.value.links)

    val favoriteKeys: StateFlow<List<String>> = favoriteStore.entries

    private val _dockFullPrompt = MutableStateFlow<DockFullPrompt?>(null)

    /** Set when a favorite could not be added because the dock is full; the screen shows a snackbar that leads to the dock's grid size. */
    val dockFullPrompt: StateFlow<DockFullPrompt?> = _dockFullPrompt.asStateFlow()
    fun dismissDockFullPrompt() { _dockFullPrompt.value = null }

    private val _settingsFocus = MutableStateFlow<String?>(null)

    /** The settings row Settings should scroll to when it opens (see [openSettingsAt]); cleared once it has. */
    val settingsFocus: StateFlow<String?> = _settingsFocus.asStateFlow()
    fun openSettingsAt(id: String) { _settingsFocus.value = id }
    fun consumeSettingsFocus() { _settingsFocus.value = null }

    fun addFavorite(item: HomeItem) {
        val capacity = favoriteCapacity()
        val links = directory.value.links
        // A folder lives on Home or in the dock, not both (#143): one already in the dock has no room to find.
        if (item is FolderItem && DockSlots.indexOf(favoriteStore.entries.value, item.historyKey, links) != null) {
            toast("ITEM is already in the dock".replace("ITEM", item.label))
            return
        }
        // Only truly empty slots are room: a hidden or unloaded favorite holds its slot, and a #empty gap is room.
        if (!DockSlots.hasRoom(favoriteStore.entries.value, directory.value.links, capacity)) {
            _dockFullPrompt.value = DockFullPrompt(capacity, System.nanoTime())
            return
        }
        favoriteStore.change { Favorites.add(it, item.historyKey, directory.value.links) }
        // A folder put in the dock leaves Home (one copy).
        if (item is FolderItem) homeStore.change { HomeLayout.remove(it, item.historyKey, links).first }
    }

    /**
     * The screen reader's "Move to Home" on a dock favorite (Grid home mode): onto Home by the Add to Home
     * rules, then out of the dock, its slot left empty. Stays in the dock when Home can't take it, unless it
     * is on Home already.
     */
    fun moveFavoriteToHome(item: HomeItem) {
        val onHome = isOnHome(item)
        if (!onHome) {
            if (!canAddToHome(item)) return
            addToHome(item)
        }
        removeFavorite(item)
        if (onHome) toast("Moved ${item.label} to Home")
    }

    fun removeFavorite(item: HomeItem) =
        favoriteStore.change { Favorites.remove(it, item.historyKey, directory.value.links) }

    /**
     * The dock's slots after a Grid home item was dropped on it: like [setFavoriteSlots], also for a sorted dock,
     * where the stored slots are the Custom order and the sorted view is drawn from them.
     */
    fun setFavoriteSlotsFromHome(slots: List<HomeItem?>) {
        val links = directory.value.links
        val keys = slots.map { item -> item?.let { History.canonicalKey(it.historyKey, links) } }
        favoriteStore.change { DockSlots.apply(Favorites.normalize(it, links), keys, links, capacity = keys.size) }
    }

    /** Takes [item] off Home because it moved to the dock: its cell is left empty, with no "Removed" offer. */
    fun removeFromHomeKeepingSlot(item: HomeItem) {
        homeStore.change { HomeLayout.remove(it, item.historyKey, directory.value.links).first }
    }

    /**
     * The dock's slots after a drag or a Move action: [slots] is every slot of the grid on screen (slot 0 in the
     * thumb corner), null where empty. A drop onto an occupied slot swaps; nothing else moves. Favorites not on
     * screen, such as hidden ones, keep their slots when they are free (see [DockSlots.apply]).
     * Only the Custom order is ever changed this way.
     */
    fun setFavoriteSlots(slots: List<HomeItem?>) {
        if (!DockOrder.canReorder(dockSort.value)) return
        val links = directory.value.links
        val keys = slots.map { item -> item?.let { History.canonicalKey(it.historyKey, links) } }
        favoriteStore.change { DockSlots.applyReorder(Favorites.normalize(it, links), keys, links, capacity = keys.size) }
    }

    // ---- Home page (Settings > Home mode) ----

    /** What the area above the dock shows while nothing is typed. */
    val homeMode: StateFlow<HomeMode> = repository.homeMode
    fun setHomeMode(mode: HomeMode) = repository.setHomeMode(mode)

    /** The stored home page keys, per page in slot order (hidden apps included). */
    val homeKeys: StateFlow<HomePages> = homeStore.entries

    /**
     * The Grid home pages, one list per page, slot by slot (slot 0 first, null = empty), built off the main
     * thread. The first time apps are loaded after the update, today's packed pages are stored as the
     * same-looking slots (see [HomeLayout.packedToSlots]).
     */
    val homePages: StateFlow<List<List<HomeItem?>>> = combine(directory, homeStore.entries) { dir, stored ->
        val pages = if (!homeStore.cellsMigrated && dir.apps.isNotEmpty()) migrateHomeCells(dir, stored) else stored
        pages.indices.map { dir.home(pages, it) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, listOf(emptyList()))

    // The home page on screen, as the pager last settled.
    private val _homePage = MutableStateFlow(HomeLayout.FIRST_PAGE)

    private val _homePageRequest = MutableStateFlow<Int?>(null)

    /** A page the home pager should go to (after adding, moving or restoring a page), until handled. */
    val homePageRequest: StateFlow<Int?> = _homePageRequest.asStateFlow()

    fun requestHomePage(page: Int) { _homePageRequest.value = page }

    fun homePageRequestHandled() { _homePageRequest.value = null }

    /** The pager settled on [page]: empty pages after it are cleaned up (it may have just been made). */
    fun reportHomePage(page: Int) {
        _homePage.value = page
        // A page that holds only widgets is not empty.
        val widgetPage = widgetStore.widgets.value.filter { it.surface == WidgetSurface.Grid }.maxOfOrNull { it.page } ?: 0
        homeStore.change { HomeLayout.trimEmptyTail(it, keep = maxOf(page, widgetPage)) }
    }

    /**
     * How many slots of each page's grid on screen are taken. A hidden app or an item not loaded yet looks
     * empty but holds its slot, so only truly empty slots count as room (see [HomeLayout.usedCounts]).
     */
    private fun homeShownCounts(): List<Int> {
        val counts = HomeLayout.usedCounts(homeStore.entries.value, directory.value.links, _homeCapacity.value)
        val capacity = _homeCapacity.value
        if (capacity == Int.MAX_VALUE) return counts
        // Cells under a widget are taken too (#139).
        val columns = _homeColumns.value.coerceAtLeast(1)
        val byPage = widgetStore.widgets.value.filter { it.surface == WidgetSurface.Grid }.groupBy { it.page }
        return counts.mapIndexed { page, used ->
            val widgets = byPage[page] ?: return@mapIndexed used
            (used + WidgetLayout.mask(widgets.map { it.rect }, columns, capacity / columns, repository.leftHanded.value).size).coerceAtMost(capacity)
        }
    }

    /**
     * Today's packed pages as slots that look the same: what each page shows now fills slots 0, 1, 2...
     * as before, and what it doesn't show (hidden apps, items that can't be found) follows. Contacts and
     * shortcuts that aren't loaded yet count as shown, as they will be, but only while their source is on
     * (and its permission or access is there): with it off or revoked they were never shown and took no slot.
     */
    private fun migrateHomeCells(dir: Directory, stored: HomePages): HomePages {
        val contactsLoading = HomeLayout.sourceLoading(search.contactsEnabled.value, search.hasContactsPermission(), dir.contacts.isNotEmpty())
        val shortcutsLoading = HomeLayout.sourceLoading(search.shortcutsEnabled.value, search.shortcutsAccess.value, dir.shortcuts.isNotEmpty())
        val shown: (String) -> Boolean = { key ->
            val visible = HomeLayout.slotKeys(listOf(listOf(key)), dir.links, dir.hiddenAppKeys, dir.concealedPackages).firstOrNull()
            visible != null && HomeLayout.tookSlotBeforeFreePlacement(
                resolves = dir.homeItem(visible) != null,
                isContact = ItemKeys.isContact(visible),
                isShortcut = ItemKeys.isShortcut(visible),
                contactsLoading = contactsLoading,
                shortcutsLoading = shortcutsLoading,
            )
        }
        val migrated = HomeLayout.packedToSlots(HomeLayout.normalize(stored, dir.links), shown)
        homeStore.migrateCells { migrated }
        return migrated
    }

    /**
     * A new install's first Grid page, once apps are loaded: one row of the device's default apps and then
     * the other apps A to Z, without the dock's favorites (see [HomeSeed]), so Grid never opens empty.
     */
    private fun seedHomeIfNew(dir: Directory) {
        if (dir.apps.isEmpty() || !repository.homeSeedPending()) return
        if (homeStore.entries.value.any { page -> page.any { it != HomeLayout.EMPTY } }) {
            repository.homeSeedDone()
            return
        }
        val visible = dir.apps.filter { app ->
            AppVisibility.dockKeys(listOf(app.linkKey), dir.hiddenAppKeys, dir.concealedPackages).isNotEmpty()
        }
        val byPackage = visible.groupBy { it.componentName.packageName }
        val defaults = defaultAppPackages().mapNotNull { pkg -> byPackage[pkg]?.firstOrNull()?.linkKey }
        val others = visible.sortedBy { it.label.lowercase() }.map { it.linkKey }
        val columns = repository.gridSettings.value[GridSurface.Home].columns ?: GridSize.firstRunHome(0).columns ?: 4
        val seed = HomeSeed.pick(dock = Favorites.normalize(favoriteStore.entries.value, dir.links), defaults = defaults, apps = others, count = columns)
        if (seed.isNotEmpty()) homeStore.change { listOf(seed) }
        repository.homeSeedDone()
    }

    /** The packages of the device's default phone, messages, browser and camera apps, in that order. */
    private fun defaultAppPackages(): List<String> {
        val pm = getApplication<Application>().packageManager
        val intents = listOf(
            android.content.Intent(android.content.Intent.ACTION_DIAL),
            android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://")),
            android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE),
        )
        return intents.mapNotNull { intent ->
            runCatching { pm.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName }
                .getOrNull()?.takeUnless { it == "android" }
        }.distinct()
    }

    private companion object {
        /** How long after a size change in Settings the grid's next size report still counts as its result. */
        const val HOME_RESIZE_WINDOW_NS = 10_000_000_000L

        /** Two dock size changes this close together (columns, then rows, from one picker) undo as one. */
        const val SIZE_BASE_WINDOW_NS = 3_000_000_000L
    }

    private val _homeCapacity = MutableStateFlow(Int.MAX_VALUE)

    private val _homeColumns = MutableStateFlow(1)

    /** How many slots the home grid has on screen (Int.MAX_VALUE until it measured itself). */
    val homeShownCapacity: StateFlow<Int> = _homeCapacity.asStateFlow()

    private val _homeGridArea = MutableStateFlow<Pair<Float, Float>?>(null)

    /** The Grid home's grid area as last drawn, width x height in dp (#166); null until it measured itself. */
    val homeGridArea: StateFlow<Pair<Float, Float>?> = _homeGridArea.asStateFlow()

    /** The current Grid home page measured its grid area. */
    fun reportHomeGridArea(widthDp: Float, heightDp: Float) {
        _homeGridArea.value = widthDp to heightDp
    }

    /** How many columns the home grid has on screen right now. */
    val homeShownColumns: StateFlow<Int> = _homeColumns.asStateFlow()

    /** How many slots, and how many columns, the home grid has on screen right now (it measures itself). */
    fun reportHomeCapacity(capacity: Int, columns: Int) {
        val before = pendingHomeResize
        pendingHomeResize = null
        _homeCapacity.value = capacity
        _homeColumns.value = columns.coerceAtLeast(1)
        // The user just changed the home grid's size: keep each item's cell where it still exists and move
        // only what no longer fits to the next free slot or page, so nothing is hidden by the change.
        if (before != null && System.nanoTime() - before.at < HOME_RESIZE_WINDOW_NS && (before.columns != columns.coerceAtLeast(1) || before.capacity != capacity)) {
            val links = directory.value.links
            val pagesBefore = homeStore.entries.value
            homeStore.change { HomeLayout.resize(it, before.columns, columns, capacity, links) }
            val moved = GridResize.moved(HomeLayout.normalize(pagesBefore, links), homeStore.entries.value)
            if (moved > 0) {
                showSizeNotice(GridResize.message(if (moved == 1) "item" else "items", moved)) {
                    // The raw setter: putting the size back must not move anything again.
                    homeStore.change { pagesBefore }
                    repository.setGridSpec(GridSurface.Home, before.spec)
                }
            }
        }
    }

    /** The home grid's size before a change in Settings, until the grid reports its new size (see [reportHomeCapacity]). */
    private class HomeResize(val columns: Int, val capacity: Int, val at: Long, val spec: GridSpec)

    private var pendingHomeResize: HomeResize? = null

    /** Where [item] is on the home grid: its page and slot, or null when it isn't there. */
    private fun homeSlotOf(item: HomeItem): HomeSlot? {
        val links = directory.value.links
        val pages = HomeLayout.normalize(homeStore.entries.value, links)
        val page = HomeLayout.pageOf(pages, item.historyKey, links) ?: return null
        val slot = pages[page].indexOf(HomeLayout.canonicalKey(item.historyKey, links))
        return if (slot < 0) null else HomeSlot(page, slot)
    }

    /** The last item taken off the home page, offered for undo until [id] is dismissed. */
    data class HomeRemoval(
        val key: String,
        val label: String,
        val slot: HomeSlot,
        val id: Long,
        /** Set when a whole page was removed: the keys it held, put back as page [HomeSlot.page] on undo. */
        val pageKeys: List<String>? = null,
        /** Widgets taken off with it (#139): their ids are only given back once Undo is gone. */
        val widgets: List<HomeWidget> = emptyList(),
    )

    private val _homeRemoval = MutableStateFlow<HomeRemoval?>(null)
    val homeRemoval: StateFlow<HomeRemoval?> = _homeRemoval.asStateFlow()

    /** Whether [item] (or the contact it is linked to) is on the home page. */
    fun isOnHome(item: HomeItem, stored: HomePages = homeStore.entries.value): Boolean =
        HomeLayout.contains(stored, item.historyKey, directory.value.links)

    /** Whether [item] can go on the home page now; says why not when it is full. Already there counts as yes. */
    fun canAddToHome(item: HomeItem): Boolean {
        if (isOnHome(item)) return true
        if (HomeLayout.pageWithRoom(homeShownCounts(), _homeCapacity.value, _homePage.value) == null) {
            toast("Home is full. Remove something first.")
            return false
        }
        return true
    }

    /**
     * Puts [item] on the home page (menus and the screen reader's Add to Home): after the last slot of
     * the page on screen, or when that is full the first page with room, or a new page at the end.
     */
    fun addToHome(item: HomeItem) {
        if (isOnHome(item)) {
            toast("Already on Home")
            return
        }
        val current = _homePage.value
        val page = HomeLayout.pageWithRoom(homeShownCounts(), _homeCapacity.value, current)
        if (page == null) {
            toast("Home is full. Remove something first.")
            return
        }
        homeStore.change { HomeLayout.add(it, item.historyKey, directory.value.links, page = page) }
        if (page != current) toast("Added to Home page ${page + 1}")
    }

    fun removeFromHome(item: HomeItem) = removeFromHome(item.historyKey, item.label)

    /** Takes [key] off the home page and offers to undo it. */
    fun removeFromHome(key: String, label: String) {
        val links = directory.value.links
        var slot: HomeSlot? = null
        homeStore.change { stored ->
            val (next, at) = HomeLayout.remove(stored, key, links)
            slot = at
            next
        }
        slot?.let { setHomeRemoval(HomeRemoval(HomeLayout.canonicalKey(key, links), label, it, System.nanoTime())) }
    }

    fun undoHomeRemoval() {
        val removal = _homeRemoval.value ?: return
        _homeRemoval.value = null
        val links = directory.value.links
        val pageKeys = removal.pageKeys
        if (pageKeys != null) {
            homeStore.change { HomeLayout.insertPage(it, removal.slot.page, pageKeys, links) }
            if (removal.widgets.isNotEmpty()) widgetStore.change { WidgetLayout.afterPageAdded(it, removal.slot.page) + removal.widgets }
            requestHomePage(removal.slot.page)
        } else if (removal.widgets.isNotEmpty()) {
            removal.widgets.forEach(::restoreWidget)
        } else {
            homeStore.change { HomeLayout.restore(it, removal.key, removal.slot, links) }
        }
    }

    fun dismissHomeRemoval(id: Long) {
        if (_homeRemoval.value?.id == id) setHomeRemoval(null)
    }

    /**
     * Page [page]'s slots after a drag, a drop from search or from another page, or a Move action:
     * [slots] is every slot on screen there, slot 0 first, null when empty (see [HomeLayout.applySlots]).
     */
    fun setHomeOrder(page: Int, slots: List<String?>) {
        val capacity = _homeCapacity.value.takeIf { it != Int.MAX_VALUE }
        homeStore.change { HomeLayout.applySlots(it, slots, directory.value.links, page, capacity) }
        // A folder lives on Home or in the dock, not both (#143): one that landed on Home leaves the dock.
        val folders = slots.filterNotNull().filter(HomeFolders::isFolder)
        if (folders.isNotEmpty()) {
            favoriteStore.change { stored -> folders.fold(stored) { acc, key -> Favorites.remove(acc, key, directory.value.links) } }
        }
    }

    /**
     * Moves [key] to the end of page [to] (the screen reader's Move to next/previous page, and the menu).
     * A page past the last is made. Says so when that page is full or there can't be another page.
     */
    fun moveHomeItemToPage(key: String, label: String, to: Int): Boolean {
        val counts = homeShownCounts()
        when {
            to < 0 -> return false
            to >= HomeLayout.MAX_PAGES -> { toast("Home has the most pages (${HomeLayout.MAX_PAGES})"); return false }
            to < counts.size && counts[to] >= _homeCapacity.value -> { toast("Page ${to + 1} is full"); return false }
        }
        homeStore.change { HomeLayout.moveToPage(it, key, directory.value.links, to) }
        toast("Moved $label to page ${to + 1}")
        return true
    }

    /** The number of home pages stored now (at least one). */
    fun homePageCount(): Int = homeStore.entries.value.size.coerceAtLeast(1)

    /**
     * Adds an empty home page at [at] (null = after the last). Returns its index, or null at [HomeLayout.MAX_PAGES].
     * [kept]: added by the user from the page menu, so it stays when left empty; otherwise it was made by
     * carrying an item past the last page and goes if left empty (#140).
     */
    fun addHomePage(at: Int? = null, kept: Boolean = false): Int? {
        val before = homeStore.entries.value.size
        if (before >= HomeLayout.MAX_PAGES) {
            toast("Home has the most pages (${HomeLayout.MAX_PAGES})")
            return null
        }
        homeStore.change { HomeLayout.addPage(it, at, kept) }
        val index = (at ?: before).coerceIn(0, before)
        if (index < before) widgetStore.change { WidgetLayout.afterPageAdded(it, index) }
        return index
    }

    /** Removes home page [page], offering Undo when it held anything. */
    fun removeHomePage(page: Int) {
        var keys: List<String> = emptyList()
        homeStore.change { stored ->
            val (next, removed) = HomeLayout.removePage(stored, page)
            keys = removed
            next
        }
        val widgets = widgetStore.widgets.value.filter { it.surface == WidgetSurface.Grid && it.page == page }
        widgetStore.change { WidgetLayout.afterPageRemoved(it, page) }
        if (keys.any { it != HomeLayout.EMPTY } || widgets.isNotEmpty()) {
            setHomeRemoval(HomeRemoval("", "page ${page + 1}", HomeSlot(page, 0), System.nanoTime(), pageKeys = keys, widgets = widgets))
        }
        requestHomePage((page - 1).coerceAtLeast(0))
    }

    /** Moves home page [from] to position [to], and the pager with it. */
    fun moveHomePage(from: Int, to: Int) {
        val target = to.coerceIn(0, homePageCount() - 1)
        if (from in 0 until homePageCount()) widgetStore.change { WidgetLayout.afterPageMoved(it, from, target) }
        homeStore.change { HomeLayout.movePage(it, from, to) }
        requestHomePage(to.coerceIn(0, homePageCount() - 1))
    }

    // ---- Home screen widgets (#139) ----

    private val widgetStore = WidgetStore(application)

    /** Every placed widget, on every home. */
    val homeWidgets: StateFlow<List<HomeWidget>> = widgetStore.widgets

    /** Gives a removed widget's id back to the system (set by the activity, which owns the widget host). */
    var deleteWidgetId: (Int) -> Unit = {}

    private val widgetGrids = java.util.concurrent.ConcurrentHashMap<WidgetSurface, WidgetGrid>()

    private val _resizingWidget = MutableStateFlow<Int?>(null)

    /** The widget showing its resize handles, if any. */
    val resizingWidget: StateFlow<Int?> = _resizingWidget.asStateFlow()
    fun startWidgetResize(id: Int) { _resizingWidget.value = id }
    fun endWidgetResize() { _resizingWidget.value = null }

    /** A request to show the widget picker for [surface] (page [page] of the Grid home). */
    data class WidgetPick(val surface: WidgetSurface, val page: Int)

    private val _widgetPick = MutableStateFlow<WidgetPick?>(null)
    val widgetPick: StateFlow<WidgetPick?> = _widgetPick.asStateFlow()

    fun openWidgetPicker(surface: WidgetSurface, page: Int = _homePage.value) {
        _widgetPick.value = WidgetPick(surface, if (surface == WidgetSurface.Grid) page else 0)
    }

    fun closeWidgetPicker() { _widgetPick.value = null }

    /** The size of [surface]'s grid as last drawn, or null before it was. */
    fun widgetGrid(surface: WidgetSurface): WidgetGrid? = widgetGrids[surface]

    private val widgetClampJobs = HashMap<WidgetSurface, kotlinx.coroutines.Job>()

    /**
     * A home grid's size as drawn: widgets that no longer fit it are shrunk or moved, never deleted. Only a size that
     * holds for a moment counts, so a passing layout (the first frame, a keyboard) never shrinks a widget.
     */
    fun reportWidgetGrid(surface: WidgetSurface, grid: WidgetGrid) {
        if (grid.cellHeightDp < 8f || grid.cellWidthDp < 8f) return
        if (widgetGrids[surface] == grid) return
        widgetGrids[surface] = grid
        widgetClampJobs[surface]?.cancel()
        widgetClampJobs[surface] = viewModelScope.launch {
            kotlinx.coroutines.delay(WIDGET_GRID_SETTLE_MS)
            clampWidgets(surface, widgetGrids[surface] ?: return@launch)
        }
    }

    private fun clampWidgets(surface: WidgetSurface, grid: WidgetGrid) {
        widgetStore.change { all ->
            val mine = all.filter { it.surface == surface }
            if (mine.isEmpty()) {
                all
            } else {
                val clamped = WidgetLayout.clampToGrid(mine, grid.columns, grid.rows).associateBy { it.id }
                all.map { clamped[it.id] ?: it }
            }
        }
    }

    private fun widgetRects(surface: WidgetSurface, page: Int, except: Int? = null): List<CellRect> =
        widgetStore.widgets.value.filter { it.surface == surface && it.page == page && it.id != except }.map { it.rect }

    /** Page [page] of the Grid home as the slots of a grid of [capacity] (null = empty), from what is stored. */
    private fun gridPageSlots(page: Int, capacity: Int): List<String?> {
        val stored = HomeLayout.normalize(homeStore.entries.value, directory.value.links).getOrElse(page) { emptyList() }
        return HomeLayout.gridSlots(stored, capacity)
    }

    /** Stores [slots] as page [page]'s first slots, keeping whatever is stored past them (a page past the end is made). */
    private fun storeGridPageSlots(page: Int, slots: List<String?>) {
        homeStore.change { stored ->
            val grown = stored + List((page + 1 - stored.size).coerceAtLeast(0)) { emptyList<String>() }
            grown.mapIndexed { i, keys ->
                if (i != page) keys else HomeLayout.withGridSlots(keys, slots)
            }
        }
    }

    /**
     * Makes room for [rect] on [surface] page [page] (widget [except] itself not counted): on the Grid home, items under
     * it move to the nearest free cells (#90). False, with a toast, when it doesn't fit there.
     */
    private fun claimWidgetCells(surface: WidgetSurface, page: Int, rect: CellRect, except: Int?, grid: WidgetGrid): Boolean {
        val others = widgetRects(surface, page, except)
        if (surface == WidgetSurface.History) {
            if (!rect.fits(grid.columns, grid.rows) || others.any { it.overlaps(rect) }) {
                toast(WIDGET_NO_ROOM)
                return false
            }
            return true
        }
        val placed = WidgetLayout.place(gridPageSlots(page, grid.columns * grid.rows), others, rect, grid.columns, grid.rows, repository.leftHanded.value)
        if (placed == null) {
            toast(WIDGET_NO_ROOM)
            return false
        }
        storeGridPageSlots(page, placed)
        return true
    }

    /**
     * Places a bound widget [id] of [provider], [span] cells big on its home's grid, on [surface] (page [page] of
     * the Grid home): the first free spot from the top, or one whose items can move aside. False when there is none.
     */
    fun placeNewWidget(id: Int, provider: String, span: (WidgetGrid) -> Pair<Int, Int>, surface: WidgetSurface, page: Int): Boolean {
        // Widgets are Grid-only; nothing offers to add one elsewhere, and a stale request is refused (its id is deleted).
        if (surface != WidgetSurface.Grid) return false
        val grid = widgetGrids[surface] ?: run {
            toast("Open Home once, then add the widget")
            return false
        }
        val (columns, rows) = span(grid)
        val target = if (surface == WidgetSurface.Grid) page.coerceIn(0, HomeLayout.MAX_PAGES - 1) else 0
        val slots = if (surface == WidgetSurface.Grid) gridPageSlots(target, grid.columns * grid.rows) else emptyList()
        val rect = WidgetLayout.firstFit(slots, widgetRects(surface, target), columns, rows, grid.columns, grid.rows, repository.leftHanded.value)
        if (rect == null) {
            toast(if (surface == WidgetSurface.Grid) "No room for this widget on this page" else "No room for this widget")
            return false
        }
        if (!claimWidgetCells(surface, target, rect, null, grid)) return false
        if (surface == WidgetSurface.Grid && target >= homeStore.entries.value.size) {
            homeStore.change { it + List((target + 1 - it.size).coerceAtLeast(0)) { emptyList<String>() } }
        }
        widgetStore.change { it.filter { w -> w.id != id } + HomeWidget(id, provider, surface, target, rect) }
        return true
    }

    /** Moves [widget] to [rect] of [page] (or resizes it, on its own page). False, with a toast, when it doesn't fit. */
    fun moveWidget(widget: HomeWidget, page: Int, rect: CellRect): Boolean {
        val grid = widgetGrids[widget.surface] ?: return false
        if (widgetStore.widgets.value.none { it.id == widget.id }) return false
        if (!claimWidgetCells(widget.surface, page, rect, widget.id, grid)) return false
        widgetStore.change { list -> list.map { if (it.id == widget.id) it.copy(page = page, rect = rect) else it } }
        return true
    }

    fun resizeWidget(widget: HomeWidget, rect: CellRect): Boolean = moveWidget(widget, widget.page, rect)

    /** Dropped on a side edge: to the page next door (a new one past the last), where it was or the first spot that fits. */
    fun moveWidgetToPage(widget: HomeWidget, side: Int) {
        if (widget.surface != WidgetSurface.Grid) return
        val to = widget.page + side
        if (to < 0) return
        if (to >= HomeLayout.MAX_PAGES) {
            toast("Home has the most pages (" + HomeLayout.MAX_PAGES + ")")
            return
        }
        val grid = widgetGrids[WidgetSurface.Grid] ?: return
        val left = repository.leftHanded.value
        val slots = gridPageSlots(to, grid.columns * grid.rows)
        val others = widgetRects(WidgetSurface.Grid, to)
        val rect = widget.rect.takeIf { WidgetLayout.place(slots, others, it, grid.columns, grid.rows, left) != null }
            ?: WidgetLayout.firstFit(slots, others, widget.rect.colSpan, widget.rect.rowSpan, grid.columns, grid.rows, left)
        if (rect == null) {
            toast("Page " + (to + 1) + " is full")
            return
        }
        if (moveWidget(widget, to, rect)) requestHomePage(to)
    }

    /** Takes [widget] off Home, offering Undo; its id goes back to the system once the offer is gone. */
    fun removeWidget(widget: HomeWidget) {
        if (_resizingWidget.value == widget.id) _resizingWidget.value = null
        widgetStore.change { list -> list.filter { it.id != widget.id } }
        setHomeRemoval(HomeRemoval("", "widget", HomeSlot(widget.page, 0), System.nanoTime(), widgets = listOf(widget)))
    }

    /** Ids Home still holds (placed, or waiting on Undo), so the widget host can delete any others it holds. */
    fun keptWidgetIds(): Set<Int> = widgetStore.widgets.value.mapTo(HashSet()) { it.id } +
        (_homeRemoval.value?.widgets?.map { it.id } ?: emptyList())

    /** Undo of a widget removal: back where it was, or the nearest spot that fits, or (no room) gone with a toast. */
    private fun restoreWidget(widget: HomeWidget) {
        val grid = widgetGrids[widget.surface]
        val placed = grid != null && claimWidgetCellsQuietly(widget, grid)
        if (!placed) {
            toast("No room to put the widget back")
            deleteWidgetId(widget.id)
        }
    }

    private fun claimWidgetCellsQuietly(widget: HomeWidget, grid: WidgetGrid): Boolean {
        val left = repository.leftHanded.value
        val others = widgetRects(widget.surface, widget.page, widget.id)
        val slots = if (widget.surface == WidgetSurface.Grid) gridPageSlots(widget.page, grid.columns * grid.rows) else emptyList()
        val rect = widget.rect.takeIf { WidgetLayout.place(slots, others, it, grid.columns, grid.rows, left) != null }
            ?: WidgetLayout.firstFit(slots, others, widget.rect.colSpan, widget.rect.rowSpan, grid.columns, grid.rows, left)
            ?: return false
        if (widget.surface == WidgetSurface.Grid) {
            storeGridPageSlots(widget.page, WidgetLayout.place(slots, others, rect, grid.columns, grid.rows, left) ?: return false)
        }
        widgetStore.change { it + widget.copy(rect = rect) }
        return true
    }

    private fun setHomeRemoval(next: HomeRemoval?) {
        val old = _homeRemoval.value
        if (old != null && old.id != next?.id) old.widgets.forEach { deleteWidgetId(it.id) }
        _homeRemoval.value = next
    }

    /**
     * Keeps the Grid home's items out of widget cells: an item stored in a cell a widget covers (after a grid size
     * change, a widget restored, or an item added to the first free slot) moves to the nearest free cell, or to the
     * next page when its page has none. Nothing is dropped.
     */
    private fun keepItemsOutOfWidgets() {
        val capacity = _homeCapacity.value
        if (capacity == Int.MAX_VALUE || capacity <= 0) return
        val columns = _homeColumns.value.coerceAtLeast(1)
        val rows = capacity / columns
        val byPage = widgetStore.widgets.value.filter { it.surface == WidgetSurface.Grid }.groupBy { it.page }
        if (byPage.isEmpty() || rows < 1) return
        val left = repository.leftHanded.value
        val links = directory.value.links
        val out = HomeLayout.normalize(homeStore.entries.value, links).toMutableList()
        val spill = ArrayList<Pair<Int, String>>()
        var changed = false
        for ((page, widgets) in byPage) {
            if (page !in out.indices) continue
            val mask = WidgetLayout.mask(widgets.map { it.rect }, columns, rows, left)
            val slots = HomeLayout.gridSlots(out[page], capacity)
            if (mask.none { slots.getOrNull(it) != null }) continue
            val (fixed, overflow) = WidgetLayout.evict(slots, mask, columns, left)
            out[page] = HomeLayout.withGridSlots(out[page], fixed)
            overflow.forEach { spill += page to it }
            changed = true
        }
        if (!changed) return
        var result: HomePages = out
        for ((page, key) in spill) result = HomeLayout.add(result, key, links, page = page + 1)
        homeStore.change { result }
    }

    init {
        viewModelScope.launch {
            combine(homeStore.entries, widgetStore.widgets, _homeCapacity, _homeColumns, repository.leftHanded) { _, _, _, _, _ -> Unit }
                .collectLatest {
                    // Settled first, like the widgets' own grid (see [reportWidgetGrid]).
                    kotlinx.coroutines.delay(WIDGET_GRID_SETTLE_MS)
                    keepItemsOutOfWidgets()
                }
        }
    }

    /** Drops what is gone for good (uninstalled apps, removed shortcuts, deleted contacts) from the home page. */
    private fun pruneHome(dir: Directory) {
        if (dir.apps.isEmpty()) return
        val pm = getApplication<Application>().packageManager
        val catalog = HomeLayout.Catalog(
            appKeys = dir.apps.mapTo(HashSet()) { it.linkKey },
            installedPackages = dir.apps.mapTo(HashSet()) { it.componentName.packageName },
            // Every shortcut that exists, not only the ones shown: turning one off must never remove it from the home page.
            shortcutKeys = search.allShortcuts.value.takeIf { it.isNotEmpty() }?.mapTo(HashSet()) { it.key },
            contactKeys = dir.contacts.takeIf { it.isNotEmpty() }?.mapTo(HashSet()) { it.key },
            deviceSettingKeys = DeviceSettings.catalog.mapTo(HashSet()) { it.key },
            customKeys = dir.links.custom.keys.takeIf { it.isNotEmpty() }?.mapTo(HashSet()) { ItemKeys.custom(it) },
            stillInstalled = { pkg -> runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess },
            // Apps of a work profile or Private Space vanish from the list while it is paused or locked; they are not gone.
            mainUser = android.os.Process.myUserHandle().hashCode().toString(),
            tagNames = repository.tags.book.value.names.toSet(),
        )
        val current = homeStore.entries.value
        if (HomeLayout.prune(current, catalog) != current) homeStore.change { HomeLayout.prune(it, catalog) }
    }


    /**
     * Renames the item [key] (an app, contact, shortcut or custom link) from a tap on its name; a blank
     * [typed] or the default brings the default name back.
     */
    fun renameItem(key: String, typed: String) {
        val dir = directory.value
        val app = dir.renameAppOf(key)
        if (app != null) {
            repository.setAppName(app, typed)
            return
        }
        // Shortcuts and custom links can't be renamed (#106).
        val original = dir.contact(key)?.originalName ?: return
        repository.setItemName(key, typed, original)
    }

    /** The user's tags: every tag with the apps that carry it. */
    val tagBook: StateFlow<TagBook> = repository.tags.book

    private val _editingTag = MutableStateFlow<String?>(null)

    /** The tag the app drawer is editing (tapping apps adds or removes them), or null outside edit mode. */
    val editingTag: StateFlow<String?> = _editingTag.asStateFlow()

    /** Puts the app drawer into edit mode for [tag]; the tag editor's tutorial shows the first time. */
    fun startTagEdit(tag: String) {
        _editingTag.value = tag
        showTutorialIfUnseen(TutorialStore.TAG_EDITOR)
    }

    private val _drawerFolderTag = MutableStateFlow<String?>(null)

    /**
     * The folder whose tag the app drawer is filtered to (#143 review): tapping a folder on Home or in the
     * dock opens the drawer showing that tag's apps. Null when the drawer shows everything.
     */
    val drawerFolderTag: StateFlow<String?> = _drawerFolderTag.asStateFlow()

    /** Opens the app drawer filtered to folder [tag]'s apps. */
    fun openFolder(tag: String) {
        stopTagEdit()
        _drawerFolderTag.value = tag
    }

    /** Leaves the folder view of the drawer (Back or closing it). */
    fun closeFolder() {
        _drawerFolderTag.value = null
    }

    fun stopTagEdit() {
        _editingTag.value = null
    }

    /** Taps in edit mode: adds the app to the tag being edited, or takes it out. */
    fun toggleInEditedTag(app: AppEntry) {
        _editingTag.value?.let { repository.tags.toggle(app.key, it) }
    }

    /** Creates an empty tag; returns its name, or null if it is blank or already exists. */
    fun createTag(typed: String): String? = repository.tags.create(typed)

    /** Renames tag [old]; its Home folders (#143) follow. False if the new name is blank or taken. */
    fun renameTag(old: String, typed: String): Boolean {
        if (!repository.tags.rename(old, typed)) return false
        val new = cleanTag(typed) ?: return true
        homeStore.change { HomeFolders.renamed(it, old, new) }
        favoriteStore.change { HomeFolders.renamedDock(it, old, new) }
        if (_drawerFolderTag.value == old) _drawerFolderTag.value = new
        if (_editingTag.value == old) _editingTag.value = new
        return true
    }

    /** Deletes [tag] from every app; its Home folders (#143) leave their slots empty. */
    fun deleteTag(tag: String) {
        if (_editingTag.value == tag) _editingTag.value = null
        repository.tags.delete(tag)
        homeStore.change { HomeFolders.withoutTag(it, tag) }
        favoriteStore.change { HomeFolders.withoutTagDock(it, tag) }
        if (_drawerFolderTag.value == tag) _drawerFolderTag.value = null
    }

    // ---- Home folders (#143): a folder is a tag shown on Home ----

    /**
     * Renames folder [tag] from a tap on its title (renames the tag). Returns the new name, or null when
     * [typed] is blank or another tag has that name (said in a toast).
     */
    fun renameFolder(tag: String, typed: String): String? {
        val new = cleanTag(typed)
        if (new == null) {
            toast("A folder needs a name")
            return null
        }
        if (new == tag) return tag
        if (!renameTag(tag, typed)) {
            toast("There is already a tag called $new")
            return null
        }
        return new
    }

    /**
     * Makes a new, empty folder on Home page [page] (its page menu): a new tag, placed in the first free
     * slot. Returns its tag, or null when the page is full (said in a toast).
     */
    fun createFolder(page: Int): String? {
        val counts = homeShownCounts()
        if (page < counts.size && counts[page] >= _homeCapacity.value) {
            toast("This page is full. Remove something first.")
            return null
        }
        val name = HomeFolders.newName(repository.tags.book.value.names)
        val tag = repository.tags.create(name) ?: return null
        homeStore.change { HomeLayout.add(it, HomeFolders.key(tag), directory.value.links, page = page) }
        return tag
    }

    /**
     * Makes a folder of [first] and [second] on Home (#143): a new tag, both apps tagged with it, the
     * tile put in [at] of [page] (where the drop landed). The apps leave any other Home slots they had.
     * Returns the new tag, or null when [first] and [second] are the same app.
     */
    fun createFolderFromApps(first: AppEntry, second: AppEntry, page: Int, at: Int): String? {
        if (first.key == second.key) return null
        val name = HomeFolders.newName(repository.tags.book.value.names)
        val tag = repository.tags.create(name) ?: return null
        repository.setAppTags(first, first.tags + tag)
        repository.setAppTags(second, second.tags + tag)
        val folder = HomeFolders.key(tag)
        val links = directory.value.links
        homeStore.change { pages ->
            // Both apps leave Home (they live in the folder now); the folder takes the drop slot.
            var next = HomeLayout.remove(pages, first.linkKey, links).first
            next = HomeLayout.remove(next, second.linkKey, links).first
            HomeLayout.add(next, folder, links, at = at, page = page)
        }
        toast("Folder $tag")
        return tag
    }

    /**
     * Puts [app] in folder [tag] (tags it), dragged there from Home or the dock. The app lives in the folder
     * now, so its own slot on Home or in the dock is left empty and saved that way (#158). Said in a toast;
     * already there says so.
     */
    fun addToFolder(tag: String, app: AppEntry) {
        val links = directory.value.links
        val (pages, dock) = HomeFolders.movedIntoFolder(homeStore.entries.value, favoriteStore.entries.value, app.linkKey, links)
        if (pages != homeStore.entries.value) homeStore.change { pages }
        if (dock != favoriteStore.entries.value) favoriteStore.change { dock }
        if (tag in app.tags) {
            toast("${app.label} is already in $tag")
            return
        }
        repository.setAppTags(app, app.tags + tag)
        toast("Added ${app.label} to $tag")
    }

    /** Takes [app] out of folder [tag] (untags it); the tag itself stays. */
    fun removeFromFolder(tag: String, app: AppEntry) {
        repository.setAppTags(app, app.tags - tag)
        toast("Removed ${app.label} from $tag")
    }

    /** Replaces the user's tags on [entry]. */
    fun setAppTags(entry: AppEntry, tags: List<String>) = repository.setAppTags(entry, tags)

    fun setIconShape(shape: IconShape) = repository.setIconShape(shape)
    fun setForceShape(force: Boolean) = repository.setForceShape(force)
    fun setCardBackground(mode: com.psyberition.arcessa.data.CardBackground) = repository.setCardBackground(mode)

    /** The colour of every card when the card background is Custom. */
    val customCardColor = repository.customCardColor

    fun setCustomCardColor(color: Int) = repository.setCustomCardColor(color)


    val forcePortrait: StateFlow<Boolean> = repository.forcePortrait
    fun setForcePortrait(on: Boolean) = repository.setForcePortrait(on)

    /** The card lists' Auto columns: true when the screen-size default is one column. */
    val autoSingleColumn: StateFlow<Boolean> = repository.autoSingleColumn
    val gridSettings: StateFlow<GridSettings> = repository.gridSettings
    fun setGridSpec(surface: GridSurface, spec: GridSpec) {
        if (surface == GridSurface.Home && _homeCapacity.value != Int.MAX_VALUE && spec != repository.gridSettings.value[surface]) {
            pendingHomeResize = HomeResize(_homeColumns.value, _homeCapacity.value, System.nanoTime(), repository.gridSettings.value[surface])
        }
        val prevSpec = repository.gridSettings.value[surface]
        val prevSaved = dockSaved()
        repository.setGridSpec(surface, spec)
        if (surface == GridSurface.Dock && spec.columns != prevSpec.columns) {
            val rows = dockRowsNow()
            resizeDock(dockColumns(prevSpec), rows, dockColumns(spec), rows, prevSpec, prevSaved)
        }
    }

    /** The most columns any surface may have on this screen. */
    fun maxGridColumns(): Int = GridSize.maxColumns(getApplication<Application>().resources.configuration.smallestScreenWidthDp)
    fun refreshSingleColumnDefault() = repository.refreshSingleColumnDefault()

    val leftHanded: StateFlow<Boolean> = repository.leftHanded
    fun setLeftHanded(on: Boolean) = repository.setLeftHanded(on)

    val addNewAppsToHistory: StateFlow<Boolean> = repository.addNewAppsToHistory
    fun setAddNewAppsToHistory(on: Boolean) = repository.setAddNewAppsToHistory(on)

    /** The saved hidden-apps lock choice; whether it applies now is [com.psyberition.arcessa.data.HiddenAppsLock.effectiveMode]. */
    val hiddenLockMode: StateFlow<HiddenLockMode> = hiddenLock.mode

    /** Whether a Custom PIN is saved. */
    val hiddenPinSet: StateFlow<Boolean> = hiddenLock.pinSet

    /**
     * Whether the hidden-apps list was unlocked this visit. Kept in the ViewModel so a rotation
     * doesn't lock it; cleared when leaving the list or the app goes to the background. Never saved.
     */
    var hiddenAppsUnlocked: Boolean = false

    /** Whether the hidden-apps lock was passed for the Factory reset dialog in this visit. Never saved. */
    var factoryResetAuthorized: Boolean = false

    fun setHiddenLockNone() = hiddenLock.setNone()
    fun setHiddenLockDevice() = hiddenLock.setDevice()
    suspend fun setHiddenLockPin(pin: String) = hiddenLock.setPin(pin)
    suspend fun verifyHiddenPin(pin: String): com.psyberition.arcessa.data.PinResult = hiddenLock.verifyPin(pin)

    /** Time left, in ms, before a PIN can be tried again (0 when it can). */
    fun hiddenPinWaitMs(): Long = hiddenLock.pinWaitMs()

    /** Hidden apps page > Unhide all: shows every hidden app again and removes the hidden-apps lock, which protected that list. */
    fun unhideAllApps() {
        visibility.clearHidden()
        hiddenLock.setNone()
    }

    val excludeFavorites: StateFlow<Boolean> = repository.excludeFavorites
    fun setExcludeFavorites(on: Boolean) = repository.setExcludeFavorites(on)

    val surfaceStyle: StateFlow<SurfaceStyle> = repository.surfaceStyle
    fun setSurfaceStyle(style: SurfaceStyle) = repository.setSurfaceStyle(style)

    val surfaceBorder: StateFlow<Boolean> = repository.surfaceBorder
    fun setSurfaceBorder(on: Boolean) = repository.setSurfaceBorder(on)
    val surfaceCustomColor: StateFlow<Int> = repository.surfaceCustomColor
    fun setSurfaceCustomColor(color: Int) = repository.setSurfaceCustomColor(color)
    val areaSurfaces: StateFlow<Map<com.psyberition.arcessa.data.SurfaceArea, com.psyberition.arcessa.data.AreaSurface>> = repository.areaSurfaces
    fun setAreaStyle(area: com.psyberition.arcessa.data.SurfaceArea, style: com.psyberition.arcessa.data.AreaStyle) = repository.setAreaStyle(area, style)
    fun setAreaCustomColor(area: com.psyberition.arcessa.data.SurfaceArea, color: Int) = repository.setAreaCustomColor(area, color)
    fun setAreaBorder(area: com.psyberition.arcessa.data.SurfaceArea, on: Boolean?) = repository.setAreaBorder(area, on)
    val drawerExcludeFavorites: StateFlow<Boolean> = repository.drawerExcludeFavorites
    fun setDrawerExcludeFavorites(on: Boolean) = repository.setDrawerExcludeFavorites(on)
    val dockDynamic: StateFlow<Boolean> = repository.dockDynamic
    fun setDockDynamic(on: Boolean) = repository.setDockDynamic(on)
    fun setNameTags(surface: GridSurface, choice: Boolean?) = repository.setNameTags(surface, choice)
    fun setCardsNameTags(on: Boolean) = repository.setCardsNameTags(on)

    val defaultSearch: StateFlow<String?> = repository.defaultSearch
    fun setDefaultSearch(key: String) = repository.setDefaultSearch(key)

    /** Search apps the user shows (packages); null until the first-setup defaults are stored. */
    val enabledSearchApps: StateFlow<Set<String>?> = repository.enabledSearchApps
    fun setSearchAppEnabled(packageName: String, enabled: Boolean) = repository.setSearchAppEnabled(packageName, enabled)

    /** "Remove from search": turns [packageName] off in the Search apps set (the bar updates live). */
    fun removeSearchApp(packageName: String) =
        repository.setSearchAppEnabled(packageName, false)

    private val _searchApps = MutableStateFlow<List<SearchApp>>(emptyList())

    /** Installed apps that can run a text search, re-read whenever the launcher resumes. */
    val searchApps: StateFlow<List<SearchApp>> = _searchApps.asStateFlow()

    /** Runs [query] in the search app [app]. Records nothing in history. */
    fun runAppSearch(app: SearchApp, query: String) {
        if (!SearchAppLauncher.search(getApplication(), app, query)) toast("Couldn't search in ${app.label}")
    }

    /** Empties the launch history. Favorites, tags and custom names are untouched. */
    fun clearHistory() {
        historyStore.clear()
        // The launch counts behind Most used go with it.
        launchCounts.clear()
    }

    /** Re-queries apps, re-reads the icon pack and redraws all icons. */
    fun reloadAll() {
        repository.reloadAll()
        search.refresh(force = true)
    }

    fun setIconPack(packageName: String?) = repository.setIconPack(packageName)

    suspend fun installedIconPacks() = repository.installedIconPacks()

    fun cachedIconPacks() = repository.cachedIconPacks()

    fun hasContactsPermission() = search.hasContactsPermission()
    fun setContactsEnabled(enabled: Boolean) = search.setContactsEnabled(enabled)
    fun setShortcutsEnabled(enabled: Boolean) = search.setShortcutsEnabled(enabled)
    fun setShortcutAppOn(appKey: String, on: Boolean) = search.setShortcutAppOn(appKey, on)
    fun setShortcutOn(shortcutKey: String, on: Boolean) = search.setShortcutOn(shortcutKey, on)
    fun setBrowsingShortcuts(on: Boolean) = search.setBrowsingShortcuts(on)

    /** The picture of [shortcut] for the Shortcuts page, which also lists the ones that are off (the directory lacks those). */
    fun cachedShortcutIcon(shortcut: ShortcutEntry): RenderedIcon? = repository.cachedIconByKey(cacheKey(shortcut.key))

    suspend fun loadShortcutIcon(shortcut: ShortcutEntry): RenderedIcon? =
        repository.loadShaped(shortcut.key, shortcut.packageName.hashCode()) { search.shortcutIcon(shortcut) }

    /** The launcher icon of an app on the Shortcuts page, by package and user. */
    suspend fun loadShortcutAppIcon(packageName: String, user: android.os.UserHandle): RenderedIcon? {
        val app = apps.value.firstOrNull { it.componentName.packageName == packageName && it.user == user } ?: return null
        return repository.loadIcon(app)
    }

    fun cachedShortcutAppIcon(packageName: String, user: android.os.UserHandle): RenderedIcon? =
        apps.value.firstOrNull { it.componentName.packageName == packageName && it.user == user }
            ?.let { cachedIcon(it.linkKey) }
    fun setDeviceSettingsEnabled(enabled: Boolean) = search.setDeviceSettingsEnabled(enabled)

    /** Call when the launcher returns to the front: re-reads shortcuts (the home role may have changed). */
    fun refreshSources() {
        // Fallback for "Add new apps to history": a package callback can be missed while Arcessa is in
        // the background, so the app list (and the new-install check) is reloaded every time it returns.
        repository.reload()
        search.refresh()
        viewModelScope.launch(Dispatchers.IO) {
            val apps = DemoMode.filterSearchApps(SearchAppLauncher.installedApps(getApplication()))
            // First setup: enable only the default roles (an empty scan waits for the next one).
            if (apps.isNotEmpty()) {
                val context = getApplication<Application>()
                val packages = apps.map { it.packageName }
                if (repository.enabledSearchApps.value == null) {
                    repository.initEnabledSearchApps(
                        DemoMode.initialSearchPackages(
                            packages,
                            SearchApps.defaultEnabled(
                                packages,
                                SearchAppLauncher.defaultBrowserPackage(context),
                                SearchAppLauncher.defaultMusicPackage(context, packages),
                            ),
                        ),
                    )
                } else if (!repository.searchMusicMigrationDone) {
                    // Upgrade from 0.7.2: re-run only the default-music detection and turn it on.
                    repository.migrateSearchMusicDefault(SearchAppLauncher.defaultMusicPackage(context, packages))
                }
            }
            _searchApps.value = apps
        }
        if (pendingUninstallRefresh) {
            pendingUninstallRefresh = false
            repository.reload()
        }
    }

    init {
        viewModelScope.launch(Dispatchers.Default) { directory.collect(::pruneHome) }
        viewModelScope.launch(Dispatchers.Default) { directory.collect(::seedHomeIfNew) }
        // "Add new apps to history": put each newly installed app at the front of the history, through
        // the same rules as a launch, so hidden and excluded apps stay out.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            repository.newInstalls.collect { fresh -> fresh.forEach { recordLaunch(it.linkKey) } }
        }
        tutorials.settleBasics()
        historyStore.start()
        repository.start()
        search.start()
        DemoMode.installHistorySeed(viewModelScope, repository.apps, search.contacts, historyStore)
    }

    // ---- Launching ----

    fun launch(entry: AppEntry) {
        repository.launch(entry)
        recordLaunch(entry.linkKey)
    }

    /** Opens a system settings page. Not recorded in history: it is a search result, not something you launched. */
    fun launchDeviceSetting(setting: DeviceSetting) {
        if (!search.startDeviceSetting(setting)) toast("Couldn't open ${setting.label}")
    }

    /** Opens a custom link that sits on the home page by itself (not from its contact's card). */
    fun launchCustomLink(link: CustomLink) = openLinkedItem(ItemKeys.custom(link.id))

    fun launchShortcut(entry: ShortcutEntry) {
        if (search.startShortcut(entry)) recordLaunch(entry.key) else toast("Couldn't open ${entry.label}")
    }

    /**
     * Puts [key] (an app, shortcut or contact) at the front of the history; linked items count as
     * their contact. A hidden app, an app excluded from history, and a shortcut of a fully hidden
     * package are not recorded.
     */
    fun recordLaunch(key: String) {
        val dir = directory.value
        val links = dir.links
        val canonical = History.canonicalKey(key, links)
        val hidden = visibility.hidden.value
        val concealed = AppVisibility.fullyHiddenPackages(dir.apps.map { it.componentName.packageName to it.key }, hidden)
        if (!AppVisibility.recordsHistory(canonical, hidden, visibility.historyExcluded.value, concealed)) return
        historyStore.record(key, links)
        launchCounts.record(key, links)
    }

    fun removeFromHistory(key: String) {
        historyStore.remove(key, directory.value.links)
        launchCounts.remove(key, directory.value.links)
    }

    fun isAppHidden(app: AppEntry): Boolean = app.key in visibility.hidden.value

    fun isHistoryExcluded(app: AppEntry): Boolean = app.key in visibility.historyExcluded.value

    /** Hides [app] and drops its history. Does not set exclude-from-history. */
    fun hideApp(app: AppEntry) {
        visibility.setHidden(app.key, true)
        purgeLaunch(app, hiding = true)
    }

    /** Shows [app] in the drawer and search again. A separate history exclusion stays on. */
    fun unhideApp(app: AppEntry) {
        visibility.setHidden(app.key, false)
    }

    /** [excluded] keeps [app] out of history for good, and drops the entries it already has. */
    fun setHistoryExcluded(app: AppEntry, excluded: Boolean) {
        visibility.setHistoryExcluded(app.key, excluded)
        if (excluded) purgeLaunch(app, hiding = false)
    }

    private fun purgeLaunch(app: AppEntry, hiding: Boolean) {
        val dir = directory.value
        val hidden = visibility.hidden.value
        val pkg = app.componentName.packageName
        val fullyHidden = hiding && pkg in AppVisibility.fullyHiddenPackages(
            dir.apps.map { it.componentName.packageName to it.key },
            hidden,
        )
        launchCounts.remove(app.linkKey, dir.links)
        // Like history, the shortcuts of a fully hidden package lose their counts too.
        if (fullyHidden) launchCounts.removeShortcutsOf(pkg)
        historyStore.edit(
            transform = {
                if (hiding) AppVisibility.purgeOnHide(it, app.linkKey, pkg, fullyHidden, dir.links)
                else History.remove(it, app.linkKey, dir.links)
            },
            exactDrops = setOf(History.canonicalKey(app.linkKey, dir.links)),
            shortcutPackages = if (fullyHidden) setOf(pkg) else emptySet(),
        )
    }

    /** True when CALL_PHONE is granted, so the contact card's call button can place the call directly. */
    fun hasCallPermission(): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(getApplication(), android.Manifest.permission.CALL_PHONE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /**
     * Places a call to [number] directly (ACTION_CALL, needs CALL_PHONE). The in-call screen opens in
     * the phone app's own task, so hanging up returns to Arcessa. False if it couldn't start.
     */
    fun placeCall(contact: ContactEntry, number: String): Boolean =
        launchContactAction(contact, Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))

    /** Opens the dialer with [number] filled in (ACTION_DIAL), the fallback when CALL_PHONE is denied. */
    fun openDialer(contact: ContactEntry, number: String): Boolean =
        launchContactAction(contact, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))

    /** Starts [intent] for [contact] (call, message, email, open in Contacts) and records the launch if it worked. */
    fun launchContactAction(contact: ContactEntry, intent: Intent): Boolean =
        startActivity(intent).also { if (it) recordLaunch(contact.key) }

    /**
     * Opens [address] in the user's maps app (`geo:0,0?q=`). If nothing handles that, opens the same
     * search in the browser. False, with a toast, when neither works.
     */
    fun openContactAddress(contact: ContactEntry, address: String): Boolean {
        if (ContactAddresses.searchQuery(address).isEmpty()) return false
        val opened = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ContactAddresses.geoUri(address)))) ||
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ContactAddresses.webFallbackUri(address))))
        if (opened) recordLaunch(contact.key) else toast("Couldn't open maps")
        return opened
    }

    /** Opens the system App info screen; coming back keeps the current page and scroll position. */
    fun openAppInfo(entry: AppEntry) {
        if (repository.openAppInfo(entry)) returningFromSystemScreen = true else toast("Couldn't open App info")
    }

    /** The system App info screen of [packageName] (search apps bar menu). */
    fun openPackageInfo(packageName: String) {
        if (repository.openPackageInfo(packageName)) returningFromSystemScreen = true else toast("Couldn't open App info")
    }

    /** False for system apps that can't be removed (and for Arcessa itself). */
    fun canUninstall(entry: AppEntry): Boolean = repository.canUninstall(entry)

    /** Opens the system uninstall prompt; the app list refreshes when the launcher is next resumed. */
    fun uninstall(entry: AppEntry) {
        if (repository.uninstall(entry)) {
            pendingUninstallRefresh = true
            returningFromSystemScreen = true
        } else {
            toast("Couldn't start the uninstall")
        }
    }

    /**
     * True once after a menu action sent the user to a system screen (the uninstall prompt, App info),
     * so the resume that follows keeps the current page and scroll position instead of going home.
     */
    /** Whether the launcher is leaving for a system screen (App info, uninstall), without clearing it. */
    fun isLeavingForSystemScreen(): Boolean = returningFromSystemScreen

    fun consumeReturningFromSystemScreen(): Boolean = returningFromSystemScreen.also { returningFromSystemScreen = false }

    private var returningFromSystemScreen = false

    private var pendingUninstallRefresh = false

    /**
     * Opens whatever [key] stands for (a linked app, shortcut, contact or custom link), from the card
     * of [contactKey]. The history records the contact, not the linked item.
     */
    // ---- Call and Message defaults ----

    private val launcherDefaultsStore = LauncherDefaultsStore(application)

    /** The apps chosen with "Always" for the contact card's Call and Message buttons. */
    val launcherDefaults: StateFlow<LauncherDefaultApps> = launcherDefaultsStore.defaults

    /** Saves [packageName] as the default app for [action], or clears it (null) so the chooser shows again. */
    fun setLauncherDefault(action: ContactAction, packageName: String?) =
        launcherDefaultsStore.set(action, packageName?.takeIf { it.isNotBlank() })

    private fun systemIntent(action: ContactAction): Intent = when (action) {
        ContactAction.Call -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", "0", null))
        ContactAction.Message -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", "0", null))
    }

    /** The app Android itself uses for [action]: the default dialer or SMS app. */
    fun systemOption(action: ContactAction): ActionOption {
        val app = getApplication<Application>()
        val pm = app.packageManager
        val handlers = runCatching {
            pm.queryIntentActivities(systemIntent(action), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrDefault(emptyList())
        val packages = handlers.map { it.activityInfo.packageName }.filter { it != "android" }.distinct()
        val preferred = runCatching {
            when (action) {
                ContactAction.Call -> app.getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage
                ContactAction.Message -> android.provider.Telephony.Sms.getDefaultSmsPackage(app)
            }
        }.getOrNull()
        val pkg = preferred?.takeIf { it in packages } ?: packages.firstOrNull().orEmpty()
        val label = handlers.firstOrNull { it.activityInfo.packageName == pkg }?.loadLabel(pm)?.toString()
            ?: if (action == ContactAction.Call) "Phone" else "Messages"
        return ActionOption(pkg, label)
    }

    /**
     * The ways to [action] [contact]: the system app, plus the contact's linked calling or messaging
     * shortcuts, one per app.
     */
    fun contactActionOptions(action: ContactAction, dir: Directory, contact: ContactEntry): List<ActionOption> {
        val shortcuts = dir.links.childrenOf(contact.key).mapNotNull(dir::shortcut)
            .filter { !ShortcutFolding.isContactsApp(it.packageName) }
            .filter { ShortcutFolding.classify(it.label, it.packageName, it.categories) == action }
            .map { ActionShortcut(it.key, it.label, it.packageName, it.appLabel) }
        return ContactActionOptions.build(systemOption(action), shortcuts)
    }

    /** The dialer and SMS app Android uses, per action, for the contact card's duplicate check ([LinkedShortcuts]). */
    suspend fun systemPackages(): Map<ContactAction, String> = withContext(Dispatchers.IO) {
        ContactAction.values().associateWith { systemOption(it).packageName }
    }

    /** The shortcut [key] as the contact card's Linked section sees it, or null when it is not a shortcut. */
    fun linkedShortcut(dir: Directory, key: String): LinkedShortcut? =
        dir.shortcut(key)?.let { LinkedShortcut(it.key, it.label, it.packageName, it.appLabel, it.categories) }

    /** Opens the shortcut [shortcutKey] for [contact] (a chosen Call or Message app) and records the contact in the history. */
    fun launchContactShortcut(contact: ContactEntry, shortcutKey: String): Boolean {
        val shortcut = directory.value.shortcut(shortcutKey) ?: return false
        val ok = search.startShortcut(shortcut)
        if (ok) recordLaunch(contact.key) else toast("Couldn't open ${shortcut.label}")
        return ok
    }

    /** Apps that can be picked as the default for [action] in Settings: the system app and the chat apps seen in shortcuts. */
    suspend fun launcherDefaultChoices(action: ContactAction): List<ActionOption> = withContext(Dispatchers.IO) {
        val system = systemOption(action)
        val fromShortcuts = directory.value.shortcuts
            .filter { !ShortcutFolding.isContactsApp(it.packageName) }
            .filter { ShortcutFolding.classify(it.label, it.packageName, it.categories) == action }
            .map { ActionOption(it.packageName, it.appLabel) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
        val saved = launcherDefaults.value.packageFor(action)
        val extra = if (saved != null) listOf(ActionOption(saved, packageLabel(saved))) else emptyList()
        (listOf(system) + fromShortcuts + extra).filter { it.packageName.isNotBlank() }.distinctBy { it.packageName }
    }

    /** The name of the app [packageName], or the package itself when it can't be read. */
    fun packageLabel(packageName: String): String = runCatching {
        val pm = getApplication<Application>().packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    fun cachedPackageIcon(packageName: String): RenderedIcon? = repository.cachedIconByKey("pkg:$packageName")

    /** The launcher icon of [packageName], for the chooser and the defaults page. */
    suspend fun loadPackageIcon(packageName: String): RenderedIcon? =
        repository.loadPlain("pkg:$packageName") { size ->
            val pm = getApplication<Application>().packageManager
            (repository.packageIconDrawable(packageName, android.os.Process.myUserHandle())
                ?: runCatching { pm.getApplicationIcon(packageName) }.getOrNull())
                ?.toBitmap(size, size)
        }

    fun openLinked(key: String, contactKey: String) {
        openLinkedItem(key)
        recordLaunch(contactKey)
    }

    private fun openLinkedItem(key: String) {
        val dir = directory.value
        when {
            dir.app(key) != null -> repository.launch(dir.app(key)!!)
            dir.shortcut(key) != null -> dir.shortcut(key)!!.let {
                if (!search.startShortcut(it)) toast("Couldn't open ${it.label}")
            }
            dir.contact(key) != null -> startActivity(
                Intent(Intent.ACTION_VIEW, dir.contact(key)!!.lookupUri),
            )
            dir.custom(key) != null -> {
                val link = dir.custom(key)!!
                val ok = when {
                    link.url.isNotBlank() -> startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(link.url.trim())).also { i ->
                            link.openWithPackage?.let { i.setPackage(it) }
                        },
                    )
                    link.openWithPackage != null -> repository.launchPackage(link.openWithPackage)
                    else -> false
                }
                if (!ok) toast("Couldn't open ${link.label}")
            }
        }
    }

    /** Starts an external activity; false if nothing can handle it. */
    fun startActivity(intent: Intent): Boolean = runCatching {
        getApplication<Application>().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess

    fun toast(message: String) =
        Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()

    // ---- Icons ----

    /** Cached icon if already loaded, for showing it immediately without a flash. */
    fun cachedIcon(iconKey: String): RenderedIcon? = repository.cachedIconByKey(cacheKey(iconKey))

    /**
     * Loads the picture for [iconKey]: an app's launcher icon, a shortcut's icon, a contact's photo (or
     * initial), or the app a custom link opens with. Cached, and never on the main thread.
     */
    suspend fun loadIcon(iconKey: String): RenderedIcon? {
        if (iconKey.startsWith(SEARCH_APP_ICON_PREFIX)) {
            val pkg = iconKey.removePrefix(SEARCH_APP_ICON_PREFIX)
            // Shaped and coloured like the app's own grid icon, so Colored cards works in the bar.
            return repository.loadSearchAppIcon(iconKey, pkg)
        }
        val dir = directory.value
        dir.app(iconKey)?.let { return repository.loadIcon(it) }
        dir.shortcut(iconKey)?.let { s ->
            return repository.loadShaped(s.key, s.packageName.hashCode()) { search.shortcutIcon(s) }
        }
        dir.deviceSetting(iconKey)?.let { s ->
            return repository.loadShaped(s.key, 0) { search.deviceSettingIcon() }
        }
        dir.contact(iconKey)?.let { c ->
            return repository.loadContactIcon(c.key, c, search::contactPhoto) { size -> search.contactAvatar(c, size) }
        }
        dir.custom(iconKey)?.openWithPackage?.let { pkg ->
            return repository.loadPlain(iconKey) { size ->
                repository.packageIconDrawable(pkg, android.os.Process.myUserHandle())
                    ?.toBitmap(size, size)
            }
        }
        return null
    }

    private fun cacheKey(iconKey: String) =
        if (iconKey.startsWith(ItemKeys.APP)) iconKey.removePrefix(ItemKeys.APP) else iconKey

    /** The small app-icon badge of a shortcut. */
    fun cachedBadge(shortcut: ShortcutEntry): RenderedIcon? = repository.cachedIconByKey(badgeKey(shortcut))

    suspend fun loadBadge(shortcut: ShortcutEntry): RenderedIcon? =
        repository.loadPlain(badgeKey(shortcut)) { size ->
            repository.packageIconDrawable(shortcut.packageName, shortcut.user)
                ?.toBitmap(size, size)
        }

    private fun badgeKey(s: ShortcutEntry) = "badge:${s.packageName}#${s.user.hashCode()}"

    // ---- Contact card ----

    suspend fun contactDetails(contact: ContactEntry): ContactDetails = search.contactDetails(contact)

    suspend fun contactBigAvatar(contact: ContactEntry) =
        repository.shapeContactPicture(contact.key, search.contactBigAvatar(contact))

    /** The photo the user picked per contact (see [PhotoPicks]). */
    val photoPicks: StateFlow<PhotoPicks> = search.photoPicks

    suspend fun contactPhotoOptions(contact: ContactEntry) = search.contactPhotoOptions(contact)
    suspend fun contactDefaultAvatar(contact: ContactEntry, sizePx: Int) =
        repository.shapeContactPicture(contact.key, search.contactDefaultAvatar(contact, sizePx))
    suspend fun contactSourceAvatar(contact: ContactEntry, source: PhotoSource, sizePx: Int) =
        repository.shapeContactPicture(contact.key, search.contactSourceAvatar(contact, source, sizePx))

    /** Applies a choice from the picture dialog and reloads the contact's picture everywhere it shows. */
    fun choosePicture(contact: ContactEntry, choice: PictureChoice) {
        search.choosePicture(contact.key, choice)
        repository.refreshIcon(contact.key)
    }

    // ---- Links ----

    fun link(primary: String, child: String) = search.link(primary, child)
    fun unlink(child: String) = search.unlink(child)
    fun unlinkAll(primary: String) = search.unlinkAll(primary)
    fun addCustomLink(primary: String, label: String, url: String, openWithPackage: String?) =
        search.addCustomLink(primary, label, url, openWithPackage)

    override fun onCleared() {
        repository.stop()
        search.stop()
    }
}

/** Apps, contacts, shortcuts and links, grouped so they can be combined with the visibility sets. */
private data class Catalog(
    val apps: List<AppEntry>,
    val contacts: List<ContactEntry>,
    val shortcuts: List<ShortcutEntry>,
    val links: LinkState,
    val deviceSettings: List<DeviceSetting>,
)

/** Said when a widget can't go where it was dropped or resized to. */
private const val WIDGET_NO_ROOM = "Not enough room there"

/** How long a home grid's size must hold before widgets are fitted to it. */
private const val WIDGET_GRID_SETTLE_MS = 600L
