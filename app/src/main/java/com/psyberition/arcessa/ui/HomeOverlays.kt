package com.psyberition.arcessa.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.ItemMenu
import com.psyberition.arcessa.data.ItemMenuAction
import com.psyberition.arcessa.data.ItemMenuFacts
import com.psyberition.arcessa.data.ItemMenuSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.SearchApp

/** Where a long-pressed card is: the menu offers different extras (remove from history, move in the dock). */
enum class MenuSource { Grid, History, Dock, Home }

/** The dialog currently open over the apps page, if any. [fromCard] returns to the contact card afterwards. */
sealed interface Overlay {
    /** The long-press menu of a card. */
    data class Menu(val item: HomeItem, val source: MenuSource = MenuSource.Grid, val folderTag: String? = null) : Overlay

    /** Edit an app's tags (by [AppEntry.linkKey]). */
    data class EditTags(val appKey: String) : Overlay

    /** The tag manager, opened from an app's tag dialog. */
    data object ManageTags : Overlay

    /** A contact's mini card. */
    data class Card(val contactKey: String) : Overlay

    /** Choose what to link to a contact (shortcut, contact, app or a custom link). */
    data class PickTarget(val contactKey: String, val fromCard: Boolean) : Overlay

    /** Choose the contact to link [childKey] (a shortcut or an app) to. */
    data class PickContact(val childKey: String) : Overlay

    data class CustomLink(val contactKey: String, val fromCard: Boolean) : Overlay

    data class PickPhoto(val contactKey: String) : Overlay

    /** The long-press menu of a search app in the search apps bar (by package). */
    data class SearchAppMenu(val packageName: String) : Overlay

    /** The Settings > Search > "Search apps" picker, opened from the search apps bar's menu. */
    data object SearchAppsSettings : Overlay

    /** The menu of free-arranged home page [page]: add, move or remove pages. */
    data class HomePageMenu(val page: Int) : Overlay

    /** The menu of placed widget [widgetId] (#139). */
    data class WidgetMenu(val widgetId: Int) : Overlay

    /** The menu of the History home (press and hold an empty spot), #145. */
    data object HistoryHomeMenu : Overlay

    /** The Wallpaper menu (gallery or system picker), opened from a home's empty-space menu (#145). */
    data object WallpaperMenu : Overlay
}

/** Routes the [overlay] state to the right dialog. */
@Composable
fun HomeOverlays(
    overlay: Overlay?,
    setOverlay: (Overlay?) -> Unit,
    vm: AppListViewModel,
    dir: Directory,
    onWallpaperGallery: () -> Unit = {},
    onWallpaperSystem: () -> Unit = {},
) {
    val dismiss = { setOverlay(null) }
    when (overlay) {
        null -> Unit
        is Overlay.SearchAppMenu -> {
            val catalog by vm.searchApps.collectAsState()
            val app = catalog.firstOrNull { it.packageName == overlay.packageName }
            if (app == null) dismiss() else SearchAppMenuDialog(app, vm, setOverlay)
        }
        is Overlay.SearchAppsSettings -> {
            val catalog = rememberSearchApps(vm)
            val enabled = rememberEnabledSearchApps(vm)
            SearchAppsDialog(
                apps = catalog,
                enabled = enabled,
                vm = vm,
                onToggle = { app, on -> vm.setSearchAppEnabled(app.packageName, on) },
                onDismiss = dismiss,
            )
        }
        is Overlay.Menu -> ItemMenuDialog(overlay.item, overlay.source, dir, vm, setOverlay, overlay.folderTag)
        is Overlay.HomePageMenu -> HomePageMenuDialog(
            overlay.page, vm, dismiss,
            onFolder = { dismiss(); vm.openFolder(it) },
            onWallpaper = { setOverlay(Overlay.WallpaperMenu) },
        )
        is Overlay.WidgetMenu -> {
            val widgets by vm.homeWidgets.collectAsState()
            val widget = widgets.firstOrNull { it.id == overlay.widgetId }
            if (widget == null) dismiss() else WidgetMenuDialog(widget, onResize = { vm.startWidgetResize(widget.id) }, onRemove = { vm.removeWidget(widget) }, dismiss = dismiss)
        }
        // The History home offers Wallpaper only: widgets are Grid-only.
        Overlay.HistoryHomeMenu -> HistoryHomeMenuDialog(
            onWallpaper = { setOverlay(Overlay.WallpaperMenu) },
            dismiss = dismiss,
        )
        Overlay.WallpaperMenu -> WallpaperWindow(
            onGallery = { dismiss(); onWallpaperGallery() },
            onSystem = { dismiss(); onWallpaperSystem() },
            onDismiss = dismiss,
        )
        is Overlay.ManageTags -> {
            val book by vm.tagBook.collectAsState()
            TagManagerDialog(
                book = book,
                onCreate = vm::createTag,
                onRename = vm::renameTag,
                onDelete = vm::deleteTag,
                onEdit = { tag ->
                    dismiss()
                    vm.startTagEdit(tag)
                },
                onDismiss = dismiss,
            )
        }
        is Overlay.EditTags -> {
            val book by vm.tagBook.collectAsState()
            val app = dir.app(overlay.appKey)
            if (app == null) dismiss() else EditTagsDialog(
                app = app,
                suggestions = book.names,
                onManage = { setOverlay(Overlay.ManageTags) },
                onChange = { vm.setAppTags(app, it) },
                onDismiss = dismiss,
            )
        }
        is Overlay.Card -> {
            val contact = dir.contact(overlay.contactKey)
            if (contact == null) dismiss() else ContactCardDialog(
                contact = contact,
                dir = dir,
                vm = vm,
                onDismiss = dismiss,
                onLink = { setOverlay(Overlay.PickTarget(contact.key, fromCard = true)) },
                onChoosePhoto = { setOverlay(Overlay.PickPhoto(contact.key)) },
            )
        }
        is Overlay.PickTarget -> {
            val contact = dir.contact(overlay.contactKey)
            if (contact == null) dismiss() else {
                val back = { setOverlay(if (overlay.fromCard) Overlay.Card(contact.key) else null) }
                LinkPickerDialog(
                    title = "Link to ${contact.name}",
                    name = contact.name,
                    rows = androidx.compose.runtime.remember(dir) { targetCandidates(dir, contact.key) },
                    vm = vm,
                    onPick = {
                        vm.link(contact.key, it.key)
                        vm.toast("Linked ${it.label} to ${contact.name}")
                        back()
                    },
                    onDismiss = back,
                    onCustom = { setOverlay(Overlay.CustomLink(contact.key, overlay.fromCard)) },
                )
            }
        }
        is Overlay.PickContact -> {
            val label = dir.labelOf(overlay.childKey).orEmpty()
            LinkPickerDialog(
                title = "Link $label to…",
                name = label,
                rows = androidx.compose.runtime.remember(dir) { contactCandidates(dir, overlay.childKey) },
                vm = vm,
                onPick = {
                    vm.link(it.key, overlay.childKey)
                    vm.toast("Linked $label to ${it.label}")
                    dismiss()
                },
                onDismiss = dismiss,
            )
        }
        is Overlay.CustomLink -> {
            val back = { setOverlay(if (overlay.fromCard) Overlay.Card(overlay.contactKey) else null) }
            CustomLinkDialog(
                vm = vm,
                dir = dir,
                onSave = { label, url, pkg ->
                    vm.addCustomLink(overlay.contactKey, label, url, pkg)
                    back()
                },
                onDismiss = back,
            )
        }
        is Overlay.PickPhoto -> {
            val contact = dir.contact(overlay.contactKey)
            if (contact == null) dismiss() else PhotoChooserDialog(
                contact = contact,
                dir = dir,
                vm = vm,
                onChoose = {
                    vm.choosePicture(contact, it)
                    setOverlay(Overlay.Card(contact.key))
                },
                onDismiss = { setOverlay(Overlay.Card(contact.key)) },
            )
        }
    }
}

/** One card of the long-press menu: its label, icon and what it does. */
private class MenuCard(val text: String, val iconRes: Int, val remove: Boolean, val onClick: () -> Unit)

/**
 * Long-press menu of a card, as a grid of coloured cards in the grid's card style (M3 shapes and
 * grouped corners, [cellCorners]). The actions are in thumb-first order ([ItemMenu]): the first,
 * usually Remove, sits in the thumb corner of the bottom row and the rest fill from the bottom up
 * through [HandOrder.rows]. There are no Move entries; drag and drop moves things, and the screen
 * reader's custom actions on each item keep a non-drag way (#22).
 */
@Composable
private fun ItemMenuDialog(
    item: HomeItem,
    source: MenuSource,
    dir: Directory,
    vm: AppListViewModel,
    setOverlay: (Overlay?) -> Unit,
    /** Set when the card was pressed inside this folder's overlay (#143). */
    folderTag: String? = null,
) {
    val dismiss = { setOverlay(null) }
    val links = dir.links
    val hiddenKeys by vm.hiddenAppKeys.collectAsState()
    val excludedKeys by vm.historyExcludedAppKeys.collectAsState()
    val favoriteKeys by vm.favoriteKeys.collectAsState()
    val isFavorite = remember(item, favoriteKeys, links) { vm.isFavorite(item, favoriteKeys) }
    val homeMode by vm.homeMode.collectAsState()
    val homeActions = homeMode == com.psyberition.arcessa.data.HomeMode.Grid || source == MenuSource.Home
    val homeKeys by vm.homeKeys.collectAsState()
    val onHome = remember(item, homeKeys, links) { vm.isOnHome(item, homeKeys) }
    val leftHanded = LocalHandedness.current == Handedness.Left

    val cards = LinkedHashMap<ItemMenuAction, MenuCard>()
    // No Add to Home: an item goes on Home by holding it and dragging it there (#92).
    if (homeActions && onHome) {
        cards[ItemMenuAction.RemoveFromHome] = MenuCard("Remove from Home", R.drawable.ic_home, true) {
            vm.removeFromHome(item)
            dismiss()
        }
    }
    val placeable = item !is DeviceSettingItem && item !is CustomLinkItem
    if (folderTag != null && item is AppItem) {
        cards[ItemMenuAction.RemoveFromFolder] = MenuCard("Remove from $folderTag", R.drawable.ic_close, true) {
            vm.removeFromFolder(folderTag, item.app)
            dismiss()
        }
    }
    if (placeable) {
        if (isFavorite) {
            cards[ItemMenuAction.RemoveFromFavorites] = MenuCard("Remove from favorites", R.drawable.ic_star, true) {
                vm.removeFavorite(item)
                dismiss()
            }
        } else {
            cards[ItemMenuAction.AddToFavorites] = MenuCard("Add to favorites", R.drawable.ic_star_border, false) {
                vm.addFavorite(item)
                dismiss()
            }
        }
    }
    if (source == MenuSource.History) {
        cards[ItemMenuAction.RemoveFromHistory] = MenuCard("Remove from history", R.drawable.ic_close, true) {
            vm.removeFromHistory(item.historyKey)
            dismiss()
        }
    }
    var linked = false
    when (item) {
        is ContactItem -> {
            linked = item.linkedCount > 0
            cards[ItemMenuAction.Link] = MenuCard("Link app or contact", R.drawable.ic_link, false) {
                setOverlay(Overlay.PickTarget(item.contact.key, fromCard = false))
            }
            if (linked) {
                cards[ItemMenuAction.Unlink] = MenuCard("Unlink all (${item.linkedCount})", R.drawable.ic_close, false) {
                    vm.unlinkAll(item.contact.key)
                    dismiss()
                }
            }
            cards[ItemMenuAction.OpenInContacts] = MenuCard("Open in Contacts", R.drawable.ic_open_in_new, false) {
                vm.launchContactAction(item.contact, Intent(Intent.ACTION_VIEW, item.contact.lookupUri))
                dismiss()
            }
        }
        is AppItem -> {
            val hidden = item.app.key in hiddenKeys
            val excluded = item.app.key in excludedKeys
            cards[ItemMenuAction.Hide] = MenuCard(if (hidden) "Unhide app" else "Hide app", if (hidden) R.drawable.ic_visibility else R.drawable.ic_visibility_off, false) {
                if (hidden) vm.unhideApp(item.app) else vm.hideApp(item.app)
                dismiss()
            }
            cards[ItemMenuAction.ExcludeFromHistory] = MenuCard(if (excluded) "Include in history" else "Exclude from history", R.drawable.ic_history, false) {
                vm.setHistoryExcluded(item.app, !excluded)
                dismiss()
            }
            cards[ItemMenuAction.AppInfo] = MenuCard("App info", R.drawable.ic_info, false) {
                vm.openAppInfo(item.app)
                dismiss()
            }
            cards[ItemMenuAction.EditTags] = MenuCard("Edit tags", R.drawable.ic_label, false) { setOverlay(Overlay.EditTags(item.app.linkKey)) }
            if (remember(item.app) { vm.canUninstall(item.app) }) {
                cards[ItemMenuAction.Uninstall] = MenuCard("Uninstall", R.drawable.ic_delete, false) {
                    vm.uninstall(item.app)
                    dismiss()
                }
            }
        }
        is DeviceSettingItem, is CustomLinkItem -> Unit
        is FolderItem -> {
            // The folder's apps are its tag's: the tag editor picks them (#143).
            cards[ItemMenuAction.EditFolderApps] = MenuCard("Add or remove apps", R.drawable.ic_edit, false) {
                dismiss()
                vm.startTagEdit(item.tag)
            }
        }
        is ShortcutItem -> {
            val childKey = item.shortcut.key
            val owner = links.primaryOf(childKey)
            val ownerName = owner?.let(dir::labelOf)
            linked = owner != null
            cards[ItemMenuAction.Link] = MenuCard(
                if (owner != null) "Linked contact: ${ownerName ?: "contact"}" else "Link to contact",
                R.drawable.ic_link,
                false,
            ) {
                if (dir.contacts.isEmpty()) {
                    vm.toast("Turn on Contacts in Settings to link")
                    dismiss()
                } else {
                    setOverlay(Overlay.PickContact(childKey))
                }
            }
            if (owner != null) {
                cards[ItemMenuAction.Unlink] = MenuCard("Unlink", R.drawable.ic_close, false) {
                    vm.unlink(childKey)
                    dismiss()
                }
            }
        }
    }
    val facts = ItemMenuFacts(
        source = when (source) {
            MenuSource.Grid -> ItemMenuSource.Grid
            MenuSource.History -> ItemMenuSource.History
            MenuSource.Dock -> ItemMenuSource.Dock
            MenuSource.Home -> ItemMenuSource.Home
        },
        homeActions = homeActions,
        onHome = onHome,
        canFavorite = placeable,
        isFavorite = isFavorite,
        isApp = item is AppItem,
        isContact = item is ContactItem,
        isShortcut = item is ShortcutItem,
        linked = linked,
        canUninstall = ItemMenuAction.Uninstall in cards,
        isFolder = item is FolderItem,
        inFolder = folderTag != null && item is AppItem,
    )
    val ordered = ItemMenu.slots(facts).map { a -> a?.let { cards[it] } }
    // The pressed card's own colour tints the menu's cards, like the grid it came from.
    val icon by produceState(vm.cachedIcon(item.iconKey), item.iconKey) {
        if (value == null) value = vm.loadIcon(item.iconKey)
    }
    val tint = cardFill(icon)

    LauncherDialog(dismiss) {
        val renameKey = if (item is AppItem) item.app.key else item.key
        val original = dir.originalLabelOf(renameKey)
        if (item is FolderItem) {
            // A folder is its tag: tapping the title renames the tag, and every tile of it follows (#143).
            InlineRenameName(
                name = item.tag,
                original = item.tag,
                onCommit = {
                    vm.renameFolder(item.tag, it)
                    dismiss()
                },
                style = dialogTitleStyle(),
                color = LocalSurface.current.content,
                textAlign = if (leftHanded) TextAlign.Start else TextAlign.End,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        } else if (original != null && com.psyberition.arcessa.data.Rename.canRename(renameKey)) {
            // Tap the title to rename the item in place (#65); replaces the Rename card.
            // Its restore button sits on the side away from the thumb.
            InlineRenameName(
                // The live name from the directory, not the snapshot taken when the menu opened.
                name = dir.currentLabelOf(renameKey, item.label),
                original = original,
                onCommit = { vm.renameItem(renameKey, it) },
                style = dialogTitleStyle(),
                color = LocalSurface.current.content,
                textAlign = if (leftHanded) TextAlign.Start else TextAlign.End,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            )
        } else {
            DialogTitle(dir.currentLabelOf(renameKey, item.label), alignEnd = true)
        }
        MenuCardGrid(ordered, tint, leftHanded, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
    }
}

/** The menu's cards, two to a row, placed by [HandOrder.rows] with the grid's grouped corners. */
@Composable
private fun MenuCardGrid(cards: List<MenuCard?>, tint: CardFill, leftHanded: Boolean, modifier: Modifier = Modifier) {
    val columns = MENU_COLUMNS
    val count = cards.size
    if (count == 0) return
    val rowCount = (count + columns - 1) / columns
    // Drawing positions, to tell which neighbours hold a card (a partial top row leaves gaps).
    val filled = HashSet<Int>()
    for (i in 0 until count) if (cards[i] != null) filled += HandOrder.slotOf(i, count, columns, leftHanded)
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(CardSpacing)) {
        for (row in 0 until rowCount) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(CardSpacing)) {
                for (column in 0 until columns) {
                    val slot = row * columns + column
                    if (slot !in filled) {
                        Spacer(Modifier.weight(1f))
                        continue
                    }
                    val card = cards[HandOrder.indexAt(slot, count, columns, leftHanded)]
                    if (card == null) {
                        Spacer(Modifier.weight(1f))
                        continue
                    }
                    val corners = cellCorners(row, column) { r, c ->
                        r in 0 until rowCount && c in 0 until columns && (r * columns + c) in filled
                    }
                    MenuCardTile(card, tint, corners, leftHanded, Modifier.weight(1f))
                }
            }
        }
    }
}

private const val MENU_COLUMNS = 2

/** Remove cards: the error red of destructive actions, so Remove stands out wherever it sits. */
private val MenuRemoveRed = Color(0xFFB3261E)

@Composable
private fun MenuCardTile(card: MenuCard, tint: CardFill, corners: CardCorners, leftHanded: Boolean, modifier: Modifier = Modifier) {
    val surface = LocalSurface.current
    val shape = corners.toShape()
    val background = when {
        card.remove -> MenuRemoveRed
        tint.fill != null -> tint.fill
        else -> surface.control
    }
    val foreground = when {
        card.remove -> Color.White
        tint.fill != null -> tint.label
        else -> surface.content
    }
    Column(
        modifier
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .clip(shape)
            .cardSurface(background, shape, if (!card.remove && tint.fill != null) tint.border else null)
            .clickable(onClick = card.onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = if (leftHanded) Alignment.Start else Alignment.End,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(card.iconRes),
            contentDescription = null,
            colorFilter = ColorFilter.tint(foreground),
            modifier = Modifier.size(26.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            card.text,
            color = foreground,
            style = MaterialTheme.typography.labelLarge,
            textAlign = if (leftHanded) TextAlign.Start else TextAlign.End,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Long-press menu of a search app in the search apps bar, in the app long-press menu's style. */
@Composable
private fun SearchAppMenuDialog(
    app: SearchApp,
    vm: AppListViewModel,
    setOverlay: (Overlay?) -> Unit,
) {
    val dismiss = { setOverlay(null) }
    val default = rememberDefaultSearchApp(vm)
    LauncherDialog(dismiss) {
        DialogTitle(app.label, alignEnd = true)
        Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            ActionRow(R.drawable.ic_close, "Remove from search") {
                vm.removeSearchApp(app.packageName)
                dismiss()
            }
            if (default?.packageName != app.packageName) {
                ActionRow(R.drawable.ic_search, "Set as default search") {
                    vm.setDefaultSearch(app.key)
                    dismiss()
                }
            }
            ActionRow(R.drawable.ic_apps, "Search apps settings…") {
                setOverlay(Overlay.SearchAppsSettings)
            }
            ActionRow(R.drawable.ic_info, "App info") {
                vm.openPackageInfo(app.packageName)
                dismiss()
            }
        }
    }
}

/**
 * The menu of home page [page] (press and hold an empty spot or its dot): add a page after it, move
 * it left or right, or remove it (with Undo when it held anything). Pages run left to right in either hand.
 */
@Composable
private fun HomePageMenuDialog(page: Int, vm: AppListViewModel, dismiss: () -> Unit, onFolder: (String) -> Unit, onWallpaper: () -> Unit) {
    val homeKeys by vm.homeKeys.collectAsState()
    val count = homeKeys.size.coerceAtLeast(1)
    if (page !in 0 until count) {
        dismiss()
        return
    }
    LauncherDialog(dismiss) {
        DialogTitle(if (count > 1) "Page ${page + 1} of $count" else "Home page", alignEnd = true)
        Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
            ActionRow(R.drawable.ic_cards, "Add a widget") {
                dismiss()
                vm.openWidgetPicker(com.psyberition.arcessa.data.WidgetSurface.Grid, page)
            }
            ActionRow(R.drawable.ic_image, "Wallpaper", onClick = onWallpaper)
            // A new folder is a new tag, placed on this page; its overlay opens to name it and add apps (#143).
            ActionRow(R.drawable.ic_apps, "New folder") {
                val tag = vm.createFolder(page)
                if (tag != null) onFolder(tag) else dismiss()
            }
            if (count < com.psyberition.arcessa.data.HomeLayout.MAX_PAGES) {
                // The new page goes on the side farther from the active hand (#147).
                val leftHanded = LocalHandedness.current == Handedness.Left
                ActionRow(R.drawable.ic_add, if (leftHanded) "Add a page after this one" else "Add a page before this one") {
                    vm.addHomePage(com.psyberition.arcessa.data.HomeLayout.newPageAt(page, leftHanded), kept = true)
                        ?.let(vm::requestHomePage)
                    dismiss()
                }
            }
            if (page > 0) {
                ActionRow(R.drawable.ic_arrow_left, "Move page left") {
                    vm.moveHomePage(page, page - 1)
                    dismiss()
                }
            }
            if (page < count - 1) {
                ActionRow(R.drawable.ic_arrow_right, "Move page right") {
                    vm.moveHomePage(page, page + 1)
                    dismiss()
                }
            }
            if (count > 1) {
                val held = com.psyberition.arcessa.data.HomeLayout.slotsOf(homeKeys[page]).size
                ActionRow(R.drawable.ic_delete, if (held == 0) "Remove page" else "Remove page and the $held on it") {
                    vm.removeHomePage(page)
                    dismiss()
                }
            }
        }
    }
}
