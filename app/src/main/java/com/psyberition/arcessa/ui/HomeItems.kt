package com.psyberition.arcessa.ui

import androidx.compose.runtime.Immutable
import com.psyberition.arcessa.data.AppEntry
import com.psyberition.arcessa.data.AppVisibility
import com.psyberition.arcessa.data.ContactEntry
import com.psyberition.arcessa.data.CustomLink
import com.psyberition.arcessa.data.DeviceSetting
import com.psyberition.arcessa.data.DeviceSettings
import com.psyberition.arcessa.data.DockSlots
import com.psyberition.arcessa.data.Favorites
import com.psyberition.arcessa.data.History
import com.psyberition.arcessa.data.HomeFolders
import com.psyberition.arcessa.data.HomeLayout
import com.psyberition.arcessa.data.HomePages
import com.psyberition.arcessa.data.ItemKeys
import com.psyberition.arcessa.data.LinkState
import com.psyberition.arcessa.data.SearchAppShortcuts
import com.psyberition.arcessa.data.ShortcutEntry
import com.psyberition.arcessa.data.filterByLabel

/** One card in the apps page: an app, a contact or an app shortcut. */
sealed interface HomeItem {
    /** Unique list key. */
    val key: String
    val label: String

    /** Identifies the picture to load (see [AppListViewModel.loadIcon]). */
    val iconKey: String

    /** The key this item is stored under in the launch history. */
    val historyKey: String
}

@Immutable
data class AppItem(val app: AppEntry) : HomeItem {
    override val key get() = app.key
    override val label get() = app.label
    override val iconKey get() = app.linkKey
    override val historyKey get() = app.linkKey
}

/**
 * A contact card. [linkedCount] > 0 shows the link badge. [iconSource] is the key of the linked
 * item whose icon replaces the contact's photo, or null for the photo.
 */
@Immutable
data class ContactItem(val contact: ContactEntry, val linkedCount: Int, val iconSource: String?) : HomeItem {
    override val key get() = contact.key
    override val label get() = contact.name
    override val iconKey get() = iconSource ?: contact.key
    override val historyKey get() = contact.key
}

@Immutable
class ShortcutItem(val shortcut: ShortcutEntry) : HomeItem {
    override val key get() = shortcut.key
    override val label get() = shortcut.label
    override val iconKey get() = shortcut.key
    override val historyKey get() = shortcut.key
    override fun equals(other: Any?) = other is ShortcutItem && other.shortcut === shortcut
    override fun hashCode() = shortcut.key.hashCode()
}

/** An Android system settings page found by device settings search. Opens directly; never recorded in history. */
@Immutable
class DeviceSettingItem(val setting: DeviceSetting) : HomeItem {
    override val key get() = setting.key
    override val label get() = setting.label
    override val iconKey get() = setting.key
    override val historyKey get() = setting.key
    override fun equals(other: Any?) = other is DeviceSettingItem && other.setting.key == setting.key
    override fun hashCode() = setting.key.hashCode()
}

/**
 * A custom link standing on its own, on the home page. It is made and kept under a contact (see
 * [CustomLink]); this is only how it is drawn and opened once placed on Home.
 */
@Immutable
class CustomLinkItem(val link: CustomLink) : HomeItem {
    override val key get() = ItemKeys.custom(link.id)
    override val label get() = link.label
    override val iconKey get() = key
    override val historyKey get() = key
    override fun equals(other: Any?) = other is CustomLinkItem && other.link == link
    override fun hashCode() = link.hashCode()
}

/**
 * A Home folder (#143): the tag [tag] as a tile, holding the visible apps that carry it ([apps], by the name
 * shown). Stored on Home as [HomeFolders.key]; taking the tile off Home never deletes the tag.
 */
@Immutable
data class FolderItem(val tag: String, val apps: List<AppEntry>) : HomeItem {
    override val key get() = HomeFolders.key(tag)
    override val label get() = tag
    override val iconKey get() = key
    override val historyKey get() = key

    /** The icons of the tile's mini grid, by [AppEntry.linkKey]. */
    val previewKeys: List<String> get() = apps.take(HomeFolders.PREVIEW_COUNT).map { it.linkKey }
}

/**
 * Everything that can be searched or linked, with lookups by link key. Rebuilt whenever apps,
 * contacts, shortcuts or links change, never while scrolling.
 */
@Immutable
class Directory(
    val apps: List<AppEntry>,
    val contacts: List<ContactEntry>,
    val shortcuts: List<ShortcutEntry>,
    val links: LinkState,
    /** [AppEntry.key] values hidden by the user. Absent from the drawer, search, history and dock. */
    val hiddenAppKeys: Set<String> = emptySet(),
    /** [AppEntry.key] values excluded from history. They stay in the drawer and in search. */
    val historyExcludedAppKeys: Set<String> = emptySet(),
    /** The system settings pages search can open (empty while Device settings search is off). */
    val deviceSettings: List<DeviceSetting> = emptyList(),
    /** Every tag that exists (declared or carried), for Home folders (#143); null while not known. */
    val tagNames: Set<String>? = null,
) {
    private val deviceSettingsByKey = deviceSettings.associateBy { it.key }
    private val appsByKey = apps.associateBy { it.linkKey }
    private val contactsByKey = contacts.associateBy { it.key }
    private val shortcutsByKey = shortcuts.associateBy { it.key }
    private val hidden = links.hiddenKeys()

    /** Packages with no launcher activity left visible. Their shortcuts stay out with the app. */
    val concealedPackages: Set<String> =
        AppVisibility.fullyHiddenPackages(apps.map { it.componentName.packageName to it.key }, hiddenAppKeys)

    val hiddenCount: Int = AppVisibility.hiddenItems(apps, hiddenAppKeys) { it.key }.size
    val historyExcludedCount: Int = apps.count { it.key in historyExcludedAppKeys }

    private fun visibleApps(): List<AppEntry> = AppVisibility.visibleItems(apps, hiddenAppKeys) { it.key }

    /** True when [key] is a hidden app, or a shortcut of a package the user has fully hidden. */
    fun isConcealed(key: String): Boolean {
        AppVisibility.appKeyOf(key)?.let { return it in hiddenAppKeys }
        val pkg = AppVisibility.shortcutPackage(key) ?: return false
        return pkg in concealedPackages
    }

    /** Children of [primary] that are still shown (a hidden app or its shortcuts drop out until unhidden). */
    fun shownChildren(primary: String): List<String> =
        links.childrenOf(primary).filter { labelOf(it) != null && !isConcealed(it) }

    /** Every tag the user has given any app, alphabetical: suggestions for the tag editor. */
    val allTags: List<String> = apps.flatMap { it.tags }.distinct().sorted()

    /**
     * Apps matching [query] by the name shown (a renamed app only matches its custom name; the
     * original can be added as a tag) or by tag; name matches first.
     */
    private fun matchingApps(query: String): List<AppEntry> =
        filterByLabel(visibleApps(), query, { it.label }, tags = { it.tags })

    fun app(key: String): AppEntry? = appsByKey[key]
    fun contact(key: String): ContactEntry? = contactsByKey[key]
    fun shortcut(key: String): ShortcutEntry? = shortcutsByKey[key]
    fun deviceSetting(key: String): DeviceSetting? = deviceSettingsByKey[key]
    fun custom(key: String): CustomLink? = if (ItemKeys.isCustom(key)) links.custom[key.removePrefix(ItemKeys.CUSTOM)] else null

    fun labelOf(key: String): String? =
        appsByKey[key]?.label ?: contactsByKey[key]?.name ?: shortcutsByKey[key]?.label ?: custom(key)?.label

    /** The app [key] names, by its [AppEntry.key] (menu items) or its link key "app:" + key (linked app chips). */
    fun renameAppOf(key: String): AppEntry? = apps.firstOrNull { com.psyberition.arcessa.data.Rename.matchesApp(key, it.key, it.linkKey) }

    /** The default name of [key] (before any rename, #65), or null when it can't be found or renamed. */
    fun originalLabelOf(key: String): String? =
        renameAppOf(key)?.originalLabel ?: contactsByKey[key]?.originalName
            ?: shortcutsByKey[key]?.originalLabel ?: custom(key)?.originalLabel

    /**
     * The name [key] shows right now (#65), looked up by key so an open menu follows a rename or
     * restore; [fallback] when the item can't be found. Apps are keyed by [AppEntry.key] here, as in
     * [originalLabelOf].
     */
    fun currentLabelOf(key: String, fallback: String): String =
        renameAppOf(key)?.label ?: labelOf(key) ?: fallback

    /** The contact card item for [contact], with its link state resolved. */
    fun contactItem(contact: ContactEntry): ContactItem {
        val kids = links.childrenOf(contact.key).filterNot(::isConcealed)
        val choice = links.photoChoice[contact.key]?.takeIf { it in kids && labelOf(it) != null }
        return ContactItem(contact, kids.size, choice)
    }

    /**
     * The history page: [stored] launch keys as cards, most recent first. Entries are folded into
     * their linked contact, and anything that can't be found right now (an uninstalled app, a
     * contact or shortcut source that is switched off) is skipped without being forgotten.
     */
    fun history(
        stored: List<String>,
        favorites: List<String> = emptyList(),
        showFavorites: Boolean = true,
    ): List<HomeItem> = itemsFor(
        AppVisibility.historyKeys(
            History.historyPageKeys(stored, links, favorites, showFavorites),
            hiddenAppKeys,
            historyExcludedAppKeys,
            concealedPackages,
        ),
    )

    /** The favorites dock: [stored] keys in dock order, resolved like [history]. Hidden apps stay stored. */
    fun favorites(stored: List<String>): List<HomeItem> =
        itemsFor(AppVisibility.dockKeys(DockSlots.keys(Favorites.normalize(stored, links)), hiddenAppKeys, concealedPackages))

    /**
     * The favorites dock slot by slot (slot 0 is the thumb corner): null is an empty slot. A hidden app (or a
     * shortcut of a fully hidden package) and what can't be found right now look empty but keep their slot, so
     * they come back in place; the dock never packs.
     */
    fun favoriteSlots(stored: List<String>): List<HomeItem?> {
        val keys = Favorites.normalize(stored, links)
        val visible = AppVisibility.dockKeys(DockSlots.keys(keys), hiddenAppKeys, concealedPackages).toHashSet()
        return keys.map { key -> if (key == DockSlots.EMPTY || key !in visible) null else favoriteItem(key) }
    }

    /** The item the dock shows for [key], or null when it can't be shown now. */
    fun favoriteItem(key: String): HomeItem? =
        if (HomeFolders.isFolder(key)) HomeFolders.tagOf(key)?.let(::folder) else itemsFor(listOf(key)).firstOrNull()

    /**
     * One page of the Grid home, slot by slot (slot 0 is the thumb corner): null is an empty slot. Hidden
     * apps (and shortcuts of fully hidden packages) show as empty but keep their slot, so they come back
     * in place when unhidden; so does what can't be found right now. Device settings stay openable while
     * their search is off.
     */
    fun home(stored: HomePages, page: Int = HomeLayout.FIRST_PAGE): List<HomeItem?> =
        HomeLayout.slotKeys(stored, links, hiddenAppKeys, concealedPackages, page).map { key -> key?.let(::homeItem) }

    /** The item [key] on the home grid is now, or null when it can't be shown. */
    fun homeItem(key: String): HomeItem? = when {
        ItemKeys.isDeviceSetting(key) ->
            (deviceSetting(key) ?: DeviceSettings.catalog.firstOrNull { it.key == key })?.let(::DeviceSettingItem)
        ItemKeys.isCustom(key) -> custom(key)?.let(::CustomLinkItem)
        HomeFolders.isFolder(key) -> HomeFolders.tagOf(key)?.let(::folder)
        else -> itemsFor(listOf(key)).firstOrNull()
    }

    /** The folder of [tag] (#143), or null when no such tag exists. Hidden apps stay out of it. */
    fun folder(tag: String): FolderItem? {
        if (tagNames != null && tag !in tagNames) return null
        return FolderItem(tag, HomeFolders.contents(visibleApps(), tag, { it.tags }, { it.label }))
    }

    /** Folders of the tags matching [query] (#143), so a tag can be held and dragged onto Home as a folder. */
    private fun matchingFolders(query: String): List<FolderItem> {
        val names = tagNames ?: return emptyList()
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val (starts, contains) = names.filter { q in it }.sorted().partition { it.startsWith(q) }
        return (starts + contains).mapNotNull(::folder)
    }

    private fun itemsFor(keys: List<String>): List<HomeItem> =
        keys.mapNotNull { key ->
            when {
                ItemKeys.isContact(key) -> contact(key)?.let(::contactItem)
                ItemKeys.isShortcut(key) -> shortcut(key)?.takeUnless { it.packageName in concealedPackages }?.let(::ShortcutItem)
                else -> app(key)?.let(::AppItem)
            }
        }

    /** Apps only, for the app drawer: a blank query lists the visible ones. Hidden apps are not here. */
    fun appResults(query: String): List<HomeItem> = cards(visibleApps(), query)

    /** The hidden-apps list, shown in the hidden drawer while its search is blank (#125: typing searches visible apps). */
    fun hiddenResults(query: String): List<HomeItem> =
        cards(AppVisibility.hiddenItems(apps, hiddenAppKeys) { it.key }, query)

    private fun cards(apps: List<AppEntry>, query: String): List<HomeItem> =
        (if (query.isBlank()) apps else filterByLabel(apps, query, { it.label }, tags = { it.tags })).map(::AppItem)

    /**
     * The results for [query]. A blank query shows just the visible apps. Otherwise apps, each followed
     * by all of its own shortcuts (#222), then contacts, then the shortcuts whose label matches, then
     * system settings pages. Hidden apps are left out, including when the query names them.
     * Linked shortcuts and linked secondary contacts are hidden (they live on their primary
     * contact's card), and a contact also matches the names of what is linked to it, except a
     * hidden app's name. A shortcut listed beside its app is not listed again among the label matches.
     */
    fun results(query: String): List<HomeItem> {
        if (query.isBlank()) return visibleApps().map(::AppItem)
        val out = ArrayList<HomeItem>()
        val shownShortcuts = shortcuts.filter { it.key !in hidden && it.packageName !in concealedPackages }
        val matchedApps = matchingApps(query)
        val beside = SearchAppShortcuts.indexesAfterApps(
            matchedApps.map { SearchAppShortcuts.Owner(it.componentName.packageName, it.user.hashCode()) },
            shownShortcuts.map { SearchAppShortcuts.Owner(it.packageName, it.user.hashCode()) },
        )
        val placed = HashSet<String>()
        matchedApps.forEachIndexed { index, app ->
            out += AppItem(app)
            for (shortcutIndex in beside[index]) {
                val shortcut = shownShortcuts[shortcutIndex]
                if (placed.add(shortcut.key)) out += ShortcutItem(shortcut)
            }
        }
        val visibleContacts = contacts.filter { it.key !in hidden }
        filterByLabel(
            visibleContacts, query, { it.name },
            { c -> links.childrenOf(c.key).filterNot(::isConcealed).mapNotNull(::labelOf) },
        ).mapTo(out) { contactItem(it) }
        filterByLabel(shownShortcuts, query, { it.label })
            .filter { it.key !in placed }
            .mapTo(out, ::ShortcutItem)
        DeviceSettings.search(deviceSettings, query).mapTo(out, ::DeviceSettingItem)
        matchingFolders(query).mapTo(out) { it }
        return out
    }
}
