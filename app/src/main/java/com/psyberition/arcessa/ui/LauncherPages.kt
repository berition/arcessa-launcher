package com.psyberition.arcessa.ui

import com.psyberition.arcessa.data.SurfaceArea
import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.ScreenSpecs
import com.psyberition.arcessa.data.HiddenAppsLock
import com.psyberition.arcessa.data.DockOrder
import com.psyberition.arcessa.data.HiddenLockMode
import com.psyberition.arcessa.data.LockStep
import com.psyberition.arcessa.data.History
import com.psyberition.arcessa.data.DockGrid
import com.psyberition.arcessa.data.DockRows
import com.psyberition.arcessa.data.DockSlots
import com.psyberition.arcessa.data.DockToHome
import com.psyberition.arcessa.data.HomeLayout
import com.psyberition.arcessa.data.HomeMode
import com.psyberition.arcessa.data.MinimalHome
import com.psyberition.arcessa.data.SearchApp
import com.psyberition.arcessa.data.SearchButtonTap
import com.psyberition.arcessa.data.searchButtonTap
import com.psyberition.arcessa.data.searchAppQuery

/**
 * The launcher's main screen: recent launches (apps, contacts, shortcuts), most recent at the
 * bottom right. The search pill does the full search (apps plus contacts and shortcuts when
 * enabled); while a query is typed the results replace the history and hug the bottom.
 *
 * The round button opens the app drawer on tap and Settings on long-press.
 */
@Composable
fun HistoryScreen(
    viewModel: AppListViewModel,
    query: String,
    onQueryChange: (String) -> Unit,
    resetTick: Int,
    /** Resets Home in onStop (an app was launched, or the launcher left the foreground), out of sight. */
    stopResets: MinimalHome.StopResets? = null,
    iconEpoch: Int,
    iconLarge: Boolean,
    searchBarHeight: Dp,
    onOpenDrawer: () -> Unit,
    /** Shared with the drawer, so a drag that starts there is carried onto Home (#92). */
    sharedHomeDrag: HomeDragSource? = null,
    onOpenSettings: () -> Unit,
    /** Wallpaper from the home's empty-space menu (#145): a photo from the gallery, or the system picker. */
    onWallpaperGallery: () -> Unit = {},
    onWallpaperSystem: () -> Unit = {},
) {
    val directory by viewModel.directory.collectAsState()
    val history by viewModel.history.collectAsState()
    val autoSingleColumn by viewModel.autoSingleColumn.collectAsState()
    val grid by viewModel.gridSettings.collectAsState()
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    val contactsOn by viewModel.contactsEnabled.collectAsState()
    val shortcutsOn by viewModel.shortcutsEnabled.collectAsState()
    val gridState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    val searching = query.isNotBlank()
    val searchResults = remember(directory, query) { if (query.isBlank()) emptyList() else directory.results(query) }
    val iconSize = if (iconLarge) CardIconSizeLarge else CardIconSize
    // Grid size and name tags (Settings > Grid size): the list shows history or search results, each with its own.
    val historySpec = grid[GridSurface.History]
    val historyColumns = ScreenSpecs.listColumns(GridSurface.History, historySpec, autoSingleColumn, smallestWidth)
    val listSurface = if (searching) GridSurface.Results else GridSurface.History
    val listSpec = grid[listSurface]
    val listColumns = ScreenSpecs.listColumns(listSurface, listSpec, autoSingleColumn, smallestWidth)
    val homeSpec = grid[GridSurface.Home]
    val dockSpec = grid[GridSurface.Dock]
    // Dynamic (#74): the fixed grid is ignored and the cards share the width (see DockGrid.dynamic).
    val dockDynamic by viewModel.dockDynamic.collectAsState()
    // Dock > Dock pages (#182), separate from Dynamic. With both on, each page holds dockRows rows of Dynamic cards.
    val dockPagesOn by viewModel.dockPages.collectAsState()
    val dockSlots = if (dockDynamic) null else GridSize.clamp(dockSpec.columns, smallestWidth)
    val dockIconSize = dockSlots?.let { gridIconSize(iconSize, it) } ?: iconSize

    // The favorites dock: capped to what fits, hidden when empty.
    val dockSlotItems by viewModel.dockSlots.collectAsState()
    val capacity = remember(iconLarge) { viewModel.favoriteRowCapacity() }
    val dockSort by viewModel.dockSort.collectAsState()
    val leftHanded by viewModel.leftHanded.collectAsState()
    // Dock rows (Settings > Grid size > Dock): as chosen, within what this screen's height allows.
    val chosenDockRows by viewModel.dockRows.collectAsState()
    val dockRowsAuto by viewModel.dockRowsAuto.collectAsState()
    val dockRowHeightDp = dockRowHeight(dockIconSize, dockSpec.labels)
    val dockRowsMax = DockRows.maxRows(LocalConfiguration.current.screenHeightDp.toFloat(), dockRowHeightDp.value)
    val dockRows = DockRows.effective(chosenDockRows, dockRowsAuto, dockRowsMax)
    // Positions in each row: the chosen grid size, or for Auto what fits the width.
    val dockPerRow = dockSlots ?: capacity
    // What fits, first slot first; a sorted dock is drawn from the thumb's side.
    // The dock is slots (see [DockSlots]): every slot up to the last filled one, in slot order, never capped;
    // what doesn't fit columns x rows scrolls in the overflow row, so every favorite stays reachable.
    // Dynamic packs the favorites (no empty slots); each row is sized on its own and fills the width (5 + 2, not 4 + 3).
    val dockItems = remember(dockSlotItems, dockDynamic) { DockSlots.drawn(dockSlotItems).let { if (dockDynamic) it.filterNotNull() else it } }
    val dockGrid = if (dockDynamic) DockGrid.dynamic(dockItems.size, capacity) else DockGrid.of(dockItems.size, dockSlots, dockPerRow, dockRows)
    // Dynamic with pages on no longer grows past the dock's rows: the rest goes on further pages.
    val dockUsedRows = if (dockDynamic && dockPagesOn) minOf(dockGrid.usedRows, dockRows) else dockGrid.usedRows
    // An empty dock draws nothing, so its Auto size is what it would have: the columns a row has and its rows.
    val dockDrawnColumns = if (dockItems.isEmpty()) dockPerRow else dockGrid.columns
    val dockDrawnRows = if (dockItems.isEmpty()) dockRows else dockUsedRows
    LaunchedEffect(dockRowsMax, dockRows, dockPerRow, dockDrawnColumns, dockDrawnRows) {
        viewModel.reportDockRows(dockRowsMax, dockRows, dockPerRow, dockDrawnColumns, dockDrawnRows)
    }
    // While searching, the search apps bar takes the dock's place.
    val searchApps = rememberSearchAppsBar(viewModel, capacity)
    val showSearchApps = searching && searchApps.isNotEmpty()
    val dockHeight = when {
        searching -> if (showSearchApps) cardHeight(iconSize) else 0.dp
        dockItems.isNotEmpty() -> dockHeight(dockIconSize, dockSpec.labels, dockUsedRows)
        else -> 0.dp
    }

    // The dock's height while a drag is on, when its empty rows show too (#91).
    val dockFullRows = DockGrid.fullRows(dockDynamic, dockGrid.rows, dockUsedRows)
    val dockFullHeight = if (!searching && dockItems.isNotEmpty()) dockHeight(dockIconSize, dockSpec.labels, dockFullRows) else dockHeight

    // Minimal home mode: the history is out of sight until a swipe up (or Show history) or until the
    // search bar has the focus (also what brings the history up over the Free arrange home page).
    // Coming back to the launcher closes it again, in every mode.
    var historyRevealed by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    // Whether hiding the history animates: not when it is reset while the launcher is out of sight.
    var animateHistoryHide by remember { mutableStateOf(true) }
    LaunchedEffect(resetTick) {
        historyRevealed = false
        focusManager.clearFocus(force = true)
        // Back on screen, already reset: later hides animate again.
        animateHistoryHide = true
    }
    // The launcher stopped: onStop collapses the history and drops the focus right then (registered below), so
    // coming back shows Home already reset instead of the history animating away (#39). History mode's list starts at the bottom.
    DisposableEffect(stopResets) {
        stopResets?.register(this) {
            val reset = MinimalHome.onStop
            animateHistoryHide = reset.animateHide
            historyRevealed = reset.revealed
            searchFocused = reset.searchFocused
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            gridState.requestScrollToItem(0)
        }
        onDispose { stopResets?.unregister(this) }
    }

    // Back clears the search; with nothing typed it closes a revealed history (Minimal home mode).
    // Otherwise it does nothing (this is the home screen).
    BackHandler {
        historyRevealed = MinimalHome.revealedAfterBack(queryNotEmpty = query.isNotEmpty(), revealed = historyRevealed)
        if (query.isNotEmpty()) onQueryChange("")
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }

    // A new query, or coming back to the launcher, starts at the bottom next to the search pill.
    LaunchedEffect(query, resetTick) { gridState.scrollToItem(0) }

    val menuActions = rememberResultActions(viewModel, setOverlay = { overlay = it }, source = if (searching) MenuSource.Grid else MenuSource.History)

    // Home mode (Settings > Home mode). Free arrange: the home page replaces the history while
    // nothing is typed, and search results can be dragged onto it.
    val homeMode by viewModel.homeMode.collectAsState()
    val freeArrange = homeMode == HomeMode.Grid
    val homePages by viewModel.homePages.collectAsState()
    val homePageRequest by viewModel.homePageRequest.collectAsState()
    // Kept here, so the home page on screen stays put while the history or results cover it.
    val homePagerState = rememberPagerState(pageCount = { homePages.size.coerceAtLeast(1) })
    val homeKeys by viewModel.homeKeys.collectAsState()
    // Coming back to the launcher starts on the primary home page, like pressing Home on any launcher: page 0,
    // unless pages were added to its left (right-handed, #147), which moves it and marks it.
    LaunchedEffect(resetTick) {
        val landing = HomeLayout.landingPage(homeKeys).coerceIn(0, homePagerState.pageCount - 1)
        if (homePagerState.currentPage != landing) homePagerState.scrollToPage(landing)
    }
    val homeRemoval by viewModel.homeRemoval.collectAsState()
    val homeWidgets by viewModel.homeWidgets.collectAsState()
    val resizingWidget by viewModel.resizingWidget.collectAsState()
    // A drag in the dock is on (set by the dock), for Home to hold its size meanwhile (#91).
    val dockDragging = remember { mutableStateOf(false) }
    val homeDrag = sharedHomeDrag ?: remember(viewModel) {
        HomeDragSource(
            keyOf = { HomeLayout.canonicalKey(it.historyKey, viewModel.directory.value.links) },
            canStart = viewModel::canAddToHome,
        )
    }
    homeDrag.onAdd = viewModel::addToHome
    homeDrag.onToast = viewModel::toast
    // A drag that starts from the menu a long-press opened closes that menu (#92).
    homeDrag.onMenuInterrupted = { if (overlay is Overlay.Menu) overlay = null }
    // A Grid home item dragged down onto the dock: a move, like dock to Home (the Home cell empties).
    val homeToDock = remember(viewModel) { HomeToDockTarget() }
    homeToDock.onToast = viewModel::toast
    homeToDock.onPlace = { slots, byKey, incoming ->
        val links = viewModel.directory.value.links
        val items = slots.map { k -> k?.let { key -> byKey[key] ?: incoming.takeIf { it.key == key } } }
        viewModel.setFavoriteSlotsFromHome(items)
        viewModel.removeFromHomeKeepingSlot(incoming)
    }
    homeDrag.homeToDock = if (freeArrange) homeToDock else null
    // A favorite dragged out of the dock onto the Home grid (Grid home mode only).
    val dockToHome = remember(homeDrag, viewModel) {
        object : DockToHomeDrag {
            override fun moved(item: HomeItem, windowPoint: Offset) = homeDrag.dockDragMoved(item, windowPoint)
            override fun overHome(): Boolean = homeDrag.dockDragOverHome()
            override fun released(cancel: Boolean, overDock: Boolean): Boolean {
                val grid = viewModel.homeMode.value == HomeMode.Grid
                val place = DockToHome.drop(grid, homeDrag.dockDragOverHome(), overDock) == DockToHome.Drop.PLACE_ON_HOME
                val item = homeDrag.item.takeIf { homeDrag.fromDock }
                // Home holds one copy of each app (#90): an app already there moves to the drop cell, and the
                // item there takes its old cell. Said out loud, so the dock copy never seems to vanish.
                val wasOnHome = item != null && viewModel.isOnHome(item)
                val landed = homeDrag.dockDragEnded(cancel || !place)
                if (landed && item != null) {
                    viewModel.removeFavorite(item)
                    if (wasOnHome) viewModel.toast("${item.label} was already on Home, so it moved there")
                }
                return landed
            }
        }
    }
    // Dropped on the home page: back to it, so the new item is seen in its place.
    homeDrag.onDropped = {
        onQueryChange("")
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    // A search result on its way onto Home (not an item carried from one home page to another).
    val draggingIn = homeDrag.item != null && !homeDrag.fromHome
    // Free arrange: focusing the search bar brings the history up over the home page (typing shows results).
    // Same focus state as Minimal home mode above; Back and coming back to the launcher end it for both.
    // Grid (#150): the same slider as Minimal. A swipe up (or Show history) reveals the history too.
    val historyOverHome = freeArrange && !searching && (MinimalHome.historyShown(historyRevealed, searchFocused) || draggingIn)
    // The keyboard makes room for the home page while a result is dragged onto it.
    LaunchedEffect(draggingIn) {
        if (draggingIn) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    // The history over Grid home (#172): starting a drag swaps the slider that holds the history for the plain
    // list, which takes the card's gesture away with it. Such a drag is handed over to be carried onto Home, as
    // one from the drawer is (#92), so the box around the pages follows the finger from there.
    val carryHistoryToHome = historyOverHome && !draggingIn
    val actions = remember(menuActions, freeArrange, homeDrag, carryHistoryToHome) {
        if (!freeArrange) menuActions else ResultActions(
            cachedIcon = menuActions.cachedIcon,
            loadIcon = menuActions.loadIcon,
            cachedBadge = menuActions.cachedBadge,
            loadBadge = menuActions.loadBadge,
            onClick = menuActions.onClick,
            onLongClick = menuActions.onLongClick,
            homeDrag = homeDrag,
            onMenuInterrupted = { if (overlay is Overlay.Menu) overlay = null },
            carryToHome = carryHistoryToHome,
        )
    }
    val homeActions = remember(viewModel) {
        HomePageActions(
            onReorder = viewModel::setHomeOrder,
            onRemove = viewModel::removeFromHome,
            onLongClick = { overlay = Overlay.Menu(it, MenuSource.Home) },
            onCapacity = viewModel::reportHomeCapacity,
            onUndo = viewModel::undoHomeRemoval,
            onDismissRemoval = viewModel::dismissHomeRemoval,
            onDropIntoFolder = { item, folder -> (item as? AppItem)?.let { viewModel.addToFolder(folder.tag, it.app) } },
            onMergeIntoFolder = { dragged, onto, page, slot ->
                val a = dragged as? AppItem
                val b = onto as? AppItem
                if (a != null && b != null) viewModel.createFolderFromApps(a.app, b.app, page, slot)
            },
        )
    }
    val gridWidgetActions = remember(viewModel) { widgetActionsFor(viewModel, com.psyberition.arcessa.data.WidgetSurface.Grid) { overlay = it } }
    // A mode change or leaving Home ends resizing.
    LaunchedEffect(homeMode) { viewModel.endWidgetResize() }
    val homePagesActions = remember(viewModel) {
        HomePagesActions(
            onPageSettled = viewModel::reportHomePage,
            onAddPage = { viewModel.addHomePage() },
            onMoveToPage = { key, label, page -> viewModel.moveHomeItemToPage(key, label, page) },
            onPageMenu = { overlay = Overlay.HomePageMenu(it) },
            onRequestHandled = viewModel::homePageRequestHandled,
        )
    }
    val runDefaultSearch = rememberRunDefaultSearch(viewModel)
    val hasDefaultSearchApp = rememberDefaultSearchApp(viewModel) != null
    val dockActions = rememberResultActions(viewModel, setOverlay = { overlay = it }, source = MenuSource.Dock)
    dockActions.onMenuInterrupted = { if (overlay is Overlay.Menu) overlay = null }
    HomeOverlays(
        overlay = overlay,
        setOverlay = { overlay = it },
        vm = viewModel,
        dir = directory,
        onWallpaperGallery = onWallpaperGallery,
        onWallpaperSystem = onWallpaperSystem,
    )

    // #114: read the query as it is when the app is picked, not as a lambda captured it earlier.
    val liveQuery = rememberUpdatedState(query)
    fun runInSearchApp(app: SearchApp) {
        viewModel.runAppSearch(app, searchAppQuery(liveQuery.value))
        onQueryChange("")
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // What fits on the screen at this icon size, font size and column count, below the top inset and
        // above the search pill (and the dock when it is shown). The keyboard is left out on purpose, so
        // opening it never shortens the history.
        val config = LocalConfiguration.current
        val windowHeight = rememberStableHeight(maxHeight, config.screenWidthDp, config.screenHeightDp, config.fontScale)
        val safeTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val cardHeightDp = gridCardHeight(gridIconSize(iconSize, historyColumns), historyColumns, historySpec.labels)
        val fit = History.fitCount(
            availableDp = (windowHeight - safeTop - TopContentExtraPadding -
                searchAreaHeight(navBottom, searchBarHeight, dockSpace(true, dockHeight, CategoryDockGap))).value,
            cardDp = cardHeightDp.value,
            spacingDp = CardSpacing.value,
            columns = historyColumns,
        )
        // History always shows what fits on the screen.
        val historyItems = remember(history.items, fit) { history.items.take(fit.coerceAtLeast(1)) }
        val items = if (searching) searchResults else historyItems
        // History never holds more than fits, so only search results scroll.
        val scrollEnabled = searching

        // While a drag is on (in the dock, out of it onto Home, or from search onto Home), Home keeps the room for
        // the dock it had before pickup, so its cells never move or resize mid-drag (#91).
        val dragOn = dockDragging.value || homeDrag.item != null
        val heldDock = remember { arrayOfNulls<Dp>(2) }
        if (!dragOn) {
            heldDock[0] = dockHeight
            heldDock[1] = dockFullHeight
        }
        val homeDockHeight = DockGrid.heldWhileDragging(dockHeight, heldDock[0], dragOn)
        val homeDockFullHeight = DockGrid.heldWhileDragging(dockFullHeight, heldDock[1], dragOn)

        // The Grid home's page dots, in the strip between the dock and the search bar, while the Grid home shows (#149).
        val gridHomeShown = freeArrange && ((!(searching || historyOverHome)) || draggingIn)
        val homePageCount = homePages.size.coerceAtLeast(1)
        val homeDotsScope = rememberCoroutineScope()
        // The favorites dock's page dots (#182), in the same strip, reported by the dock.
        val dockPages = remember { CategoryDockDotsState() }
        val homeDotsShown = gridHomeShown && homePageCount > 1
        val dockDotsShown = !searching && dockPages.count > 1
        ListPageFrame(
            searchBarHeight = searchBarHeight,
            dockHeight = homeDockHeight,
            // The same gap under the dock as Settings keeps under its category dock, in every home mode, so
            // switching between History or Minimal and Settings doesn't move the dock or the page (#185).
            dockGap = CategoryDockGap,
            pageIndicator = if (homeDotsShown || dockDotsShown) ({
                val homeDots: @Composable (Boolean) -> Unit = { beside ->
                    HomePageDots(
                        count = homePageCount,
                        current = homePagerState.currentPage,
                        leftHanded = leftHanded,
                        onGo = { page -> homeDotsScope.launch { homePagerState.animateScrollToPage(page) } },
                        onMenu = homePagesActions.onPageMenu,
                        besideDockDots = beside,
                    )
                }
                if (homeDotsShown && dockDotsShown) {
                    // Both sets on the thumb's side, next to each other: the dock dots closest to the thumb corner,
                    // the Grid home dots beside them toward the middle (#182).
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = SearchBarSideMargin),
                        horizontalArrangement = Arrangement.spacedBy(
                            CardSpacing,
                            if (pageIndicatorOnLeft(leftHanded)) Alignment.Start else Alignment.End,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (dockDotsBeforeHomeDots(leftHanded)) {
                            CategoryDockDots(dockPages, besideHomeDots = true)
                            homeDots(true)
                        } else {
                            homeDots(true)
                            CategoryDockDots(dockPages, besideHomeDots = true)
                        }
                    }
                } else {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (homeDotsShown) homeDots(false)
                        // Like the Settings category dock's dots: on the thumb's side (#182).
                        if (dockDotsShown) CategoryDockDots(dockPages)
                    }
                }
            }) else null,
            dock = {
                if (searching) {
                    SearchAppsBar(
                        apps = searchApps,
                        iconSize = iconSize,
                        capacity = capacity,
                        actions = dockActions,
                        iconEpoch = iconEpoch,
                        onPick = ::runInSearchApp,
                        onLongPress = { overlay = Overlay.SearchAppMenu(it.packageName) },
                    )
                } else ProvideAreaSurface(SurfaceArea.Dock) { FavoritesDock(
                    slotItems = dockItems,
                    iconSize = dockIconSize,
                    slots = dockSlots,
                    labels = dockSpec.labels,
                    rows = if (dockDynamic) dockGrid.rows else dockRows,
                    perRow = if (dockDynamic) capacity else dockPerRow,
                    dynamic = dockDynamic,
                    homeToDock = if (freeArrange) homeToDock else null,
                    favoriteCapacity = viewModel.favoriteCapacity(),
                    pagesEnabled = dockPagesOn,
                    pageRows = dockRows,
                    onPages = { count, current -> dockPages.count = count; dockPages.current = current },
                    onDragActive = { dockDragging.value = it },
                    actions = dockActions,
                    iconEpoch = iconEpoch,
                    reorderEnabled = DockOrder.canReorder(dockSort),
                    onReorder = viewModel::setFavoriteSlots,
                    onDropIntoFolder = { app, folder -> if (app is AppItem && folder is FolderItem) viewModel.addToFolder(folder.tag, app.app) },
                    dockToHome = if (freeArrange) dockToHome else null,
                    onMoveToHome = if (freeArrange) viewModel::moveFavoriteToHome else null,
                    onReorderBlocked = {
                        viewModel.toast("The dock is sorted by ${dockSort.label.lowercase()}. Choose Custom in Settings to arrange it")
                    },
                ) }
            },
            bottomBar = {
ProvideAreaSurface(SurfaceArea.Search) {                 BottomBar(
                    query = query,
                    onQueryChange = onQueryChange,
                    hint = when {
                        contactsOn && shortcutsOn -> "Search everything"
                        contactsOn -> "Search apps and contacts"
                        shortcutsOn -> "Search apps and shortcuts"
                        else -> "Search apps"
                    },
                    buttonDescription = "App drawer (hold for Settings)",
                    onButton = onOpenDrawer,
                    onButtonLongClick = onOpenSettings,
                    idleIcon = { SplitDrawerSettingsIcon() },
                    onSearch = {
                        when (searchButtonTap(query, hasTopResult = items.isNotEmpty(), searchAppWhenEmpty = hasDefaultSearchApp)) {
                            SearchButtonTap.OpenTopResult -> items.firstOrNull()?.let(actions.onClick)
                            SearchButtonTap.DefaultSearchApp -> runDefaultSearch(searchAppQuery(liveQuery.value)) { onQueryChange("") }
                            SearchButtonTap.Nothing -> Unit
                        }
                    },
                    searchDescription = "Open top result or search in the default search app",
                    onFocusChange = { searchFocused = it },
                    removeTarget = freeArrange && homeDrag.trash.active,
                    removeOver = homeDrag.trash.over,
                    onButtonPlaced = { homeDrag.trash.bounds = it.boundsInWindow() },
                ) }
            },
        ) { frost, padding ->
            Box(Modifier.fillMaxSize()) {
                val selectedKey = (overlay as? Overlay.Menu)?.item?.key
                val freeArrangeHome: @Composable () -> Unit = {
                    FreeArrangePages(
                        pages = homePages,
                        actions = menuActions,
                        homeActions = homeActions,
                        pagesActions = homePagesActions,
                        request = homePageRequest,
                        pagerState = homePagerState,
                        dragSource = homeDrag,
                        iconSize = iconSize,
                        iconEpoch = iconEpoch,
                        leftHanded = leftHanded,
                        // Home keeps clear of the dock's full area, the empty rows it shows while a drag is on
                        // included, so the dock never covers a Home cell (#91).
                        contentPadding = if (homeDockFullHeight > homeDockHeight) {
                            PaddingValues(
                                top = padding.calculateTopPadding(),
                                bottom = padding.calculateBottomPadding() + (homeDockFullHeight - homeDockHeight),
                            )
                        } else {
                            padding
                        },
                        undo = homeRemoval?.let { HomeUndo(it.label, it.id) },
                        selectedKey = selectedKey,
                        modifier = frost.zIndex(if (homeDrag.homeItemDragging) 1f else 0f),
                        fixedColumns = GridSize.clamp(homeSpec.columns, smallestWidth),
                        fixedRows = homeSpec.rows,
                        labels = homeSpec.labels,
                        widgets = homeWidgets.filter { it.surface == com.psyberition.arcessa.data.WidgetSurface.Grid },
                        widgetActions = gridWidgetActions,
                        resizingWidget = resizingWidget,
                    )
                }
                val resultList: @Composable () -> Unit = {
ProvideAreaSurface(SurfaceArea.Search) {                     ResultList(
                        items = items,
                        actions = actions,
                        iconEpoch = iconEpoch,
                        iconSize = iconSize,
                        state = gridState,
                        // While a result is dragged onto the home page the list stays (it carries the
                        // gesture) but is not seen.
                        modifier = (if (draggingIn) Modifier.graphicsLayer { alpha = 0f } else Modifier).then(frost),
                        contentPadding = padding,
                        columns = listColumns,
                        labels = listSpec.labels,
                        userScrollEnabled = scrollEnabled,
                        selectedKey = selectedKey,
                    ) }
                }
                if (searching || historyOverHome) {
                    // Search results, or (Free arrange) the history while the search bar is focused or it was swiped up.
                    val overHome: @Composable () -> Unit = {
                        Box(Modifier.fillMaxSize()) {
                            resultList()
                            if (!searching && items.isEmpty() && history.ready) EmptyHistory(Modifier.align(Alignment.BottomCenter), padding)
                        }
                    }
                    if (freeArrange && !searching && !draggingIn) {
                        // Grid (#150): pulling down past the end of the history hides it again, as in Minimal.
                        MinimalHomePage(
                            shown = true,
                            onShow = {},
                            animate = animateHistoryHide,
                            onHide = {
                                historyRevealed = false
                                focusManager.clearFocus(force = true)
                                keyboard?.hide()
                            },
                            contentPadding = padding,
                            history = overHome,
                        )
                    } else {
                        overHome()
                    }
                    if (freeArrange && draggingIn) freeArrangeHome()
                } else {
                    HomePageHost(
                        mode = homeMode,
                        // History stays a pure feed: widgets live on the Grid home only. Press and hold the empty
                        // space around the history for the Home menu (Wallpaper, #145).
                        history = {
                            Box(Modifier.fillMaxSize().homeMenuOnEmptySpace { overlay = Overlay.HistoryHomeMenu }) {
                                resultList()
                                if (items.isEmpty() && history.ready) EmptyHistory(Modifier.align(Alignment.BottomCenter), padding)
                            }
                        },
                        freeArrange = {
                            MinimalHomePage(
                                shown = false,
                                onShow = {
                                    animateHistoryHide = true
                                    historyRevealed = true
                                },
                                onHide = {},
                                contentPadding = padding,
                                underlay = freeArrangeHome,
                            ) {}
                        },
                        minimal = { historyContent ->
                            MinimalHomePage(
                                shown = MinimalHome.historyShown(historyRevealed, searchFocused),
                                onShow = {
                                    animateHistoryHide = true
                                    historyRevealed = true
                                },
                                animate = animateHistoryHide,
                                onHide = {
                                    historyRevealed = false
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                },
                                contentPadding = padding,
                                onMenu = { overlay = Overlay.HistoryHomeMenu },
                                history = historyContent,
                            )
                        },
                    )
                }
                // A size change that moved things: what moved, with Undo.
                val sizeNotice by viewModel.sizeNotice.collectAsState()
                sizeNotice?.let { notice ->
                    SizeNoticeBar(
                        message = notice.message,
                        id = notice.id,
                        onUndo = viewModel::undoSizeChange,
                        onTimeout = { viewModel.dismissSizeNotice(notice.id) },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding() + 8.dp),
                    )
                }
            }
        }
    }
}

/** A quiet hint above the search pill while there is nothing in the history yet. */
@Composable
private fun EmptyHistory(modifier: Modifier, padding: PaddingValues) {
    Text(
        text = "Nothing launched yet.\nApps, contacts and shortcuts you open will show up here.",
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 32.dp, end = 32.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        color = Color.White.copy(alpha = 0.55f),
        style = MaterialTheme.typography.bodyMedium.copy(shadow = LabelShadow),
        textAlign = TextAlign.Center,
    )
}

/**
 * The app drawer: every visible app, alphabetical, bottom-up. The search only looks at those apps.
 * Hidden apps are left out. Their list is only reachable from Settings > Hidden apps.
 * The round button (and system Back) returns to the history page; holding it opens Settings.
 */
@Composable
fun AppDrawerScreen(
    viewModel: AppListViewModel,
    iconEpoch: Int,
    iconLarge: Boolean,
    searchBarHeight: Dp,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    /** Grid home: holding an app and moving it carries it onto Home, the way to add it there (#92). */
    homeDrag: HomeDragSource? = null,
) {
    val directory by viewModel.directory.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val gridState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    // Tag edit mode: tapping an app adds it to the tag (or takes it out) instead of opening it.
    val editingTag by viewModel.editingTag.collectAsState()
    val tagBook by viewModel.tagBook.collectAsState()
    val editing = editingTag != null
    val pickedKeys = remember(tagBook, editingTag) { editingTag?.let { tagBook.appsWith(it) }.orEmpty() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    // Drawer > Exclude favorites: dock favorites are left out (but never while picking apps for a tag).
    val drawerExcludeFavorites by viewModel.drawerExcludeFavorites.collectAsState()
    val favoriteKeys by viewModel.favoriteKeys.collectAsState()
    // A folder opened from Home or the dock (#143 review): the drawer, filtered to the folder's tag.
    val folderTag by viewModel.drawerFolderTag.collectAsState()
    val items = remember(directory, query, drawerExcludeFavorites, favoriteKeys, editing, folderTag) {
        val all = directory.appResults(query)
        val tag = folderTag
        val shown = if (tag == null) all else all.filter { it is AppItem && tag in it.app.tags }
        if (drawerExcludeFavorites && !editing && folderTag == null) shown.filter { it.key !in favoriteKeys.toSet() } else shown
    }
    val autoSingleColumn by viewModel.autoSingleColumn.collectAsState()
    val grid by viewModel.gridSettings.collectAsState()
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    val drawerSpec = grid[GridSurface.Drawer]
    val drawerColumns = ScreenSpecs.listColumns(GridSurface.Drawer, drawerSpec, autoSingleColumn, smallestWidth)

    val back = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        viewModel.closeFolder()
        onBack()
    }
    BackHandler(onBack = back)
    // Back leaves tag editing first (staying in the drawer).
    val doneEditing = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        viewModel.stopTagEdit()
    }
    BackHandler(enabled = editing, onBack = doneEditing)
    LaunchedEffect(query) { gridState.scrollToItem(0) }

    val baseActions = rememberResultActions(viewModel, setOverlay = { overlay = it }, source = MenuSource.Grid)
    val drawerHomeMode by viewModel.homeMode.collectAsState()
    val menuActions = if (homeDrag == null || drawerHomeMode != HomeMode.Grid) baseActions else remember(baseActions, homeDrag) {
        ResultActions(
            cachedIcon = baseActions.cachedIcon,
            loadIcon = baseActions.loadIcon,
            cachedBadge = baseActions.cachedBadge,
            loadBadge = baseActions.loadBadge,
            onClick = baseActions.onClick,
            onLongClick = baseActions.onLongClick,
            homeDrag = homeDrag,
            onMenuInterrupted = { if (overlay is Overlay.Menu) overlay = null },
            carryToHome = true,
        )
    }
    val actions = if (!editing) menuActions else remember(menuActions, viewModel) {
        ResultActions(
            cachedIcon = menuActions.cachedIcon,
            loadIcon = menuActions.loadIcon,
            cachedBadge = menuActions.cachedBadge,
            loadBadge = menuActions.loadBadge,
            onClick = { item ->
                if (item is AppItem) {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    viewModel.toggleInEditedTag(item.app)
                }
            },
            onLongClick = {},
        )
    }
    HomeOverlays(overlay = overlay, setOverlay = { overlay = it }, vm = viewModel, dir = directory)
    val runDefaultSearch = rememberRunDefaultSearch(viewModel)
    val hasDefaultSearchApp = rememberDefaultSearchApp(viewModel) != null
    // #114: the query as it is when a search app is picked or the search button is tapped.
    val liveDrawerQuery = rememberUpdatedState(query)
    // The search apps bar, in the same spot above the pill as History's dock.
    val iconSize = if (iconLarge) CardIconSizeLarge else CardIconSize
    val capacity = remember(iconLarge) { viewModel.favoriteRowCapacity() }
    val searchApps = rememberSearchAppsBar(viewModel, capacity)
    val showSearchApps = !editing && query.isNotBlank() && searchApps.isNotEmpty()

    ListPageFrame(
        searchBarHeight = searchBarHeight,
        dockHeight = when {
            editing -> TagBannerHeight
            showSearchApps -> cardHeight(iconSize)
            else -> 0.dp
        },
        dock = when {
            editing -> ({ TagEditBanner(editingTag.orEmpty(), pickedKeys.size, onDone = doneEditing) })
            showSearchApps -> ({
                SearchAppsBar(
                    apps = searchApps,
                    iconSize = iconSize,
                    capacity = capacity,
                    actions = actions,
                    iconEpoch = iconEpoch,
                    onPick = { app ->
                        viewModel.runAppSearch(app, searchAppQuery(liveDrawerQuery.value))
                        query = ""
                    },
                    onLongPress = { overlay = Overlay.SearchAppMenu(it.packageName) },
                )
            })
            else -> null
        },
        bottomBar = {
            BottomBar(
                query = query,
                onQueryChange = { query = it },
                hint = folderTag?.let { "Search " + it } ?: "Search apps",
                buttonDescription = if (editing) "Done editing tag" else if (folderTag != null) "Back from " + folderTag else "Back (hold for Settings)",
                onButton = if (editing) doneEditing else back,
                onButtonLongClick = if (editing) null else onOpenSettings,
                idleIcon = { RoundButtonGlyph(if (editing) R.drawable.ic_check else R.drawable.ic_back) },
                onSearch = {
                    if (editing) return@BottomBar
                    when (searchButtonTap(query, hasTopResult = items.isNotEmpty(), searchAppWhenEmpty = hasDefaultSearchApp)) {
                        SearchButtonTap.OpenTopResult -> items.firstOrNull()?.let(actions.onClick)
                        SearchButtonTap.DefaultSearchApp -> runDefaultSearch(searchAppQuery(liveDrawerQuery.value)) { query = "" }
                        SearchButtonTap.Nothing -> Unit
                    }
                },
                searchDescription = "Open top app or search in the default search app",
            )
        },
    ) { frost, padding ->
        ResultList(
            items = items,
            actions = actions,
            iconEpoch = iconEpoch,
            iconSize = iconSize,
            state = gridState,
            modifier = frost,
            contentPadding = padding,
            columns = drawerColumns,
            labels = drawerSpec.labels,
            selectedKey = (overlay as? Overlay.Menu)?.item?.key,
            selectedKeys = if (editing) pickedKeys else emptySet(),
            arriveOnOpen = true,
        )
    }
}

/**
 * Hidden apps only. They can be opened from here, and a long-press unhides one or changes whether
 * it is kept in history. Typing in the search bar searches the visible apps instead, like the
 * tagging UI's search, and tapping a result hides it (#125).
 */
@Composable
fun HiddenAppsScreen(
    viewModel: AppListViewModel,
    iconEpoch: Int,
    iconLarge: Boolean,
    searchBarHeight: Dp,
    lock: HiddenLockActions,
    onBack: () -> Unit,
) {
    val directory by viewModel.directory.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    // The lock picker and what it leads to. The page is already unlocked while it is open.
    var lockDialog by remember { mutableStateOf<HiddenLockDialog?>(null) }
    var confirmUnhideAll by remember { mutableStateOf(false) }
    val gridState = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    // Blank: the hidden apps. Typing: a normal search over the visible apps, which are hide targets.
    val searching = query.isNotBlank()
    val items = remember(directory, query) { if (query.isBlank()) directory.hiddenResults(query) else directory.appResults(query) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val autoSingleColumn by viewModel.autoSingleColumn.collectAsState()
    val grid by viewModel.gridSettings.collectAsState()
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    // Hidden apps has no grid size of its own: it draws with the app drawer's, and while searching
    // within it, with the search results'. Its name tags stay its own.
    val hiddenSurface = ScreenSpecs.hiddenAppsGridSurface(searching = query.isNotBlank())
    val drawerSpec = grid[hiddenSurface]
    val drawerColumns = ScreenSpecs.listColumns(hiddenSurface, drawerSpec, autoSingleColumn, smallestWidth)
    val hiddenLabels = grid[GridSurface.HiddenApps].labels
    val iconSize = if (iconLarge) CardIconSizeLarge else CardIconSize

    val back = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        onBack()
    }
    BackHandler(onBack = back)
    LaunchedEffect(query) { gridState.scrollToItem(0) }

    val baseActions = rememberResultActions(viewModel, setOverlay = { overlay = it }, source = MenuSource.Grid)
    // While searching, a tap (or long-press) hides the app instead of opening it or its menu.
    val actions = if (!searching) baseActions else remember(baseActions, viewModel, context) {
        val hide: (HomeItem) -> Unit = { item ->
            if (item is AppItem) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.hideApp(item.app)
                Toast.makeText(context, "Hid " + item.label, Toast.LENGTH_SHORT).show()
            }
        }
        ResultActions(
            cachedIcon = baseActions.cachedIcon,
            loadIcon = baseActions.loadIcon,
            cachedBadge = baseActions.cachedBadge,
            loadBadge = baseActions.loadBadge,
            onClick = hide,
            onLongClick = hide,
        )
    }
    HomeOverlays(overlay = overlay, setOverlay = { overlay = it }, vm = viewModel, dir = directory)

    when (lockDialog) {
        HiddenLockDialog.Picker -> LockPickerDialog(
            current = lock.mode,
            deviceSecure = lock.deviceSecure,
            onDismiss = { lockDialog = null },
            onPick = { target ->
                val plan = HiddenAppsLock.plan(lock.mode, target, lock.deviceSecure)
                lockDialog = null
                val apply = {
                    when {
                        plan.askNewPin -> lockDialog = HiddenLockDialog.NewPin
                        target == HiddenLockMode.Device -> lock.setDevice()
                        else -> lock.setNone()
                    }
                }
                when (plan.step) {
                    LockStep.NoChange -> Unit
                    LockStep.SetUpDeviceLock -> lock.setUpDeviceLock()
                    LockStep.Apply -> apply()
                    LockStep.VerifyThenApply -> lock.verifyCurrent("Confirm it's you to change the lock") { ok -> if (ok) apply() }
                }
            },
        )
        HiddenLockDialog.NewPin -> NewPinDialog(
            changing = lock.mode == HiddenLockMode.Pin,
            onSave = lock.setPin,
            onDismiss = { lockDialog = null },
        )
        null -> Unit
    }
    if (confirmUnhideAll) {
        UnhideAllDialog(
            count = directory.hiddenCount,
            lockSet = lock.mode != HiddenLockMode.None,
            onConfirm = {
                confirmUnhideAll = false
                // Unhide all removes the lock too, so a lock that is set is asked for first.
                if (lock.needsLockForUnhideAll) {
                    lock.verifyCurrent("Confirm it's you to unhide all apps") { ok -> if (ok) lock.unhideAll() }
                } else {
                    lock.unhideAll()
                }
            },
            onDismiss = { confirmUnhideAll = false },
        )
    }

    ListPageFrame(
        searchBarHeight = searchBarHeight,
        // While searching, a banner above the search bar says the results are apps a tap hides.
        dockHeight = if (searching) HideSearchBannerHeight else 0.dp,
        dock = if (!searching) null else ({ HideSearchBanner() }),
        bottomBar = {
            BottomBar(
                query = query,
                onQueryChange = { query = it },
                hint = "Search apps to hide",
                buttonDescription = "Back",
                onButton = back,
                idleIcon = { RoundButtonGlyph(R.drawable.ic_back) },
                onSearch = { items.firstOrNull()?.let(actions.onClick) },
                searchDescription = "Hide top app",
            )
        },
    ) { frost, padding ->
        Box(Modifier.fillMaxSize()) {
            ResultList(
                items = items,
                actions = actions,
                iconEpoch = iconEpoch,
                iconSize = iconSize,
                state = gridState,
                modifier = frost,
                contentPadding = padding,
                columns = drawerColumns,
            labels = hiddenLabels,
                selectedKey = (overlay as? Overlay.Menu)?.item?.key,
                arriveOnOpen = true,
            )
            // The lock and Unhide all: round buttons in the top corner on the side away from the thumb,
            // the lock in the outer corner. Unhide all is only there while something is hidden.
            val leftHanded = LocalHandedness.current == Handedness.Left
            Row(
                modifier = Modifier
                    .align(if (leftHanded) Alignment.TopStart else Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val lockButton = @Composable {
                    RoundIconButton(
                        iconRes = if (lock.mode == HiddenLockMode.None) R.drawable.ic_lock_open else R.drawable.ic_lock,
                        description = "Hidden apps lock",
                        onClick = { lockDialog = HiddenLockDialog.Picker },
                    )
                }
                val unhideButton = @Composable {
                    if (directory.hiddenCount > 0) {
                        RoundIconButton(
                            iconRes = R.drawable.ic_visibility,
                            description = "Unhide all apps",
                            onClick = { confirmUnhideAll = true },
                        )
                    }
                }
                if (leftHanded) {
                    lockButton()
                    unhideButton()
                } else {
                    unhideButton()
                    lockButton()
                }
            }
            if (items.isEmpty()) {
                Text(
                    text = if (query.isBlank()) {
                        "No hidden apps.\nSearch above to find an app and tap it to hide it."
                    } else {
                        "No apps to hide match."
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 32.dp, end = 32.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = LabelShadow),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private val HideSearchBannerHeight = 44.dp

/** The bar above the hidden drawer's search bar while typing (#125): the results are apps a tap hides. */
@Composable
private fun HideSearchBanner() {
    val surface = LocalSurface.current
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SearchBarSideMargin)
            .height(HideSearchBannerHeight)
            .clip(shape)
            .background(surface.control)
            .border(2.dp, rememberAccentColor(), shape)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Tap an app to hide it",
            color = surface.content,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Taps and long-presses of result cards, shared by the history page and the drawer. */
@Composable
private fun rememberResultActions(
    vm: AppListViewModel,
    setOverlay: (Overlay?) -> Unit,
    source: MenuSource,
): ResultActions {
    val currentSetOverlay by androidx.compose.runtime.rememberUpdatedState(setOverlay)
    return remember(vm, source) {
        ResultActions(
            cachedIcon = vm::cachedIcon,
            loadIcon = vm::loadIcon,
            cachedBadge = vm::cachedBadge,
            loadBadge = vm::loadBadge,
            onClick = { item ->
                when (item) {
                    is AppItem -> vm.launch(item.app)
                    is ShortcutItem -> vm.launchShortcut(item.shortcut)
                    is DeviceSettingItem -> vm.launchDeviceSetting(item.setting)
                    is CustomLinkItem -> vm.launchCustomLink(item.link)
                    is ContactItem -> currentSetOverlay(Overlay.Card(item.contact.key))
                    is FolderItem -> vm.openFolder(item.tag)
                }
            },
            // A settings page has no menu: it can't be favorited, linked or put in history.
            // A settings page has no menu of its own; with the free-arranged home page on it gets one for Add to Home.
            onLongClick = {
                if ((it !is DeviceSettingItem && it !is CustomLinkItem) || source == MenuSource.Home || vm.homeMode.value == HomeMode.Grid) {
                    currentSetOverlay(Overlay.Menu(it, source))
                }
            },
        )
    }
}

/**
 * The tallest [current] seen for this screen configuration. The window can shrink while the keyboard is up
 * (adjustResize), and the history must not shorten then; a new window size or font size starts over.
 */
@Composable
private fun rememberStableHeight(current: Dp, vararg configKeys: Any): Dp {
    val best = remember(*configKeys) { FloatArray(1) }
    if (current.value > best[0]) best[0] = current.value
    return best[0].dp
}

/** The dialogs the hidden-apps page can show for its lock. */
private enum class HiddenLockDialog { Picker, NewPin }
