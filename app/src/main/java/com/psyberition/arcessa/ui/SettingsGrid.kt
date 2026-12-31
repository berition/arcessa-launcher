package com.psyberition.arcessa.ui
import com.psyberition.arcessa.data.DockSort
import com.psyberition.arcessa.data.GridCardState
import com.psyberition.arcessa.data.GridCards
import com.psyberition.arcessa.data.GridEnv
import com.psyberition.arcessa.data.GridSettings
import com.psyberition.arcessa.data.GridSpec
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.SurfaceStyle
import com.psyberition.arcessa.data.AreaStyle
import com.psyberition.arcessa.data.GridPicker
import com.psyberition.arcessa.data.NameTags
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.data.SurfaceArea
import com.psyberition.arcessa.data.SurfaceAreas
import com.psyberition.arcessa.data.SurfaceChoices

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import com.psyberition.arcessa.data.HandOrder
import kotlin.math.abs
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.data.SettingAvailability
import com.psyberition.arcessa.data.ShortcutChoices

/** The Launcher defaults value when no app is saved: the card asks whenever there is a choice. */
const val ASK_LABEL = "Ask when there's a choice"

enum class SettingKind { Header, Action, Toggle, Choice, About, GridSize }

/**
 * One row of the settings list. [keywords] are extra words the settings search matches.
 * [subtitle] is a short dynamic value line shown under the title (for example the installed version
 * or the chosen option). [description] is static explanatory text, shown behind the row's info
 * button instead of on the card. The search matches both.
 * [unavailableReason] is set when this device can't support the setting (see SettingAvailability):
 * the row is shown faded with its title struck through, can't be tapped, and its info panel starts
 * with "Disabled for your device" and the reason. The stored value stays as it is.
 */
@Immutable
data class SettingEntry(
    val id: String,
    val title: String,
    val kind: SettingKind,
    val subtitle: String? = null,
    val description: String? = null,
    val keywords: String = "",
    /**
     * Words that put this row first in the search results when typed (whole word, case-insensitive),
     * so that for example "lock", "pin" or "hidden" jumps to Hidden apps ahead of rows that only
     * mention those words in passing.
     */
    val aliases: String = "",
    val iconRes: Int? = null,
    val checked: Boolean = false,
    val unavailableReason: String? = null,
    /** What a [SettingKind.GridSize] card shows and offers; null for every other row. */
    val grid: GridCardState? = null,
    /** The Settings category this row belongs to (1.6). */
    val category: SettingsCategory = SettingsCategory.General,
    /** The note an unavailable row's info panel starts with ("Disabled for your device" unless the row says otherwise). */
    val unavailablePrefix: String = SettingAvailability.DISABLED_PREFIX,
    /** A three-position toggle (Off / Auto / On) instead of a switch (#102). */
    val tri: Boolean = false,
    /** The three-position toggle's value: null = Auto, false = Off, true = On. */
    val triValue: Boolean? = null,
) {
    val unavailable: Boolean get() = unavailableReason != null
}

object SettingId {
    const val Reload = "reload"
    const val DefaultLauncher = "default_launcher"
    const val IconPack = "icon_pack"
    const val LargeIcons = "large_icons"
    const val IconShape = "icon_shape"
    const val ForceShape = "force_shape"
    const val Contacts = "search_contacts"
    const val Shortcuts = "search_shortcuts"
    const val DeviceSettings = "search_device_settings"
    const val ResetHistory = "reset_history"
    const val CompactSearchBar = "compact_search_bar"
    /** Card background (the former "Colored cards" toggle); the id stays so saved references keep working. */
    const val CardBackground = "colored_cards"
    const val ExcludeFavorites = "exclude_favorites"
    const val DockOrder = "dock_order"
    const val HistoryExcluded = "history_excluded"
    const val AddNewApps = "add_new_apps_to_history"
    const val HiddenApps = "hidden_apps"
    const val DefaultCall = "default_call"
    const val DefaultMessage = "default_message"
    const val SurfaceStyle = "surface_style"
    const val SurfaceBorder = "surface_border"
    const val DefaultSearch = "default_search"
    const val SearchApps = "search_apps"
    const val Tags = "tags"
    const val ForcePortrait = "force_portrait"

    /** The grid size card of a surface, in its category. */
    fun gridCard(surface: GridSurface): String = "grid_card_" + surface.id

    /** The name tags switch of a surface, in its category. */
    fun nameTags(surface: GridSurface): String = "name_tags_" + surface.id

    /** The surface whose name tags switch is [id], or null when [id] is not one. */
    fun nameTagsSurface(id: String): GridSurface? = GridSurface.entries.firstOrNull { nameTags(it) == id }
    const val LeftHanded = "left_handed"
    const val HomeMode = "home_mode"
    const val ChangeWallpaper = "change_wallpaper"
    const val PickWallpaper = "pick_wallpaper"
    const val About = "about"
    const val FactoryReset = "factory_reset"
    const val ReplayTutorial = "replay_tutorial"
    const val Wallpaper = "wallpaper"
    const val CardsNameTags = "name_tags_cards"
    const val DrawerExcludeFavorites = "drawer_exclude_favorites"
    const val Updates = "updates"
    const val ImportExport = "import_export"
    const val SendFeedback = "send_feedback"

    /** An area's Surface style row; Cards keeps the Card background id so saved references keep working. */
    fun surfaceStyle(area: SurfaceArea): String = if (area == SurfaceArea.Cards) CardBackground else "surface_style_" + area.id

    /** An area's Border row. */
    fun surfaceBorder(area: SurfaceArea): String = "surface_border_" + area.id

    /** The area whose Surface style row is [id], or null. */
    fun surfaceStyleArea(id: String): SurfaceArea? = SurfaceArea.entries.firstOrNull { surfaceStyle(it) == id }

    /** The area whose Border row is [id], or null. */
    fun surfaceBorderArea(id: String): SurfaceArea? = SurfaceArea.entries.firstOrNull { surfaceBorder(it) == id }

    /** The surface whose grid size row is [id], or null. */
    fun gridSurface(id: String): GridSurface? = GridSurface.entries.firstOrNull { gridCard(it) == id }
}

@Stable
class SettingsHandlers(
    val onClick: (id: String) -> Unit,
    /** A grid size card changed its surface's size (columns and rows, null = Auto). */
    val onGrid: (GridSurface, GridSpec) -> Unit = { _, _ -> },
    /** A three-position toggle picked a value (null = Auto) for the row [id] (#102). */
    val onTri: (id: String, value: Boolean?) -> Unit = { _, _ -> },
)

/**
 * The settings in display order: first = bottom-right (see [SharedGrid]). Section headers come
 * after the rows they title, so they appear above them on screen. The Icons section is its own
 * group so it can later move under an Appearance category.
 */
fun buildSettingEntries(
    isDefaultLauncher: Boolean,
    iconPackLabel: String,
    style: IconStyle,
    app: AppInfo,
    contactsEnabled: Boolean = false,
    shortcutsEnabled: Boolean = false,
    shortcutsAccess: Boolean = true,
    shortcutsSummary: String? = null,
    deviceSettingsEnabled: Boolean = false,
    forcePortrait: Boolean = true,
    gridSettings: GridSettings = GridSettings(),
    leftHanded: Boolean = false,
    excludeFavorites: Boolean = true,
    surfaceStyle: SurfaceStyle = SurfaceStyle.Default,
    defaultSearchLabel: String = "Google",
    searchAppsSummary: String = "",
    updatesSummary: String = "Version ${app.versionName}",
    callDefaultLabel: String = ASK_LABEL,
    messageDefaultLabel: String = ASK_LABEL,
    tagsSummary: String = "None yet",
    hiddenAppsSummary: String = "None",
    historyExcludedSummary: String = "None",
    forcePortraitUnavailableReason: String? = null,
    addNewAppsToHistory: Boolean = true,
    dockOrderLabel: String = DockSort.Custom.label,
    homeModeLabel: String = com.psyberition.arcessa.data.HomeMode.DEFAULT.label,
    gridEnv: GridEnv = GridEnv(),
    surfaceBorder: Boolean = false,
    surfaces: SurfaceChoices = SurfaceChoices(general = surfaceStyle, generalBorder = surfaceBorder),
    drawerExcludeFavorites: Boolean = false,
    /** Whether System lists Import / Export (#72). */
    importExport: Boolean = false,
    /** Dock > Grid size > Dynamic (#74). */
    dockDynamic: Boolean = false,
): List<SettingEntry> {
    val cardsStyle = SurfaceAreas.cardsStyle(style.cardBackground)

    fun surfaceRows(category: SettingsCategory, area: SurfaceArea?): List<SettingEntry> {
        val styleId = if (area == null) SettingId.SurfaceStyle else SettingId.surfaceStyle(area)
        val borderId = if (area == null) SettingId.SurfaceBorder else SettingId.surfaceBorder(area)
        val summary = when (area) {
            null -> surfaces.general.label
            SurfaceArea.Cards -> if (cardsStyle == AreaStyle.Auto) "Auto (" + surfaces.general.label + ")" else cardsStyle.label
            else -> SurfaceAreas.summary(area, surfaces)
        }
        val where = area?.label?.lowercase() ?: "general"
        val description = when (area) {
            null -> "The look of the search bar, settings, menus and dialogs, and of every part set to Auto. Custom uses one color you pick"
            SurfaceArea.Cards -> "What every app, contact and shortcut card is filled with. Auto follows the Surface style of the screen the card is on, Adaptive gives each card its icon's color, and Custom uses one color you pick"
            else -> "The look of the " + where + ". Auto follows General, and Custom uses a color you pick just for this"
        }
        val border = if (area == null) surfaces.generalBorder else surfaces[area].border ?: surfaces.generalBorder
        val borderChoice = if (area == null) null else surfaces[area].border
        val generalWord = if (surfaces.generalBorder) "On" else "Off"
        return listOf(
            SettingEntry(
                styleId, "Surface style", SettingKind.Choice, category = category,
                subtitle = summary,
                description = description,
                keywords = "appearance surface style look dark transparent for you material you custom color auto " + where +
                    if (area == SurfaceArea.Cards) " card background colored coloured adaptive pix cards" else "",
            ),
            SettingEntry(
                borderId, "Border", SettingKind.Toggle, category = category,
                description = if (area == null) "An outline around surfaces and cards, whatever the Surface style" else "An outline around the " + where + ". Until you change it, it follows General's Border",
                keywords = "appearance border outline stroke edge surface auto " + where,
                checked = border,
                // An area's Border is Off / Auto / On, Auto following General (#101, #102).
                tri = area != null,
                triValue = borderChoice,
                subtitle = if (area == null) null else when (borderChoice) {
                    null -> "Auto (" + generalWord + ")"
                    true -> "On"
                    false -> "Off"
                },
            ),
        )
    }

    fun grid(category: SettingsCategory, surface: GridSurface, title: String): SettingEntry {
        val state = GridCards.state(surface, gridSettings, gridEnv)
        val label = surface.label
        val description = when (surface) {
            GridSurface.Home -> "The columns and rows of each home page. Auto columns follow the screen and Auto rows take what fits"
            GridSurface.Dock -> "How many favorites sit in a row and how many rows the dock has. Auto columns fill the width, and Auto rows add a row as the dock fills, up to what the screen allows"
            GridSurface.Drawer -> "The columns of the app drawer. Hidden apps uses it too. Auto picks one or two by screen size"
            else -> "The columns of the " + label.lowercase() + " list. Auto picks one or two by screen size"
        }
        return SettingEntry(
            SettingId.gridCard(surface), title, SettingKind.GridSize, category = category,
            subtitle = if (surface == GridSurface.Dock && dockDynamic) "Dynamic" else GridPicker.valueLabel(state),
            description = description + ". Tap the numbers above the wheels to type a count from 1 to 12",
            keywords = "grid size columns rows auto default layout " + label.lowercase(),
            iconRes = R.drawable.ic_apps,
            grid = state,
        )
    }

    /** The columns [surface] is drawn with now; Hidden apps uses the app drawer's grid. */
    fun drawnColumns(surface: GridSurface): Int? {
        val grid = if (surface == GridSurface.HiddenApps) GridSurface.Drawer else surface
        val state = GridCards.state(grid, gridSettings, gridEnv)
        return state.shownColumns ?: state.columns ?: state.autoColumns ?: state.defaultColumns
    }

    fun nameTags(category: SettingsCategory, surface: GridSurface, title: String = "Name tags"): SettingEntry = SettingEntry(
        // Off / Auto / On on a three-position toggle (#102).
        SettingId.nameTags(surface), title, SettingKind.Toggle, category = category,
        tri = true,
        triValue = gridSettings.labelChoice(surface),
        subtitle = NameTags.summary(gridSettings.labelChoice(surface), gridSettings.cardsLabels),
        description = "Show each name with its icon. Auto follows Name tags under Cards. Off shows icons only, and names stay in the long-press menu",
        keywords = "name tags labels names icons only auto " + surface.label.lowercase(),
        // #96: from 3 columns no name tags show, so the row is disabled and says why.
        unavailableReason = NameTags.unavailableReason(drawnColumns(surface)),
        unavailablePrefix = NameTags.UNAVAILABLE_PREFIX,
    )

    fun header(category: SettingsCategory) = SettingEntry("header_" + category.id, category.label, SettingKind.Header, category = category)

    /**
     * A category's rows: its header first, then item 1 onward. The list fills from the bottom up
     * (reverseLayout), so the header is drawn at the bottom, between the category dock and the rows,
     * and item 1 sits just above it (#179).
     */
    fun category(category: SettingsCategory, rows: List<SettingEntry>): List<SettingEntry> = listOf(header(category)) + rows

    val general = category(SettingsCategory.General, surfaceRows(SettingsCategory.General, null) + listOf(
        SettingEntry(
            SettingId.Wallpaper, "Wallpaper", SettingKind.Choice, category = SettingsCategory.General,
            subtitle = "Pick from gallery or the system picker",
            description = "Set a photo from your gallery as the wallpaper of your home screen, lock screen or both, or open the system wallpaper picker",
            keywords = "wallpaper background photo image picture gallery theme live system home lock screen change",
            iconRes = R.drawable.ic_image,
        ),
        SettingEntry(
            SettingId.LeftHanded, "Lefty Mode", SettingKind.Toggle, category = SettingsCategory.General,
            description = "Mirror the layout for your left thumb",
            keywords = "left handed lefty lefty mode right handed hand mirror alignment side layout thumb",
            checked = leftHanded,
        ),
        SettingEntry(
            SettingId.ForcePortrait, "Force portrait", SettingKind.Toggle, category = SettingsCategory.General,
            description = "Lock to portrait",
            keywords = "orientation rotate rotation landscape lock screen",
            checked = forcePortrait,
            unavailableReason = forcePortraitUnavailableReason,
        ),
        SettingEntry(
            SettingId.HiddenApps, "Hidden apps", SettingKind.Choice, category = SettingsCategory.General,
            subtitle = hiddenAppsSummary,
            description = "Left out of the drawer, search and history. Open this list to launch or unhide them, or unhide them all. The lock icon on the list sets a Device lock or a Custom PIN. It uses the drawer's grid size",
            keywords = "hidden hide apps unhide all show reset forgot drawer secret invisible lock pin screen lock biometric fingerprint face pattern password secure protect",
            aliases = "hidden lock pin",
            iconRes = R.drawable.ic_visibility_off,
        ),
    ))

    val cards = category(SettingsCategory.Cards, surfaceRows(SettingsCategory.Cards, SurfaceArea.Cards) + listOf(
        SettingEntry(
            SettingId.CardsNameTags, "Name tags", SettingKind.Toggle, category = SettingsCategory.Cards,
            description = "Show each name with its icon, on every screen whose Name tags are on Auto",
            keywords = "name tags labels names icons only default cards",
            checked = gridSettings.cardsLabels,
        ),
        SettingEntry(
            SettingId.IconPack, "Icon pack", SettingKind.Choice, category = SettingsCategory.Cards,
            subtitle = iconPackLabel,
            keywords = "icons theme appfilter system pack",
        ),
        SettingEntry(
            SettingId.IconShape, "Icon shape", SettingKind.Choice, category = SettingsCategory.Cards,
            subtitle = style.shape.label,
            keywords = "icons mask circle square squircle rounded teardrop random shape",
        ),
        SettingEntry(
            SettingId.ForceShape, "Force shape", SettingKind.Toggle, category = SettingsCategory.Cards,
            description = "Shape every icon",
            keywords = "icons shape adaptive mask clip non-adaptive icon pack",
            checked = style.force,
        ),
    ))

    val home = category(SettingsCategory.Home, surfaceRows(SettingsCategory.Home, SurfaceArea.Home) + listOf(
        SettingEntry(
            SettingId.HomeMode, "Home mode", SettingKind.Choice, category = SettingsCategory.Home,
            subtitle = homeModeLabel,
            description = "What sits above the search bar while you aren't typing. History shows your recent apps, contacts and shortcuts. Grid is a home page you set up yourself: search for something, then press, hold and drag it up there. Minimal shows just your dock and the search bar",
            keywords = "home screen page mode free arrange arrangement layout grid icons drag place pin desktop classic history minimal",
            iconRes = R.drawable.ic_home,
        ),
        grid(SettingsCategory.Home, GridSurface.Home, "Grid size"),
        nameTags(SettingsCategory.Home, GridSurface.Home),
    ))

    val history = category(SettingsCategory.History, listOf(
        grid(SettingsCategory.History, GridSurface.History, "History grid"),
        nameTags(SettingsCategory.History, GridSurface.History, "History tags"),
        SettingEntry(
            SettingId.AddNewApps, "Add new apps", SettingKind.Toggle, category = SettingsCategory.History,
            description = "When you install an app, it is put at the front of your history so you can open it right away. Updating or reinstalling an app that is already installed does not count. Hidden apps and apps excluded from history are never added",
            keywords = "history new apps installed install recent recents add",
            checked = addNewAppsToHistory,
        ),
        SettingEntry(
            SettingId.HistoryExcluded, "Excluded", SettingKind.Choice, category = SettingsCategory.History,
            subtitle = historyExcludedSummary,
            description = "These apps never return to history. Hiding an app also drops its history, and unhiding leaves this on if you set it",
            keywords = "history exclude excluded hide recent recents forget keep out",
            iconRes = R.drawable.ic_history,
        ),
        SettingEntry(
            SettingId.ResetHistory, "Reset", SettingKind.Action, category = SettingsCategory.History,
            description = "Clear recent items from history",
            keywords = "history reset clear recent recents",
            iconRes = R.drawable.ic_delete,
        ),
    ))

    val dock = category(SettingsCategory.Dock, surfaceRows(SettingsCategory.Dock, SurfaceArea.Dock) + listOf(
        grid(SettingsCategory.Dock, GridSurface.Dock, "Grid size"),
        nameTags(SettingsCategory.Dock, GridSurface.Dock),
        SettingEntry(
            SettingId.DockOrder, "Order", SettingKind.Choice, category = SettingsCategory.Dock,
            subtitle = dockOrderLabel,
            description = "Custom keeps the order you drag your favorites into. Recent puts the last opened first, and Most used the ones you open most. The first one is always the one nearest your thumb. Counts stay on this device, and Custom comes back as you left it",
            keywords = "dock favorites order sort sorting recent most used frequent custom arrange drag reorder",
            iconRes = R.drawable.ic_star,
        ),
    ))

    val search = category(SettingsCategory.Search, surfaceRows(SettingsCategory.Search, SurfaceArea.Search) + listOf(
        grid(SettingsCategory.Search, GridSurface.Results, "Grid size"),
        SettingEntry(
            SettingId.ExcludeFavorites, "Exclude favorites", SettingKind.Toggle, category = SettingsCategory.Search,
            description = "Leave your dock favorites out of the history that shows while you search",
            keywords = "history favorites dock show include hide exclude search",
            checked = excludeFavorites,
        ),
        nameTags(SettingsCategory.Search, GridSurface.Results),
        SettingEntry(
            SettingId.SearchApps, "Search apps", SettingKind.Choice, category = SettingsCategory.Search,
            subtitle = searchAppsSummary.ifEmpty { defaultSearchLabel },
            description = "Pick which apps the search apps bar offers. The starred one is the default search, used when the magnifier finds nothing",
            keywords = "search apps bar choose enabled shown browser music google youtube play store default search web duckduckgo bing brave wikipedia maps provider star",
            aliases = "default",
            iconRes = R.drawable.ic_search,
        ),
        SettingEntry(
            SettingId.Shortcuts, "App shortcuts", SettingKind.Choice, category = SettingsCategory.Search,
            subtitle = shortcutsSummary ?: ShortcutChoices.summary(shortcutsEnabled, shortcutsAccess, 0, 0),
            description = "Chats and actions inside apps. Open this page to turn shortcuts on or off, and to switch off single apps or single shortcuts. Off hides them everywhere without deleting links, favorites or home items",
            keywords = "search shortcuts discord dm chats actions link per app page switch hide",
            iconRes = R.drawable.ic_link,
        ),
        SettingEntry(
            SettingId.Contacts, "Contact info", SettingKind.Toggle, category = SettingsCategory.Search,
            description = "Find people by name",
            keywords = "search contacts people phone address book link",
            checked = contactsEnabled,
        ),
        SettingEntry(
            SettingId.DeviceSettings, "Device settings", SettingKind.Toggle, category = SettingsCategory.Search,
            description = "Find Android settings pages, like Wi-Fi or Battery, and open them from search",
            keywords = "search android system settings wifi bluetooth display battery storage security developer options pages",
            checked = deviceSettingsEnabled,
        ),
    ))

    // #160: tags and the folders they back live together under Organization.
    val organization = category(SettingsCategory.Organization, listOf(
        SettingEntry(
            SettingId.Tags, "Tags", SettingKind.Choice, category = SettingsCategory.Organization,
            subtitle = tagsSummary,
            description = "Create, rename and delete tags, and pick which apps have each one. Folders on Home are tags too: a folder shows every app that has its tag, so managing a tag here manages its folders. Search finds an app by its tags",
            keywords = "tags tag label group organize organise organisation organization categories edit apps find folders folder home",
            aliases = "tag tags folder folders organization organisation organize organise",
            iconRes = R.drawable.ic_label,
        ),
    ))

    val drawer = category(SettingsCategory.Drawer, surfaceRows(SettingsCategory.Drawer, SurfaceArea.Drawer) + listOf(
        grid(SettingsCategory.Drawer, GridSurface.Drawer, "Grid size"),
        SettingEntry(
            SettingId.DrawerExcludeFavorites, "Exclude favorites", SettingKind.Toggle, category = SettingsCategory.Drawer,
            description = "Leave your dock favorites out of the app drawer",
            keywords = "drawer favorites dock show include hide exclude all apps",
            checked = drawerExcludeFavorites,
        ),
        nameTags(SettingsCategory.Drawer, GridSurface.Drawer),
    ))

    val defaults = category(SettingsCategory.Defaults, listOf(
        SettingEntry(
            SettingId.DefaultCall, "Calls", SettingKind.Choice, category = SettingsCategory.Defaults,
            subtitle = callDefaultLabel,
            description = "The app a contact card's Call button opens without asking",
            keywords = "launcher defaults call calls phone dialer default app always whatsapp signal",
            iconRes = R.drawable.ic_call,
        ),
        SettingEntry(
            SettingId.DefaultMessage, "Messages", SettingKind.Choice, category = SettingsCategory.Defaults,
            subtitle = messageDefaultLabel,
            description = "The app a contact card's Message button opens without asking",
            keywords = "launcher defaults message messages sms text chat default app always whatsapp signal",
            iconRes = R.drawable.ic_sms,
        ),
        SettingEntry(
            SettingId.DefaultLauncher, "Set default launcher", SettingKind.Action, category = SettingsCategory.Defaults,
            subtitle = if (isDefaultLauncher) "Arcessa is your default" else "Make Arcessa your home app",
            keywords = "home launcher set default role system",
            iconRes = R.drawable.ic_home,
        ),
    ))

    val system = category(SettingsCategory.System, listOfNotNull(
        SettingEntry(
            SettingId.Reload, "Reload Arcessa", SettingKind.Action, category = SettingsCategory.System,
            description = "Fully restart Arcessa, for debugging",
            keywords = "reload restart force restart reboot refresh rescan apps icons debug system",
            iconRes = R.drawable.ic_refresh,
        ),
        // #136: hidden while the tutorials are temporarily disabled (kept for the rework).
        if (!com.psyberition.arcessa.data.TutorialStore.TUTORIAL_ENABLED) null else SettingEntry(
            SettingId.ReplayTutorial, "Replay tutorial", SettingKind.Action, category = SettingsCategory.System,
            description = "Show the basics tutorial again. You can skip it at any time",
            keywords = "replay tutorial tour basics introduction help guide system",
            iconRes = R.drawable.ic_info_outline,
        ),
        if (importExport) SettingEntry(
            SettingId.ImportExport, "Import / Export", SettingKind.Choice, category = SettingsCategory.System,
            description = "Save your settings to a file, or load them from one. Hidden apps and their PIN are never included",
            keywords = "import export backup restore save load file settings transfer move phone",
            iconRes = R.drawable.ic_open_in_new,
        ) else null,
        SettingEntry(
            SettingId.Updates, "Updates", SettingKind.Choice, category = SettingsCategory.System,
            subtitle = updatesSummary,
            keywords = "update updates upgrade new version release github auto check store play f-droid",
            iconRes = R.drawable.ic_refresh,
        ),
        SettingEntry(
            SettingId.SendFeedback, "Send feedback", SettingKind.Choice, category = SettingsCategory.System,
            description = "Report a bug on GitHub or send an email. Arcessa sends nothing itself: you see everything before you send it",
            keywords = "feedback bug report issue email contact help support problem github mail",
            iconRes = R.drawable.ic_mail,
        ),
        SettingEntry(
            SettingId.About, app.name, SettingKind.About, category = SettingsCategory.System,
            subtitle = "Version ${app.versionName}",
            keywords = "about info credits licenses version privacy source license donate system arcessa launcher",
            iconRes = R.drawable.ic_info,
        ),
        SettingEntry(
            SettingId.FactoryReset, "Restore factory defaults", SettingKind.Action, category = SettingsCategory.System,
            description = "Erase everything and start over like a fresh install",
            keywords = "factory reset restore defaults wipe clear erase all data customization history favorites tags",
            iconRes = R.drawable.ic_delete,
        ),
    ))

    return general + cards + home + history + dock + search + organization + drawer + defaults + system
}

/** The rows of one category, for browsing (no search): its header first (drawn at the bottom, #179), then its rows, item 1 first. */
fun settingsOf(all: List<SettingEntry>, category: SettingsCategory): List<SettingEntry> = all.filter { it.category == category }

/** Keeps the settings matching every word of [query] in title, subtitle, description or keywords. No headers when searching. */
fun filterSettings(all: List<SettingEntry>, query: String, categories: Set<SettingsCategory> = emptySet()): List<SettingEntry> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return all
    val hits = all.filter { entry ->
        entry.kind != SettingKind.Header && (categories.isEmpty() || entry.category in categories) && run {
            val haystack = "${entry.title} ${entry.subtitle.orEmpty()} ${entry.description.orEmpty()} ${entry.keywords}".lowercase()
            words.all { it in haystack }
        }
    }
    // Rows that name the typed word as an alias come first, so they are the top result.
    val (named, others) = hits.partition { entry ->
        val aliases = entry.aliases.lowercase().split(' ').filter { it.isNotEmpty() }
        aliases.isNotEmpty() && words.size == 1 && words[0] in aliases
    }
    return named + others
}

private val FullSpan: (SettingEntry) -> Boolean = { it.kind == SettingKind.Header }
private val GlyphSlot = CardIconSize

/** The settings list: the shared grid, packed, in one column (its [com.psyberition.arcessa.data.ScreenSpecs.settings]). */
@Composable
fun SettingsList(
    entries: List<SettingEntry>,
    handlers: SettingsHandlers,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    state: LazyListState = rememberLazyListState(),
    /** Settings is fixed at one column ([com.psyberition.arcessa.data.ScreenSpecs.settings]); 2 is kept for tests and previews. */
    columns: Int = 1,
    /** Search results: each row shows its category, faint, next to its info button. */
    showCategories: Boolean = false,
    /** Browsing (#179): tapping the category label opens the quick category switcher. Null leaves the label plain. */
    onCategoryLabel: (() -> Unit)? = null,
) {
    var infoId by remember { mutableStateOf<String?>(null) }
    SharedGrid(
        items = entries,
        key = { it.id },
        modifier = modifier,
        contentPadding = contentPadding,
        state = state,
        fullSpan = FullSpan,
        columns = columns.coerceIn(1, 2),
        alwaysOverscroll = true,
    ) { entry, iconOnRight, corners ->
        when {
            entry.kind == SettingKind.Header -> SectionHeader(entry.title, onCategoryLabel)
            else -> SettingCard(entry, iconOnRight, corners, showCategory = showCategories, onInfo = { infoId = entry.id }, onClick = { handlers.onClick(entry.id) }, handlers = handlers)
        }
    }
    val info = infoId?.let { id -> entries.firstOrNull { it.id == id && (it.description != null || it.unavailable) } }
    if (info != null) SettingInfoDialog(info) { infoId = null }
}

@Composable
private fun SectionHeader(title: String, onClick: (() -> Unit)? = null) {
    Text(
        text = title,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick == null) Modifier else Modifier
                    .clip(RoundedCornerShape(CardCornerRadius))
                    .clickable(onClickLabel = "Switch category", role = Role.Button, onClick = onClick)
                    .semantics { contentDescription = title + ", category. Switch category" },
            )
            .padding(horizontal = CardInnerHorizontalPadding)
            // Drawn at the bottom now (#179): a little room under it, toward the category dock.
            .padding(top = 2.dp, bottom = 10.dp),
        textAlign = LocalHandedness.current.textAlign,
        color = CardTextColor,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleLarge.copy(shadow = LabelShadow),
    )
}

/**
 * A settings card: same shape, padding and outer-glyph mirroring as an app card. The card shows the
 * title (and a short value line when the row has one). A row with a [SettingEntry.description] gets a
 * small info button at the trailing edge (leading when Left-handed); tapping it opens the description.
 */
@Composable
private fun SettingCard(
    entry: SettingEntry,
    glyphOnRight: Boolean,
    corners: CardCorners,
    onClick: () -> Unit,
    handlers: SettingsHandlers,
    onInfo: () -> Unit,
    showCategory: Boolean = false,
) {
    val surface = LocalSurface.current
    val shape = remember(corners) { corners.toShape() }
    val unavailable = entry.unavailable
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight(CardIconSize))
            .clip(shape)
            .surfaceFill(surface, shape)
            // A row this device can't support still answers a tap, with a toast saying why (see the handler).
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = false) { if (unavailable) disabled() }
            .alpha(if (unavailable) DisabledAlpha else 1f)
            .padding(horizontal = CardInnerHorizontalPadding, vertical = CardInnerVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val text: @Composable (Modifier, TextAlign) -> Unit = { m, align -> SettingText(entry, align, m, overline = showCategory) }
        val infoOnLeftSide = infoButtonOnLeft(glyphOnRight)
        val info: @Composable () -> Unit = {
            if (entry.description != null || unavailable) InfoButton(entry.title, onInfo)
        }
        // Opposite the glyph/switch, so mirrored two-column cards mirror their info buttons too.
        val infoOnLeft = infoButtonOnLeft(glyphOnRight)
        if (infoOnLeft) info()
        if (!glyphOnRight) {
            Glyph(entry, handlers, corners, outerRight = false)
            Spacer(Modifier.width(CardIconLabelSpacing))
        }
        text(Modifier.weight(1f), if (glyphOnRight) TextAlign.End else TextAlign.Start)
        if (glyphOnRight) {
            Spacer(Modifier.width(CardIconLabelSpacing))
            Glyph(entry, handlers, corners, outerRight = true)
        }
        if (!infoOnLeft) info()
    }
}

/**
 * Whether a settings card's info button goes on the left edge. The glyph or switch sits on the
 * card's outer edge: left column left, right column right, and full-width cards (single column or
 * a lone card) follow the handedness. All of that is already folded into [glyphOnRight] by the grid,
 * so the info button simply takes the other side. Rows without a switch use the same side.
 */
internal fun infoButtonOnLeft(glyphOnRight: Boolean): Boolean = glyphOnRight

/** The small outlined info icon that opens a setting's description. */
@Composable
internal fun InfoButton(title: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 32.dp, height = 44.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "About $title", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_info_outline),
            contentDescription = "About $title",
            colorFilter = ColorFilter.tint(LocalSurface.current.contentMuted),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Shows a setting's title and full description, in the style of the other dialogs. */
/** How much a setting is faded when this device can't support it. */
internal const val DisabledAlpha = 0.4f

/** The text of a setting's info panel: the description, preceded by the "disabled" note when the device can't support it. */
internal fun settingInfoText(description: String?, unavailableReason: String?, prefix: String = SettingAvailability.DISABLED_PREFIX): String {
    val note = unavailableReason?.let { prefix + ".\n" + it }
    return listOfNotNull(note, description?.takeIf { it.isNotEmpty() }).joinToString("\n\n")
}

@Composable
private fun SettingInfoDialog(entry: SettingEntry, onDismiss: () -> Unit) {
    LauncherDialog(onDismiss) {
        DialogTitle(entry.title)
        Text(
            text = settingInfoText(entry.description, entry.unavailableReason, entry.unavailablePrefix),
            modifier = Modifier.padding(horizontal = 24.dp),
            color = LocalSurface.current.contentMuted,
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, LocalHandedness.current.horizontalAlignment),
        ) {
            PillButton("Close", onDismiss, primary = true)
        }
    }
}

@Composable
private fun SettingText(entry: SettingEntry, align: TextAlign, modifier: Modifier = Modifier, overline: Boolean = false) {
    val surface = LocalSurface.current
    val value = entry.subtitle?.takeIf { it.isNotEmpty() }
    Column(modifier) {
        // #105: a search result names its category in a small overline above the label.
        if (overline) {
            Text(
                text = entry.category.label,
                modifier = Modifier.fillMaxWidth(),
                color = surface.contentMuted.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelSmall.copy(shadow = surface.contentShadow),
                textAlign = align,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = entry.title,
            modifier = Modifier.fillMaxWidth(),
            color = surface.content,
            style = MaterialTheme.typography.bodyLarge.copy(
                shadow = surface.contentShadow,
                textDecoration = if (entry.unavailable) TextDecoration.LineThrough else null,
            ),
            textAlign = align,
            // A row with a value line keeps the title on one line so both fit the card height.
            maxLines = if (value == null) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (value != null) {
            Text(
                text = value,
                modifier = Modifier.fillMaxWidth(),
                color = surface.contentMuted,
                style = MaterialTheme.typography.bodySmall.copy(shadow = surface.contentShadow),
                textAlign = align,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The outer-edge control of a card: its glyph or a switch. */
@Composable
private fun Glyph(entry: SettingEntry, handlers: SettingsHandlers, corners: CardCorners? = null, outerRight: Boolean = true) {
    val align = if (entry.kind == SettingKind.Toggle) (if (outerRight) Alignment.CenterEnd else Alignment.CenterStart) else Alignment.Center
    Box(Modifier.size(GlyphSlot), contentAlignment = align) {
        when (entry.kind) {
            SettingKind.Toggle -> if (entry.tri) {
                TriToggle(
                    value = entry.triValue,
                    onSelect = { handlers.onTri(entry.id, it) },
                    corners = corners,
                    outerRight = outerRight,
                    enabled = !entry.unavailable,
                    onDisabled = { handlers.onClick(entry.id) },
                )
            } else {
                MiniSwitch(entry.checked, corners, outerRight)
            }
            else -> entry.iconRes?.let { WhiteIcon(it) }
        }
    }
}

@Composable
private fun WhiteIcon(res: Int, size: androidx.compose.ui.unit.Dp = 26.dp) {
    Image(
        painter = painterResource(res),
        contentDescription = null,
        colorFilter = ColorFilter.tint(LocalSurface.current.content),
        modifier = Modifier.size(size),
    )
}

@Composable
internal fun MiniSwitch(checked: Boolean, corners: CardCorners? = null, outerRight: Boolean = true) {
    val surface = LocalSurface.current
    val track by animateColorAsState(if (checked) surface.content.copy(alpha = 0.92f) else surface.content.copy(alpha = 0.28f))
    // The on-thumb is the opposite of the content colour, so it stands out on the on-track.
    val thumb by animateColorAsState(if (checked) (if (surface.light) Color.White else SwitchInk) else surface.content)
    val x by animateDpAsState(if (checked) 18.dp else 0.dp)
    Box(
        Modifier
            .size(width = 42.dp, height = SwitchTrackHeight)
            .clip(switchShape(corners, outerRight, SwitchTrackHeight))
            .background(track)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(SwitchThumbSize)
                .clip(switchShape(corners, outerRight, SwitchThumbSize))
                .background(thumb),
        )
    }
}

internal val SwitchTrackHeight = 24.dp
internal val SwitchThumbSize = 18.dp

/**
 * A toggle's track (or thumb) shape: the corners on the card's outer edge copy that card's corner radii
 * (large where the card is rounded, small where it meets a neighbour), scaled to the switch's height; the
 * inner side stays fully round. With no [corners] (outside a grouped card) it is a pill.
 */
internal fun switchShape(corners: CardCorners?, outerRight: Boolean, height: Dp): Shape {
    if (corners == null) return CircleShape
    val round = height / 2
    val scale = height / SwitchTrackHeight
    fun outer(large: Boolean): Dp = ((if (large) CardCornerRadius else CardInnerCornerRadius) * scale).coerceAtMost(round)
    return if (outerRight) {
        AbsoluteRoundedCornerShape(topLeft = round, topRight = outer(corners.topRight), bottomRight = outer(corners.bottomRight), bottomLeft = round)
    } else {
        AbsoluteRoundedCornerShape(topLeft = outer(corners.topLeft), topRight = round, bottomRight = round, bottomLeft = outer(corners.bottomLeft))
    }
}

/** Page index of [category] in the Settings pager, or -1. */
internal fun settingsCategoryPage(category: SettingsCategory): Int =
    SettingsCategory.entries.indexOf(category)

/**
 * Adjacent category jumps animate smoothly; jumping 2+ pages snaps straight to the target
 * so intermediate pages can never settle or pre-jump (#195).
 */
internal fun settingsPagerUsesAnimation(fromPage: Int, toPage: Int): Boolean =
    abs(toPage - fromPage) <= 1

/**
 * Single entry point for moving the Settings category pager to [target] (#195).
 */
internal suspend fun jumpSettingsPager(pager: PagerState, target: Int) {
    if (target !in SettingsCategory.entries.indices) return
    if (settingsPagerUsesAnimation(pager.currentPage, target) &&
        settingsPagerUsesAnimation(pager.settledPage, target)
    ) {
        pager.animateScrollToPage(target)
    } else {
        pager.scrollToPage(target)
    }
}

/**
 * The Settings category pager (#104, #109, #195).
 *
 * [modifier] (including [Modifier.edgeFrost]) is applied ONCE to the pager itself, never to
 * individual pages, because [Modifier.edgeFrost] owns a single graphics layer.
 */
@Composable
internal fun SettingsBrowsePager(
    all: List<SettingEntry>,
    handlers: SettingsHandlers,
    pager: PagerState,
    categoryListStates: Map<String, LazyListState>,
    leftHanded: Boolean,
    columns: Int,
    contentPadding: PaddingValues,
    onCategoryLabel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val categories = SettingsCategory.entries
    HorizontalPager(
        state = pager,
        modifier = modifier,
        reverseLayout = HandOrder.mirrored(leftHanded),
        beyondViewportPageCount = 1,
        key = { categories[it].id },
    ) { page ->
        val category = categories[page]
        val entries = remember(all, category) { settingsOf(all, category) }
        SettingsList(
            entries = entries,
            handlers = handlers,
            state = categoryListStates.getValue(category.id),
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            columns = columns,
            onCategoryLabel = onCategoryLabel,
        )
    }
}

/**
 * Each Settings category's own list state, saved by category id so scroll positions survive
 * recreation such as rotation (#180, #195). Changing the search query returns every list to its start.
 */
@Composable
internal fun rememberSettingsCategoryListStates(query: String, searchState: LazyListState): Map<String, LazyListState> {
    val created = LinkedHashMap<String, LazyListState>()
    for (category in SettingsCategory.entries) {
        created[category.id] = rememberSaveable(saver = LazyListState.Saver, key = "SettingsList/" + category.id) {
            LazyListState()
        }
    }
    val states: Map<String, LazyListState> = remember { created }
    // Saved too, so restoring the screen doesn't reset the restored scroll positions.
    var previousQuery by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (previousQuery != query) {
            // Reset lists that aren't laid out too; scrollToItem would wait for their first layout.
            searchState.requestScrollToItem(0)
            states.values.forEach { it.requestScrollToItem(0) }
            previousQuery = query
        }
    }
    return states
}
