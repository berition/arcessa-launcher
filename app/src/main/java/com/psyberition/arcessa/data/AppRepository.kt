package com.psyberition.arcessa.data

import android.content.Context
import android.os.Build
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.UserHandle
import android.util.LruCache
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Data layer for the list of launchable apps. Uses [LauncherApps], which reports
 * activities across all of the user's profiles and delivers package-change callbacks.
 * All loading happens on [Dispatchers.IO].
 */
class AppRepository(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val launcherApps = appContext.getSystemService(LauncherApps::class.java)
    private val densityDpi = appContext.resources.displayMetrics.densityDpi
    private val density = appContext.resources.displayMetrics.density
    private val shaper = IconShaper(appContext.resources)

    /** Installed apps as the system names them (Arcessa itself left out). */
    private val rawApps = MutableStateFlow<List<AppEntry>>(emptyList())

    private val prefs = appContext.getSharedPreferences("arcessa", Context.MODE_PRIVATE)

    /** Custom app names by [AppEntry.key]; one preference per app, in their own file. */
    private val namePrefs = appContext.getSharedPreferences("arcessa_app_names", Context.MODE_PRIVATE)
    private val customNames = MutableStateFlow(
        run {
            migrateLinkLabelsCleared()
            namePrefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
        },
    )

    /**
     * One-time (#106): shortcuts and custom links can't be renamed any more, so their saved custom labels
     * are removed and they show their original names. App and contact renames are untouched.
     */
    private fun migrateLinkLabelsCleared() {
        if (prefs.getBoolean(PREF_LINK_LABELS_CLEARED_MIGRATED, false)) return
        val stale = namePrefs.all.keys.filter { LinkLabels.isLinkLabel(it) }
        if (stale.isNotEmpty()) namePrefs.edit().apply { stale.forEach { remove(it) } }.apply()
        prefs.edit().putBoolean(PREF_LINK_LABELS_CLEARED_MIGRATED, true).apply()
    }

    /** The user's tags: each app's own, and the tags that exist on their own. */
    val tags = TagRepository(
        PrefsTagStorage(appContext.getSharedPreferences("arcessa_app_tags", Context.MODE_PRIVATE)),
        PrefsTagStorage(appContext.getSharedPreferences("arcessa_tag_names", Context.MODE_PRIVATE)),
    )

    /** Every custom name, by [AppEntry.key] for apps and by link key for contacts, shortcuts and custom links (#65). */
    val customNamesFlow: StateFlow<Map<String, String>> = customNames.asStateFlow()

    /** The apps with custom names and tags applied, sorted by the name shown. */
    val apps: StateFlow<List<AppEntry>> = combine(rawApps, customNames, tags.book) { raw, names, book ->
        raw.withCustomizations(names, book.byApp)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Whether this is a new install's first launch: read before anything is written (see [HomeModeMigration]). */
    private val newInstall: Boolean = run {
        val info = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0) }.getOrNull()
        // A start right after a factory reset is a new install too, even on a package that was updated (#200).
        FactoryReset.consumeFreshStart(File(appContext.applicationInfo.dataDir)) ||
            (info != null && HomeModeMigration.isNewInstall(prefs.all.isEmpty(), info.firstInstallTime, info.lastUpdateTime))
    }

    /** Selected icon pack package, or null for system icons. */
    private val _iconPack = MutableStateFlow(prefs.getString(PREF_ICON_PACK, null))
    val iconPack: StateFlow<String?> = _iconPack.asStateFlow()

    /** Icon size, shape, force-shape and colored-cards options. */
    private val _iconStyle = MutableStateFlow(loadIconStyle())
    val iconStyle: StateFlow<IconStyle> = _iconStyle.asStateFlow()

    /** "Force portrait": on by default, locks the launcher to portrait. */
    private val _forcePortrait = MutableStateFlow(prefs.getBoolean(PREF_FORCE_PORTRAIT, true))
    val forcePortrait: StateFlow<Boolean> = _forcePortrait.asStateFlow()

    fun setForcePortrait(on: Boolean) {
        _forcePortrait.value = on
        prefs.edit().putBoolean(PREF_FORCE_PORTRAIT, on).apply()
    }

    /**
     * The screen-size default of the card lists' columns (Auto under Settings, on its own grid size card): one
     * column when smallest width / font scale is below 400, two otherwise (see [SingleColumn]).
     */
    private val _autoSingleColumn = MutableStateFlow(resolveAutoSingleColumn())
    val autoSingleColumn: StateFlow<Boolean> = _autoSingleColumn.asStateFlow()

    private fun resolveAutoSingleColumn(): Boolean =
        appContext.resources.configuration.let {
            SingleColumn.resolve(null, it.smallestScreenWidthDp, it.fontScale)
        }

    /**
     * Re-applies the screen-size and font-size default after a configuration change (for example the
     * system display or font size). Surfaces with a chosen number of columns are not affected.
     */
    fun refreshSingleColumnDefault() {
        _autoSingleColumn.value = resolveAutoSingleColumn()
    }

    /**
     * Grid size and name tags for each surface (Settings, on its own grid size card). The first launch after the
     * update turns the old "Single column" choice (only written when the user flipped it, so a
     * missing key means never set) into the matching grid sizes, so no layout changes.
     */
    private val gridStore = GridSettingsStore(PrefsGridStore(prefs), existingInstall = !newInstall)
    private val _gridSettings = MutableStateFlow(
        gridStore.load(
            SingleColumn.storedChoice(prefs.contains(PREF_SINGLE_COLUMN), prefs.getBoolean(PREF_SINGLE_COLUMN, false)),
        ),
    )
    val gridSettings: StateFlow<GridSettings> = _gridSettings.asStateFlow()

    fun setGridSpec(surface: GridSurface, spec: GridSpec) {
        _gridSettings.update { it.with(surface, spec.copy(labels = it[surface].labels)) }
        gridStore.save(surface, spec)
    }

    /** A screen's Name tags: true or false, or null for Auto (follow Cards). */
    fun setNameTags(surface: GridSurface, choice: Boolean?) {
        _gridSettings.update { it.withLabelChoice(surface, choice) }
        gridStore.saveLabels(surface, choice)
    }

    /** The Cards Name tags row: the app-wide default. */
    fun setCardsNameTags(on: Boolean) {
        _gridSettings.update { it.withCardsLabels(on) }
        gridStore.saveCardsLabels(on)
    }

    /**
     * "Rows" of the dock (Settings > Dock): how many rows the user chose, [DockRows.DEFAULT]
     * (one, the dock as it always was) until changed. The screen may allow fewer right now (see
     * [DockRows.maxRows]); the choice is kept as made, so it comes back on a taller screen.
     */
    private val _dockRows = MutableStateFlow(prefs.getInt(DockRows.PREF, DockRows.DEFAULT).coerceIn(1, DockRows.MAX))
    val dockRows: StateFlow<Int> = _dockRows.asStateFlow()

    /** Whether the dock's rows are on Auto (Settings > Dock > Grid size); the chosen rows above are kept as they were. */
    private val _dockRowsAuto = MutableStateFlow(prefs.getBoolean(DockRows.PREF_AUTO, false))
    val dockRowsAuto: StateFlow<Boolean> = _dockRowsAuto.asStateFlow()

    fun setDockRowsAuto(auto: Boolean) {
        _dockRowsAuto.value = auto
        prefs.edit().putBoolean(DockRows.PREF_AUTO, auto).apply()
    }

    fun setDockRows(rows: Int) {
        val value = rows.coerceIn(1, DockRows.MAX)
        _dockRows.value = value
        prefs.edit().putInt(DockRows.PREF, value).apply()
    }


    /** "Left-handed": off by default, so the layout leans right; on mirrors it to the left. */
    private val _leftHanded = MutableStateFlow(prefs.getBoolean(PREF_LEFT_HANDED, false))
    val leftHanded: StateFlow<Boolean> = _leftHanded.asStateFlow()

    fun setLeftHanded(on: Boolean) {
        _leftHanded.value = on
        prefs.edit().putBoolean(PREF_LEFT_HANDED, on).apply()
    }

    /**
     * "Home mode": what the area above the dock shows while nothing is typed. The first launch after the
     * update saves the mode each user has (History when never chosen), and a new install starts in Grid
     * with a grid size for its screen and a seeded first page (see [HomeModeMigration]).
     */
    private val _homeMode = MutableStateFlow(migrateHomeMode())

    private fun migrateHomeMode(): HomeMode {
        val plan = HomeModeMigration.plan(
            migrated = prefs.getBoolean(HomeModeMigration.PREF_MIGRATED, false),
            savedId = prefs.getString(PREF_HOME_MODE, null),
            newInstall = newInstall,
        )
        if (plan.firstRun) {
            val spec = GridSize.firstRunHome(appContext.resources.configuration.smallestScreenWidthDp)
            setGridSpec(GridSurface.Home, spec)
        }
        if (!prefs.getBoolean(HomeModeMigration.PREF_MIGRATED, false)) {
            prefs.edit().apply {
                plan.write?.let { putString(PREF_HOME_MODE, it.id) }
                if (plan.firstRun) putBoolean(HomeModeMigration.PREF_SEED_PENDING, true)
                putBoolean(HomeModeMigration.PREF_MIGRATED, true)
            }.apply()
        }
        // Home is always the Grid home now (#200): a saved History or Minimal mode only decides the
        // "Show history on open" toggle (see [migrateShowHistoryOnOpen]).
        return HomeMode.Grid
    }

    /**
     * "Show history on open" (#200). Decided once, after the home mode migration has saved the mode each
     * install has, from that mode: History on, Grid and Minimal off, a new install off.
     */
    private val _showHistoryOnOpen = MutableStateFlow(migrateShowHistoryOnOpen())

    private fun migrateShowHistoryOnOpen(): Boolean {
        if (!prefs.contains(ShowHistoryOnOpen.PREF)) {
            val on = ShowHistoryOnOpen.fromLegacy(prefs.getString(PREF_HOME_MODE, null), newInstall)
            prefs.edit().putBoolean(ShowHistoryOnOpen.PREF, on).apply()
        }
        return prefs.getBoolean(ShowHistoryOnOpen.PREF, ShowHistoryOnOpen.DEFAULT)
    }

    val showHistoryOnOpen: StateFlow<Boolean> = _showHistoryOnOpen.asStateFlow()

    fun setShowHistoryOnOpen(on: Boolean) {
        _showHistoryOnOpen.value = on
        prefs.edit().putBoolean(ShowHistoryOnOpen.PREF, on).apply()
    }

    /** Whether a new install's first Grid page still has to be seeded. */
    fun homeSeedPending(): Boolean = prefs.getBoolean(HomeModeMigration.PREF_SEED_PENDING, false)

    /** The first Grid page was seeded (or there was nothing to seed it with that time). */
    fun homeSeedDone() = prefs.edit().remove(HomeModeMigration.PREF_SEED_PENDING).apply()
    val homeMode: StateFlow<HomeMode> = _homeMode.asStateFlow()

    fun setHomeMode(mode: HomeMode) {
        _homeMode.value = mode
        prefs.edit().putString(PREF_HOME_MODE, mode.id).apply()
    }

    /** "Dock order": how the dock's favorites are ordered. Custom (the user's own order) by default. */
    private val _dockSort = MutableStateFlow(DockSort.fromId(prefs.getString(PREF_DOCK_SORT, null)))
    val dockSort: StateFlow<DockSort> = _dockSort.asStateFlow()

    fun setDockSort(mode: DockSort) {
        _dockSort.value = mode
        prefs.edit().putString(PREF_DOCK_SORT, mode.id).apply()
    }

    /** "Exclude favorites": on by default, so dock favorites are hidden from the History page. */
    private val _excludeFavorites = MutableStateFlow(loadExcludeFavorites())
    val excludeFavorites: StateFlow<Boolean> = _excludeFavorites.asStateFlow()

    fun setExcludeFavorites(on: Boolean) {
        _excludeFavorites.value = on
        prefs.edit().putBoolean(PREF_EXCLUDE_FAVORITES, on).apply()
    }

    /**
     * Reads "Exclude favorites". A 0.6.2 "Show favorites in history" value is carried over inverted
     * into the new key (and the old key removed), so History shows the same items as before.
     */
    private fun loadExcludeFavorites(): Boolean {
        val excludeSaved = if (prefs.contains(PREF_EXCLUDE_FAVORITES)) prefs.getBoolean(PREF_EXCLUDE_FAVORITES, true) else null
        val legacyShowSaved = if (prefs.contains(PREF_LEGACY_SHOW_FAVORITES_IN_HISTORY)) {
            prefs.getBoolean(PREF_LEGACY_SHOW_FAVORITES_IN_HISTORY, false)
        } else null
        val exclude = History.resolveExcludeFavorites(excludeSaved, legacyShowSaved)
        if (legacyShowSaved != null) {
            prefs.edit().putBoolean(PREF_EXCLUDE_FAVORITES, exclude).remove(PREF_LEGACY_SHOW_FAVORITES_IN_HISTORY).apply()
        }
        return exclude
    }

    /** The look of the search pill, Settings cards and dialogs. Until the user picks one, For you on Android 12+ and Dark below. */
    private val _surfaceStyle = MutableStateFlow(SurfaceStyle.resolve(prefs.getString(PREF_SURFACE_STYLE, null), Build.VERSION.SDK_INT))
    val surfaceStyle: StateFlow<SurfaceStyle> = _surfaceStyle.asStateFlow()

    fun setSurfaceStyle(style: SurfaceStyle) {
        _surfaceStyle.value = style
        prefs.edit().putString(PREF_SURFACE_STYLE, style.name).apply()
    }

    /**
     * "Border": an outline on surfaces and cards, independent of the surface style. Off by default. The first
     * load writes the result of the one-time migration (see [SurfaceStyle.migrateBorder]), so it never runs again.
     */
    private fun loadSurfaceBorder(): Boolean {
        val saved = if (prefs.contains(SurfaceStyle.PREF_BORDER)) prefs.getBoolean(SurfaceStyle.PREF_BORDER, false) else null
        val border = SurfaceStyle.migrateBorder(saved, prefs.getString(PREF_SURFACE_STYLE, null))
        if (saved == null) prefs.edit().putBoolean(SurfaceStyle.PREF_BORDER, border).apply()
        return border
    }
    private val _surfaceBorder = MutableStateFlow(loadSurfaceBorder())
    val surfaceBorder: StateFlow<Boolean> = _surfaceBorder.asStateFlow()

    fun setSurfaceBorder(on: Boolean) {
        _surfaceBorder.value = on
        prefs.edit().putBoolean(SurfaceStyle.PREF_BORDER, on).apply()
    }

    /** General's Custom colour (ARGB). */
    private val _surfaceCustomColor = MutableStateFlow(prefs.getInt(SurfaceStyle.PREF_CUSTOM_COLOR, SurfaceStyle.DEFAULT_CUSTOM_COLOR))
    val surfaceCustomColor: StateFlow<Int> = _surfaceCustomColor.asStateFlow()

    fun setSurfaceCustomColor(color: Int) {
        val opaque = color or (0xFF shl 24)
        _surfaceCustomColor.value = opaque
        prefs.edit().putInt(SurfaceStyle.PREF_CUSTOM_COLOR, opaque).apply()
    }

    /** Each area's own Surface style, Custom colour and Border (1.6); Cards' style lives in the icon style (Card background). */
    private val _areaSurfaces = MutableStateFlow(
        SurfaceArea.entries.associateWith { area ->
            AreaSurface(
                style = if (area == SurfaceArea.Cards) AreaStyle.Auto else SurfaceAreas.parse(prefs.getString(area.styleKey, null), area),
                customColor = if (area == SurfaceArea.Cards) CardBackground.DEFAULT_CUSTOM_COLOR else prefs.getInt(area.customColorKey, SurfaceStyle.DEFAULT_CUSTOM_COLOR),
                border = SurfaceArea.parseBorder(prefs.all[area.borderKey]),
            )
        },
    )
    val areaSurfaces: StateFlow<Map<SurfaceArea, AreaSurface>> = _areaSurfaces.asStateFlow()

    /** Saves [area]'s Surface style (not Cards, which is [setCardBackground]). */
    fun setAreaStyle(area: SurfaceArea, style: AreaStyle) {
        if (area == SurfaceArea.Cards) return
        _areaSurfaces.update { it + (area to (it[area] ?: AreaSurface()).copy(style = style)) }
        prefs.edit().apply { if (style == AreaStyle.Auto) remove(area.styleKey) else putString(area.styleKey, style.name) }.apply()
    }

    fun setAreaCustomColor(area: SurfaceArea, color: Int) {
        if (area == SurfaceArea.Cards) return setCustomCardColor(color)
        val opaque = color or (0xFF shl 24)
        _areaSurfaces.update { it + (area to (it[area] ?: AreaSurface()).copy(customColor = opaque)) }
        prefs.edit().putInt(area.customColorKey, opaque).apply()
    }

    /** Saves [area]'s Border: On, Off, or Auto (null, follows General's Border) (#101). */
    fun setAreaBorder(area: SurfaceArea, on: Boolean?) {
        _areaSurfaces.update { it + (area to (it[area] ?: AreaSurface()).copy(border = on)) }
        prefs.edit().apply { if (on == null) putString(area.borderKey, SurfaceArea.BORDER_AUTO) else putBoolean(area.borderKey, on) }.apply()
    }

    /** Dock > Grid size > Dynamic (#74): the dock's cards adapt their width to the number of favorites. Off by default. */
    private val _dockDynamic = MutableStateFlow(prefs.getBoolean(PREF_DOCK_DYNAMIC, false))
    val dockDynamic: StateFlow<Boolean> = _dockDynamic.asStateFlow()

    fun setDockDynamic(on: Boolean) {
        _dockDynamic.value = on
        prefs.edit().putBoolean(PREF_DOCK_DYNAMIC, on).apply()
    }

    /** Drawer > Exclude favorites (1.6): leaves dock favorites out of the app drawer. Off by default. */
    private val _drawerExcludeFavorites = MutableStateFlow(prefs.getBoolean(PREF_DRAWER_EXCLUDE_FAVORITES, false))
    val drawerExcludeFavorites: StateFlow<Boolean> = _drawerExcludeFavorites.asStateFlow()

    fun setDrawerExcludeFavorites(on: Boolean) {
        _drawerExcludeFavorites.value = on
        prefs.edit().putBoolean(PREF_DRAWER_EXCLUDE_FAVORITES, on).apply()
    }

    /** "Default search": key of the search app used when the magnifier finds no result (null = auto). */
    private val _defaultSearch = MutableStateFlow<String?>(prefs.getString(PREF_DEFAULT_SEARCH, null))
    val defaultSearch: StateFlow<String?> = _defaultSearch.asStateFlow()

    fun setDefaultSearch(key: String) {
        _defaultSearch.value = key
        prefs.edit().putString(PREF_DEFAULT_SEARCH, key).apply()
    }

    /**
     * Search apps the user shows (packages). Null until first setup, when the default roles
     * (default browser, default music app, Google app, YouTube, Play Store) are stored.
     */
    private val _enabledSearchApps = MutableStateFlow<Set<String>?>(
        if (prefs.contains(PREF_ENABLED_SEARCH_APPS)) prefs.getStringSet(PREF_ENABLED_SEARCH_APPS, emptySet())!!.toSet() else null,
    )
    val enabledSearchApps: StateFlow<Set<String>?> = _enabledSearchApps.asStateFlow()

    /** Stores the first-setup defaults once; later calls do nothing. */
    fun initEnabledSearchApps(defaults: Set<String>) {
        if (_enabledSearchApps.value != null) return
        saveEnabledSearchApps(defaults)
    }

    /** True once the one-time 0.7.3 default-music migration has run. */
    val searchMusicMigrationDone: Boolean get() = prefs.getBoolean(PREF_SEARCH_MUSIC_MIGRATION_073, false)

    /**
     * One-time 0.7.3 migration: turns the default music app [music] on in the stored enabled search
     * apps (nothing else changes), then marks the migration done. If first setup hasn't stored the
     * enabled set yet, nothing is written and the migration waits for a later scan.
     */
    fun migrateSearchMusicDefault(music: String?) {
        if (searchMusicMigrationDone) return
        val current = _enabledSearchApps.value ?: return
        // No music app found yet: leave it pending so a later scan can still turn one on.
        if (music == null) return
        val updated = SearchApps.withDefaultMusicEnabled(current, music) ?: return
        if (updated != current) saveEnabledSearchApps(updated)
        prefs.edit().putBoolean(PREF_SEARCH_MUSIC_MIGRATION_073, true).apply()
    }

    fun setSearchAppEnabled(packageName: String, enabled: Boolean) {
        val current = _enabledSearchApps.value ?: emptySet()
        saveEnabledSearchApps(if (enabled) current + packageName else current - packageName)
    }

    private fun saveEnabledSearchApps(set: Set<String>) {
        _enabledSearchApps.value = set
        prefs.edit().putStringSet(PREF_ENABLED_SEARCH_APPS, set).apply()
    }

    /** Bumped whenever icons must be re-read (pack changed or finished loading). */
    private val _iconEpoch = MutableStateFlow(0)
    val iconEpoch: StateFlow<Int> = _iconEpoch.asStateFlow()

    /** Everything an icon render depends on; replaced as a whole so stale renders can be spotted. */
    private class RenderConfig(
        val pack: IconPack?,
        val style: IconStyle,
        val sizePx: Int,
        /** Rendered icons for exactly this config, so swapping configs swaps the whole set at once. */
        val cache: LruCache<String, RenderedIcon> = LruCache(ICON_CACHE_SIZE),
    )

    @Volatile private var config = RenderConfig(null, _iconStyle.value, sizePxFor(_iconStyle.value))
    private var packJob: Job? = null

    private val iconCache: LruCache<String, RenderedIcon> get() = config.cache
    /** Completes once the saved icon pack is in place, so the first icons are not drawn with system icons. */
    private val initialPackReady = CompletableDeferred<Unit>()
    private val reloadMutex = Mutex()
    private var reloadJob: Job? = null
    private var started = false

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reload()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reloadAfterInstall()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reload()
        override fun onPackagesAvailable(
            packageNames: Array<out String>, user: UserHandle, replacing: Boolean,
        ) = if (replacing) reload() else reloadAfterInstall()
        override fun onPackagesUnavailable(
            packageNames: Array<out String>, user: UserHandle, replacing: Boolean,
        ) = reload()
    }

    /**
     * "Add new apps to history": on by default. Newly installed launchable apps are put at the front
     * of the history (see [NewApps]).
     */
    private val _addNewAppsToHistory = MutableStateFlow(prefs.getBoolean(PREF_ADD_NEW_APPS, true))
    val addNewAppsToHistory: StateFlow<Boolean> = _addNewAppsToHistory.asStateFlow()

    fun setAddNewAppsToHistory(on: Boolean) {
        _addNewAppsToHistory.value = on
        prefs.edit().putBoolean(PREF_ADD_NEW_APPS, on).apply()
    }

    private val _newInstalls = MutableSharedFlow<List<AppEntry>>(extraBufferCapacity = 16)

    /** Batches of newly installed launchable apps, oldest first, found when the app list reloads. */
    val newInstalls: SharedFlow<List<AppEntry>> = _newInstalls.asSharedFlow()

    /** Compares the loaded apps with the packages seen before, and reports the new ones. Runs under [reloadMutex]. */
    private fun detectNewInstalls(loaded: List<AppEntry>) {
        val seen = if (prefs.contains(PREF_SEEN_PACKAGES)) NewApps.decode(prefs.getString(PREF_SEEN_PACKAGES, null)) else null
        val current = loaded.map(NewApps::packageId).toSet()
        if (current.isNotEmpty() && (seen == null || current != seen)) {
            prefs.edit().putString(PREF_SEEN_PACKAGES, NewApps.encode(NewApps.nextSeen(seen, current))).apply()
        }
        if (!_addNewAppsToHistory.value) return
        val freshIds = NewApps.newPackageIds(seen, current).toSet()
        if (freshIds.isEmpty()) return
        // Oldest-looking first is not known, so use a stable order; each one is put at the front in turn.
        val fresh = loaded.filter { NewApps.packageId(it) in freshIds }
            .sortedWith(compareBy<AppEntry> { it.componentName.packageName }.thenBy { it.key })
        _newInstalls.tryEmit(fresh)
    }

    /** Starts watching for package changes and loads the list. */
    fun start() {
        if (started) return
        started = true
        launcherApps.registerCallback(callback)
        reload()
        applyIconPack(_iconPack.value, persist = false)
    }

    /** Selects an icon pack ([packageName] null = system icons), persists it and refreshes icons. */
    fun setIconPack(packageName: String?) = applyIconPack(packageName, persist = true)

    private fun applyIconPack(packageName: String?, persist: Boolean) {
        if (persist) prefs.edit().apply { if (packageName == null) remove(PREF_ICON_PACK) else putString(PREF_ICON_PACK, packageName) }.apply()
        _iconPack.value = packageName
        packJob?.cancel()
        packJob = scope.launch {
            val first = !initialPackReady.isCompleted
            try {
                val pack = if (packageName == null) null
                else withContext(Dispatchers.IO) { IconPacks.load(appContext, packageName, densityDpi) }
                val next = RenderConfig(pack, _iconStyle.value, sizePxFor(_iconStyle.value))
                // Draw the installed apps with the new pack before swapping, so the icons on screen stay
                // until the whole new set is ready instead of going blank and filling back in.
                if (!first) prerender(next)
                config = next
                _iconEpoch.value++
            } finally {
                initialPackReady.complete(Unit)
            }
        }
    }

    /** Fills [cfg]'s cache with the installed apps' icons. */
    private suspend fun prerender(cfg: RenderConfig) = withContext(Dispatchers.IO) {
        val gate = Semaphore(PRERENDER_PARALLELISM)
        coroutineScope {
            for (entry in rawApps.value) {
                launch {
                    gate.withPermit { renderApp(cfg, entry)?.let { cfg.cache.put(entry.key, it) } }
                }
            }
        }
    }

    fun setIconShape(shape: IconShape) = updateStyle { it.copy(shape = shape) }

    fun setForceShape(force: Boolean) = updateStyle { it.copy(force = force) }

    fun setCardBackground(mode: CardBackground) = updateStyle { it.copy(cardBackground = mode) }

    private val _customCardColor = MutableStateFlow(prefs.getInt(CardBackground.PREF_CUSTOM_COLOR, CardBackground.DEFAULT_CUSTOM_COLOR))

    /** The colour of every card when the card background is Custom. */
    val customCardColor: StateFlow<Int> = _customCardColor.asStateFlow()

    fun setCustomCardColor(color: Int) {
        val opaque = color or (0xFF shl 24)
        _customCardColor.value = opaque
        prefs.edit().putInt(CardBackground.PREF_CUSTOM_COLOR, opaque).apply()
    }

    /**
     * Reads the saved icon options. A saved "Full card" shape (0.3.1 to 0.6.0) becomes Colored cards
     * on with the System shape, and the new values are written back.
     */
    private fun loadIconStyle(): IconStyle {
        val savedShape = prefs.getString(PREF_ICON_SHAPE, null)
        val legacyFullCard = savedShape == LEGACY_FULL_CARD_SHAPE
        val style = IconStyle(
            // 1.6: Large icons is dropped; the 56dp size is the only icon size.
            large = true,
            shape = savedShape?.let { name -> IconShape.entries.firstOrNull { it.name == name } } ?: IconShape.System,
            force = prefs.getBoolean(PREF_ICON_FORCE, false),
            cardBackground = CardBackground.resolve(
                prefs.getString(CardBackground.PREF, null),
                prefs.getBoolean(PREF_COLORED_CARDS, false),
                legacyFullCard,
            ),
        )
        // Card background: write the migrated choice once, so later changes to the old toggle can't alter it.
        val migrateCardBackground = CardBackground.entries.none { it.name == prefs.getString(CardBackground.PREF, null) }
        if (legacyFullCard || migrateCardBackground) {
            prefs.edit()
                .apply {
                    if (legacyFullCard) putString(PREF_ICON_SHAPE, style.shape.name).putBoolean(PREF_COLORED_CARDS, true)
                    if (migrateCardBackground) putString(CardBackground.PREF, style.cardBackground.name)
                }
                .apply()
        }
        return style
    }

    private fun updateStyle(change: (IconStyle) -> IconStyle) {
        val style = change(_iconStyle.value)
        prefs.edit()
            .putBoolean(PREF_ICON_LARGE, style.large)
            .putString(PREF_ICON_SHAPE, style.shape.name)
            .putBoolean(PREF_ICON_FORCE, style.force)
            .putString(CardBackground.PREF, style.cardBackground.name)
            // Kept in step for older versions reading the former toggle.
            .putBoolean(PREF_COLORED_CARDS, style.coloredCards)
            .apply()
        _iconStyle.value = style
        config = RenderConfig(config.pack, style, sizePxFor(style))
        _iconEpoch.value++
    }

    private fun sizePxFor(style: IconStyle): Int =
        ((if (style.large) ICON_SIZE_LARGE_DP else ICON_SIZE_DP) * density).toInt()

    /** Re-queries the installed apps, re-reads the icon pack and redraws every icon. */
    fun reloadAll() {
        reload()
        applyIconPack(_iconPack.value, persist = false)
    }

    @Volatile private var lastIconPacks: List<IconPackInfo>? = null

    /** The pack list from the last lookup, to show at once while a fresh one is gathered. */
    fun cachedIconPacks(): List<IconPackInfo>? = lastIconPacks

    suspend fun installedIconPacks(): List<IconPackInfo> =
        withContext(Dispatchers.IO) { IconPacks.list(appContext).also { lastIconPacks = it } }

    fun stop() {
        if (!started) return
        started = false
        launcherApps.unregisterCallback(callback)
    }

    private var recheckJob: Job? = null

    /**
     * A package was just installed. The launcher activity is not always listed yet when the callback
     * arrives, so the list is reloaded now and again a moment later, which also catches the new app
     * for "Add new apps to history" without waiting for the next reload.
     */
    private fun reloadAfterInstall() {
        reload()
        recheckJob?.cancel()
        recheckJob = scope.launch {
            for (delayMs in INSTALL_RECHECK_DELAYS_MS) {
                delay(delayMs)
                reload()
            }
        }
    }

    fun reload() {
        reloadJob?.cancel()
        reloadJob = scope.launch {
            reloadMutex.withLock {
                val loaded = withContext(Dispatchers.IO) { loadApps() }
                // Icons may have changed with the package; reload them lazily.
                iconCache.evictAll()
                rawApps.value = loaded
                detectNewInstalls(loaded)
            }
        }
    }

    private fun loadApps(): List<AppEntry> =
        launcherApps.profiles
            .flatMap { user ->
                launcherApps.getActivityList(null, user)
                    // Arcessa never lists itself (drawer, history, search, links and the dock all start here).
                    .filter { it.componentName.packageName != appContext.packageName }
                    .map { info ->
                        AppEntry(
                            label = info.label?.toString().orEmpty(),
                            componentName = info.componentName,
                            user = user,
                        )
                    }
            }
            .sortedAlphabetically()
            .let { DemoMode.curateApps(it, appContext.packageManager) }

    /** Replaces the tags of [entry] with [tags] (cleaned; an empty list removes them). */
    fun setAppTags(entry: AppEntry, tagList: List<String>) {
        tags.setAppTags(entry.key, tagList)
    }

    /** Gives [entry] the custom name [typed], or goes back to its original name if that is blank or unchanged. */
    fun setAppName(entry: AppEntry, typed: String) {
        val name = cleanAppName(typed, entry.originalLabel)
        namePrefs.edit().apply { if (name == null) remove(entry.key) else putString(entry.key, name) }.apply()
        customNames.value = customNames.value.toMutableMap().also { if (name == null) it.remove(entry.key) else it[entry.key] = name }
    }

    /**
     * Gives the contact, shortcut or custom link [key] the custom name [typed], or goes back to its
     * default name [original] if that is blank or unchanged. Same store as app names.
     */
    fun setItemName(key: String, typed: String, original: String) {
        val name = cleanAppName(typed, original)
        namePrefs.edit().apply { if (name == null) remove(key) else putString(key, name) }.apply()
        customNames.value = customNames.value.toMutableMap().also { if (name == null) it.remove(key) else it[key] = name }
    }

    /** Returns the app icon (shaped per the icon style), loading it off the main thread and caching it. */
    suspend fun loadIcon(entry: AppEntry): RenderedIcon? {
        initialPackReady.await()
        iconCache.get(entry.key)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconCache.get(entry.key) ?: run {
                val cfg = config
                val icon = renderApp(cfg, entry)
                // Don't cache a result computed for a pack or style that has since been replaced.
                if (icon != null && cfg === config) cfg.cache.put(entry.key, icon)
                icon
            }
        }
    }

    private fun renderApp(cfg: RenderConfig, entry: AppEntry): RenderedIcon? {
        val drawable = cfg.pack?.drawableFor(
            entry.componentName.packageName, entry.componentName.className,
        ) ?: runCatching {
            launcherApps.getActivityList(entry.componentName.packageName, entry.user)
                .firstOrNull { it.componentName == entry.componentName }
                ?.getBadgedIcon(densityDpi)
        }.getOrNull()
        return drawable?.let {
            runCatching {
                shaper.render(it, cfg.sizePx, cfg.style, entry.componentName.packageName.hashCode())
            }.getOrNull()
        }
    }

    /** Cached icon if already loaded, for showing it immediately without a flash. */
    fun cachedIcon(entry: AppEntry): RenderedIcon? = iconCache.get(entry.key)

    fun cachedIconByKey(key: String): RenderedIcon? = iconCache.get(key)

    /** Forgets the cached picture of [key] and tells the lists to load it again (a contact's photo changed). */
    fun refreshIcon(key: String) {
        iconCache.remove(key)
        _iconEpoch.value++
    }

    /** Icon size in pixels at the current "Large icons" setting. */
    val iconSizePx: Int get() = config.sizePx

    /**
     * Renders a drawable that isn't an app icon (a shortcut's) with the icon style, cached under [key].
     * [drawable] runs on the IO dispatcher.
     */
    suspend fun loadShaped(key: String, seed: Int, drawable: () -> Drawable?): RenderedIcon? {
        iconCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconCache.get(key) ?: run {
                val cfg = config
                val icon = drawable()?.let {
                    runCatching { shaper.render(it, cfg.sizePx, cfg.style, seed) }.getOrNull()
                }
                if (icon != null && cfg === config) cfg.cache.put(key, icon)
                icon
            }
        }
    }

    /**
     * A contact's avatar (photo or initial) for the grid, history and dock. In "Colored cards" mode it
     * also carries the contact card fill: a pastel from the contact's own photo (Palette), or the
     * surface style when the contact has no photo. Cached under [key].
     */
    suspend fun loadContactIcon(key: String, contact: ContactEntry, photo: (ContactEntry) -> Bitmap?, avatar: (sizePx: Int) -> Bitmap): RenderedIcon? {
        iconCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconCache.get(key) ?: run {
                val cfg = config
                val icon = runCatching {
                    // Cut to the icon shape like an app icon; the random teardrop keeps one corner per contact.
                    val shaped = shaper.renderContact(avatar(cfg.sizePx), cfg.style, key.hashCode(), cfg.sizePx)
                    val fill = if (!cfg.style.coloredCards) null else contactCardFill(
                        photo(contact)?.let { own ->
                            val small = Bitmap.createScaledBitmap(own, 96, 96, true)
                            ContactCardColors.fromPhoto(small).also { if (small !== own) small.recycle() }
                        },
                    )
                    RenderedIcon(shaped, contactFill = fill)
                }.getOrNull()
                if (icon != null && cfg === config) cfg.cache.put(key, icon)
                icon
            }
        }
    }

    /**
     * A contact picture shown outside the grids (the contact card, the picture chooser), cut to the
     * current icon shape like the contact's grid icon. Keeps the picture's own size.
     */
    suspend fun shapeContactPicture(key: String, picture: Bitmap): Bitmap = withContext(Dispatchers.IO) {
        runCatching { shaper.renderContact(picture, config.style, key.hashCode()) }.getOrDefault(picture)
    }

    /** Caches an unshaped bitmap (contact photo, badge) under [key]. [bitmap] runs on the IO dispatcher. */
    suspend fun loadPlain(key: String, bitmap: (sizePx: Int) -> Bitmap?): RenderedIcon? {
        iconCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconCache.get(key) ?: run {
                val cfg = config
                val icon = runCatching { bitmap(cfg.sizePx) }.getOrNull()?.let { RenderedIcon(it) }
                if (icon != null && cfg === config) cfg.cache.put(key, icon)
                icon
            }
        }
    }

    /**
     * The icon for a search app (search apps bar and the Search apps dialogs), through the same
     * pipeline as the grid and the dock: the icon pack's entry for the app's launcher component, the
     * shape, Force shape, Large icons and Colored cards. Cached under [key].
     */
    suspend fun loadSearchAppIcon(key: String, packageName: String): RenderedIcon? {
        initialPackReady.await()
        iconCache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            iconCache.get(key) ?: run {
                val cfg = config
                val drawable = launcherIconDrawable(cfg.pack, packageName)
                val icon = drawable?.let {
                    runCatching { shaper.render(it, cfg.sizePx, cfg.style, packageName.hashCode()) }.getOrNull()
                }
                if (icon != null && cfg === config) cfg.cache.put(key, icon)
                icon
            }
        }
    }

    /**
     * The icon of [packageName]'s launcher activity (the one the app drawer shows), looked up in
     * [pack] by that component so the pack's appfilter entry matches; the system launcher icon
     * otherwise, and the package icon if the app has no launcher activity.
     */
    private fun launcherIconDrawable(pack: IconPack?, packageName: String): Drawable? {
        val me = android.os.Process.myUserHandle()
        val users = listOf(me) + runCatching { launcherApps.profiles.filter { it != me } }.getOrDefault(emptyList())
        val activities = users.flatMap { user ->
            runCatching { launcherApps.getActivityList(packageName, user) }.getOrDefault(emptyList())
        }
        if (pack != null) {
            val launchIntentClass = runCatching {
                appContext.packageManager.getLaunchIntentForPackage(packageName)?.component?.className
            }.getOrNull()
            val classes = SearchApps.iconLookupClasses(activities.map { it.componentName.className }, launchIntentClass)
            for (cls in classes) {
                pack.drawableFor(packageName, cls)?.let { return it }
            }
        }
        return activities.firstOrNull()?.let { info -> runCatching { info.getBadgedIcon(densityDpi) }.getOrNull() }
            ?: runCatching { appContext.packageManager.getApplicationIcon(packageName) }.getOrNull()
    }

    /** The plain launcher icon of the first activity of [packageName], e.g. as a corner badge. */
    fun packageIconDrawable(packageName: String, user: UserHandle): Drawable? = runCatching {
        launcherApps.getActivityList(packageName, user).firstOrNull()?.getBadgedIcon(densityDpi)
    }.getOrNull()

    fun openAppInfo(entry: AppEntry): Boolean =
        runCatching { launcherApps.startAppDetailsActivity(entry.componentName, entry.user, null, null) }.isSuccess

    /** Opens the system App info screen of [packageName]. */
    fun openPackageInfo(packageName: String): Boolean = runCatching {
        appContext.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)

    /**
     * Whether the system would let the user uninstall [entry]: not a system app (unless it has been
     * updated, when "uninstall" removes the update) and not Arcessa itself.
     */
    fun canUninstall(entry: AppEntry): Boolean = runCatching {
        val pkg = entry.componentName.packageName
        if (pkg == appContext.packageName) return false
        val flags = launcherApps.getApplicationInfo(pkg, 0, entry.user)?.flags ?: return false
        val system = flags and ApplicationInfo.FLAG_SYSTEM != 0
        val updatedSystem = flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
        !system || updatedSystem
    }.getOrDefault(false)

    /** Starts the system uninstall flow for [entry] (in its own profile). False if it couldn't start. */
    fun uninstall(entry: AppEntry): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.componentName.packageName, null))
            .putExtra(Intent.EXTRA_USER, entry.user)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        true
    }.getOrDefault(false)

    /** Starts the launcher activity of [packageName] (for custom links that only name an app). */
    fun launchPackage(packageName: String): Boolean = runCatching {
        val info = launcherApps.profiles.firstNotNullOfOrNull { user ->
            launcherApps.getActivityList(packageName, user).firstOrNull()?.let { it to user }
        } ?: return false
        launcherApps.startMainActivity(info.first.componentName, info.second, null, null)
        true
    }.getOrDefault(false)

    fun launch(entry: AppEntry) {
        runCatching {
            launcherApps.startMainActivity(entry.componentName, entry.user, null, null)
        }
    }

    /** [GridStore] over the launcher's SharedPreferences. */
    private class PrefsGridStore(private val prefs: android.content.SharedPreferences) : GridStore {
        override fun contains(key: String) = prefs.contains(key)
        override fun getInt(key: String) = prefs.getInt(key, 0)
        override fun getBoolean(key: String, default: Boolean) = prefs.getBoolean(key, default)
        override fun hasAny() = prefs.all.isNotEmpty()
        override fun edit(block: GridStoreEditor.() -> Unit) {
            val editor = prefs.edit()
            object : GridStoreEditor {
                override fun putInt(key: String, value: Int) { editor.putInt(key, value) }
                override fun putBoolean(key: String, value: Boolean) { editor.putBoolean(key, value) }
                override fun remove(key: String) { editor.remove(key) }
            }.block()
            editor.apply()
        }
    }

    internal companion object {
        /** Set once the saved shortcut and custom link labels were cleared (#106). */
        const val PREF_LINK_LABELS_CLEARED_MIGRATED = "link_labels_cleared_migrated"
        const val PREF_ICON_PACK = "icon_pack"
        const val ICON_CACHE_SIZE = 384
        const val PRERENDER_PARALLELISM = 4
        const val PREF_ICON_LARGE = "icon_large"
        const val PREF_ICON_SHAPE = "icon_shape"
        const val PREF_ICON_FORCE = "icon_force"
        const val PREF_COLORED_CARDS = "colored_cards"
        const val PREF_FORCE_PORTRAIT = "force_portrait"
        const val PREF_SINGLE_COLUMN = "single_column"
        const val PREF_LEFT_HANDED = "left_handed"
        const val PREF_DOCK_SORT = "dock_sort"
        const val PREF_HOME_MODE = "home_mode"
        const val PREF_EXCLUDE_FAVORITES = "exclude_favorites"
        const val PREF_LEGACY_SHOW_FAVORITES_IN_HISTORY = "show_favorites_in_history"
        const val PREF_SURFACE_STYLE = "surface_style"
        const val PREF_DRAWER_EXCLUDE_FAVORITES = "drawer_exclude_favorites"
        const val PREF_DOCK_DYNAMIC = "dock_dynamic"
        const val PREF_ADD_NEW_APPS = "add_new_apps_to_history"
        const val PREF_SEEN_PACKAGES = "seen_launchable_packages"

        /** Extra reloads after an install, in case the new app is listed a little late. */
        val INSTALL_RECHECK_DELAYS_MS = listOf(1500L, 4000L)
        const val PREF_DEFAULT_SEARCH = "default_search"
        const val PREF_ENABLED_SEARCH_APPS = "search_apps_enabled"
        const val PREF_SEARCH_MUSIC_MIGRATION_073 = "search_music_migration_073"
        const val ICON_SIZE_DP = 48
        const val ICON_SIZE_LARGE_DP = 60
    }
}
