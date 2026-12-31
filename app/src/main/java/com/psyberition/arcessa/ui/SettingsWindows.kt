package com.psyberition.arcessa.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.core.content.ContextCompat
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.AreaStyle
import com.psyberition.arcessa.data.CategoryDock
import com.psyberition.arcessa.data.GridCardState
import com.psyberition.arcessa.data.IconShaper
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.data.GridPicker
import com.psyberition.arcessa.data.GridSpec
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.SettingAvailability
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.data.SurfaceArea
import com.psyberition.arcessa.data.SurfaceAreas
import com.psyberition.arcessa.data.SurfaceStyle
import com.psyberition.arcessa.data.TypedCount
import com.psyberition.arcessa.update.Distribution

/** The category dock's icons: the size of the dock's app icons, Large icons included (#86, #135). */
private fun categoryIconSize(iconStyle: IconStyle): Dp = if (iconStyle.large) CardIconSizeLarge else CardIconSize

/** Gap between category buttons: the gap between dock cards. */
private val CategoryGap = CardSpacing
/** The strip the category dock's page dots used to take under its buttons. */
private val DotsHeight = 10.dp

/**
 * The category dock's height: the buttons (a dock row's height) and a little room over them. Its page dots sit
 * in the gap under it, between the dock and the search bar (#149).
 */
@Composable
fun categoryDockHeight(iconStyle: IconStyle): Dp = dockRowHeight(categoryIconSize(iconStyle), false) + 4.dp

/**
 * The gap under the category dock: the usual [DockGap] plus the strip its page dots left, so the buttons stay
 * where they were and the dots sit centred between the buttons and the search bar (#149).
 */
internal val CategoryDockGap = DockGap + DotsHeight

/**
 * The category dock above the Settings search bar: buttons sized like the dock's app cards, as many per
 * page as fit one dock row (5 on a phone, so 5 + 4),
 * the rest on further pages (Defaults and System always on the last), each page aligned to the thumb
 * corner with item 1 nearest the thumb ([HandOrder]). [pager] is kept by the Settings screen, which draws the
 * page dots in the gap under the dock ([CategoryDockDots]). [dots] gets the page count and the current page
 * whenever they change. [selected] are drawn
 * highlighted: the category being browsed, or the filters of an active search.
 */
@Composable
fun CategoryDockBar(
    selected: Set<SettingsCategory>,
    onTap: (SettingsCategory) -> Unit,
    focus: SettingsCategory?,
    pager: PagerState,
    dots: CategoryDockDotsState,
    iconStyle: IconStyle = IconStyle(),
    modifier: Modifier = Modifier,
) {
    val leftHanded = LocalHandedness.current == Handedness.Left
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = SearchBarSideMargin)) {
        val width = with(density) { maxWidth.toPx() }
        val gap = with(density) { CategoryGap.toPx() }
        val screenWidthDp = maxWidth.value + SearchBarSideMargin.value * 2
        val iconDp = categoryIconSize(iconStyle).value
        val pages = remember(screenWidthDp, iconDp) { CategoryDock.pages(CategoryDock.perPage(screenWidthDp, iconDp)) }
        val buttonHeight = dockRowHeight(categoryIconSize(iconStyle), false)
        val buttonWidth = with(density) { CategoryDock.buttonWidth(width, gap, pages).toDp() }
        val currentPage = pager.currentPage
        SideEffect {
            dots.count = pages.size
            dots.current = currentPage
        }
        LaunchedEffect(focus, pages) {
            if (focus != null) pager.animateScrollToPage(CategoryDock.pageOf(pages, focus))
        }
        HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(buttonHeight), reverseLayout = !leftHanded) { index ->
                val page = pages[index]
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CategoryGap, if (leftHanded) Alignment.Start else Alignment.End),
                ) {
                    for (category in HandOrder.arrange(page, leftHanded)) {
                        CategoryButton(category, category in selected, buttonWidth, buttonHeight, iconStyle) { onTap(category) }
                    }
                }
            }
    }
}

/** The category dock's pages and current page, shared with its dots under the dock (#149). */
class CategoryDockDotsState {
    var count by mutableIntStateOf(1)
    var current by mutableIntStateOf(0)
}

@Composable
fun rememberCategoryDockPager(dots: CategoryDockDotsState): PagerState = rememberPagerState { dots.count.coerceAtLeast(1) }

/**
 * The category dock's page dots, in the gap between the dock and the Settings search bar on the thumb's side
 * (#149). Nothing is drawn with a single page; the gap stays either way.
 */
@Composable
fun CategoryDockDots(dots: CategoryDockDotsState, modifier: Modifier = Modifier) {
    val leftHanded = LocalHandedness.current == Handedness.Left
    if (dots.count > 1) {
        val surface = LocalSurface.current
        Row(
            modifier.fillMaxWidth().padding(horizontal = SearchBarSideMargin),
            horizontalArrangement = Arrangement.spacedBy(6.dp, if (pageIndicatorOnLeft(leftHanded)) Alignment.Start else Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Dots run from the thumb side, like the pages.
            for (i in HandOrder.arrange((0 until dots.count).toList(), leftHanded)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(surface.content.copy(alpha = if (i == dots.current) 0.9f else 0.3f)))
            }
        }
    }
}

@Composable
private fun CategoryButton(category: SettingsCategory, selected: Boolean, width: Dp, buttonHeight: Dp, iconStyle: IconStyle, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val iconSize = categoryIconSize(iconStyle)
    // Drawn by the app icon renderer, so the Icon shape (and Adaptive's glyph-only System shape) apply as on app cards.
    val icon = remember(category, iconStyle, density.density) {
        val sizePx = with(density) { iconSize.roundToPx() }
        ContextCompat.getDrawable(context, categoryIconRes(category))?.let {
            runCatching { IconShaper(context.resources).render(it, sizePx, iconStyle, category.ordinal) }.getOrNull()
        }
    }
    // The card background choice (Surface style, Adaptive, Custom color, ...), as on app cards.
    val card = cardFill(icon)
    val shape = RoundedCornerShape(CardCornerRadius)
    Box(
        Modifier
            .size(width = width, height = buttonHeight)
            .selectedAccent(selected, shape)
            .clip(shape)
            .cardSurface(card.fill, shape, card.border)
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = category.label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) Image(bitmap = icon.image, contentDescription = null, modifier = Modifier.size(iconSize))
    }
}

/** The category's colourful adaptive icon (#119). */
internal fun categoryIconRes(category: SettingsCategory): Int = when (category) {
    SettingsCategory.General -> R.drawable.ic_cat_general
    SettingsCategory.Cards -> R.drawable.ic_cat_cards
    SettingsCategory.Home -> R.drawable.ic_cat_home
    SettingsCategory.History -> R.drawable.ic_cat_history
    SettingsCategory.Dock -> R.drawable.ic_cat_dock
    SettingsCategory.Search -> R.drawable.ic_cat_search
    SettingsCategory.Organization -> R.drawable.ic_cat_organization
    SettingsCategory.Drawer -> R.drawable.ic_cat_drawer
    SettingsCategory.Defaults -> R.drawable.ic_cat_defaults
    SettingsCategory.System -> R.drawable.ic_cat_system
}

/**
 * A Surface style row's context window: General offers Dark, Transparent, For you and Custom; every
 * other row adds Auto (follow General), and Cards adds Adaptive. Custom shows a colour picker for this row.
 */
@Composable
fun SurfaceStyleWindow(
    area: SurfaceArea?,
    selected: AreaStyle,
    customColor: Int,
    onSelect: (AreaStyle) -> Unit,
    onColor: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = if (area == null) "Surface style" else area.label + " surface style"
    SettingsDialogFrame(title = title, onDismiss = onDismiss) {
        for (option in SurfaceAreas.options(area)) {
            val unavailable = if (option == AreaStyle.ForYou) SettingAvailability.forYouStyleUnavailableReason(Build.VERSION.SDK_INT) else null
            DialogOptionRow(
                option.label,
                option == selected,
                { if (unavailable == null) onSelect(option) },
                unavailableReason = unavailable,
                subtitle = option.description,
            ) { StyleSwatch(option, customColor) }
        }
        if (selected == AreaStyle.Custom) CustomColorPicker(customColor, enabled = true, onColor = onColor)
    }
}

@Composable
private fun StyleSwatch(option: AreaStyle, customColor: Int) {
    val general = LocalSurface.current
    val palette = when (option) {
        AreaStyle.Auto, AreaStyle.Adaptive -> general
        AreaStyle.Custom -> customSurfacePalette(customColor)
        else -> rememberSurfacePalette(option.style ?: SurfaceStyle.Dark)
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(28.dp).clip(shape).background(palette.fill).border(1.dp, general.content.copy(alpha = 0.3f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (option == AreaStyle.Auto) Text("A", color = palette.content, style = MaterialTheme.typography.labelMedium)
    }
}

/** A screen's Name tags: Auto (follow Cards), On or Off. */
@Composable
fun NameTagsWindow(title: String, choice: Boolean?, cardsDefault: Boolean, onSelect: (Boolean?) -> Unit, onDismiss: () -> Unit) {
    SettingsDialogFrame(title = title, onDismiss = onDismiss) {
        val options = listOf<Pair<Boolean?, String>>(null to "Auto", true to "On", false to "Off")
        for ((value, label) in options) {
            DialogOptionRow(
                label,
                value == choice,
                { onSelect(value) },
                subtitle = if (value == null) "Follow Cards (" + (if (cardsDefault) "on" else "off") + ")" else null,
            ) {}
        }
    }
}

/**
 * A grid size row's context window: the phone mockup with its column (and row) wheels, as on the
 * old in-list card, titled for the screen. Tapping the "Columns" or "Rows" value above the wheels lets
 * you type a count from 1 to 12. [extra] sits under the wheels (the dock's Dynamic toggle).
 */
@Composable
fun GridSizeWindow(
    entry: SettingEntry,
    state: GridCardState,
    onChange: (GridSpec) -> Unit,
    onDismiss: () -> Unit,
    wheelsEnabled: Boolean = true,
    onWheelsBlocked: () -> Unit = {},
    extra: (@Composable () -> Unit)? = null,
) {
    var typing by rememberSaveable { mutableStateOf<String?>(null) }
    val iconOnRight = LocalHandedness.current != Handedness.Left
    SettingsDialogFrame(title = state.surface.label + " grid size", onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            val surface = LocalSurface.current
            Text(
                "Columns: " + (state.columns?.toString() ?: "Auto"),
                color = surface.content,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (wheelsEnabled) typing = "columns" else onWheelsBlocked() }.padding(6.dp),
            )
            if (state.rowsChoosable) {
                Text("  ·  ", color = surface.contentMuted, modifier = Modifier.padding(vertical = 6.dp))
                Text(
                    "Rows: " + (state.rows?.toString() ?: "Auto"),
                    color = surface.content,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { if (wheelsEnabled) typing = "rows" else onWheelsBlocked() }.padding(6.dp),
                )
            }
        }
        Box {
            Box(Modifier.alpha(if (wheelsEnabled) 1f else DisabledAlpha)) {
                GridSizeCard(
                    entry = entry.copy(description = null, title = GridPicker.valueLabel(state)),
                    state = state,
                    iconOnRight = iconOnRight,
                    corners = CardCorners.All,
                    onChange = { if (wheelsEnabled) onChange(it) },
                    onInfo = {},
                )
            }
            if (!wheelsEnabled) {
                // Faded and disabled: a tap anywhere on the wheels says why.
                Box(
                    Modifier.matchParentSize().clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = onWheelsBlocked,
                    ),
                )
            }
        }
        extra?.invoke()
    }
    val axis = typing
    if (axis != null) {
        TypedCountDialog(
            title = if (axis == "rows") "Rows" else "Columns",
            current = if (axis == "rows") state.rows else state.columns,
            onSave = { n ->
                onChange(if (axis == "rows") state.spec(rows = n) else state.spec(columns = n))
                typing = null
            },
            onDismiss = { typing = null },
        )
    }
}

/** Type a count from 1 to 12, or tap Auto. */
@Composable
private fun TypedCountDialog(title: String, current: Int?, onSave: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(current?.toString().orEmpty()) }
    val parsed = TypedCount.parse(text)
    val invalid = text.isNotEmpty() && parsed == null
    val context = LocalContext.current
    LauncherDialog(onDismiss) {
        DialogTitle(title)
        Column(Modifier.padding(horizontal = 24.dp)) {
            DialogTextField(
                value = text,
                onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) text = it },
                hint = "1 to " + TypedCount.MAX,
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                onDone = { parsed?.let(onSave) },
            )
            Spacer(Modifier.size(8.dp))
            Text(
                if (invalid) "Enter a number from 1 to " + TypedCount.MAX + "." else "The screen draws as many as fit.",
                color = if (invalid) androidx.compose.ui.graphics.Color(0xFFE57373) else LocalSurface.current.contentMuted,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, LocalHandedness.current.horizontalAlignment),
        ) {
            PillButton("Auto", { onSave(null) })
            PillButton("Cancel", onDismiss)
            PillButton(
                "Save",
                { parsed?.let(onSave) },
                primary = true,
                enabled = parsed != null,
                // Disabled while the typed count isn't 1 to 12: a tap says why instead of doing nothing.
                onDisabledClick = {
                    Toast.makeText(context, "Enter a number from 1 to " + TypedCount.MAX + ".", Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}

/** General > Wallpaper: one menu for a photo from the gallery or the system picker. */
@Composable
fun WallpaperWindow(onGallery: () -> Unit, onSystem: () -> Unit, onDismiss: () -> Unit) {
    SettingsDialogFrame(title = "Wallpaper", onDismiss = onDismiss) {
        ActionRow(R.drawable.ic_image, "Pick from gallery", onClick = onGallery)
        ActionRow(R.drawable.ic_open_in_new, "System wallpaper picker", onClick = onSystem)
    }
}

/**
 * System > Updates: the version, where updates come from, and (GitHub build) the updater's own rows,
 * such as Check for updates and the auto-check toggle. Store builds say updates come through the store.
 */
@Composable
fun UpdatesWindow(app: AppInfo, rows: List<SettingEntry>, onRow: (String) -> Unit, onStorePage: () -> Unit, onDismiss: () -> Unit) {
    SettingsDialogFrame(title = "Updates", onDismiss = onDismiss) {
        DialogNote("Version " + app.versionName + " (build " + app.versionCode + ")  ·  " + Distribution.NAME + " build")
        val actionable = rows.filter { it.kind != SettingKind.Header }
        if (actionable.isEmpty()) {
            DialogNote(Distribution.UPDATE_NOTE)
        } else {
            for (row in actionable) {
                when (row.kind) {
                    SettingKind.Toggle -> DialogOptionRow(row.title, false, { onRow(row.id) }, trailing = { MiniSwitch(row.checked) }, subtitle = row.description) {}
                    else -> DialogOptionRow(row.title, false, { onRow(row.id) }, subtitle = row.subtitle) {
                        row.iconRes?.let { Image(painterResource(it), null, colorFilter = ColorFilter.tint(LocalSurface.current.content), modifier = Modifier.size(24.dp)) }
                    }
                }
            }
        }
        // The store page this build came from or is updated through (#85).
        val storePage = rememberStorePage()
        ActionRow(R.drawable.ic_open_in_new, storePage.label, onClick = onStorePage)
    }
}

/** The store page this build links to (#85); the GitHub build asks the package manager who installed it. */
@Composable
private fun rememberStorePage(): com.psyberition.arcessa.data.StorePage {
    val context = LocalContext.current
    return remember(context) {
        val installer = if (com.psyberition.arcessa.data.StoreLink.usesInstaller(Distribution.NAME)) installingPackage(context) else null
        com.psyberition.arcessa.data.StoreLink.page(Distribution.NAME, installer)
    }
}

/** The package that installed this app, or null when unknown (for example sideloaded by hand). */
internal fun installingPackage(context: android.content.Context): String? = runCatching {
    val pm = context.packageManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        pm.getInstallSourceInfo(context.packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        pm.getInstallerPackageName(context.packageName)
    }
}.getOrNull()

/** System > Send feedback (#76): a bug report on GitHub or an email. Nothing is sent by the app itself. */
@Composable
fun FeedbackWindow(onBug: () -> Unit, onEmail: () -> Unit, onDismiss: () -> Unit) {
    SettingsDialogFrame(title = "Send feedback", onDismiss = onDismiss) {
        DialogNote("Arcessa sends nothing by itself. Both open with your version and device filled in, so you can check everything before you send it.")
        ActionRow(R.drawable.ic_open_in_new, "Report a bug on GitHub", onClick = onBug)
        ActionRow(R.drawable.ic_mail, "Email the developer", onClick = onEmail)
    }
}

/** A plain centered caption used in windows. */
@Composable
internal fun WindowCaption(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = LocalSurface.current.contentMuted,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
    )
}

/** The steps of the Import / Export window (#72). */
enum class ImportExportStep { Notice, Menu, ConfirmImport }

/**
 * System > Import / Export (#72). The first time it opens, a security notice says hidden apps and their PIN
 * aren't included, with a "Don't show again" option. Then Export and Import, which hand off to the system
 * file picker, and a confirmation before an import replaces the current settings. Buttons sit on the thumb
 * side, the main one nearest the thumb, in [HandOrder] order.
 */
@Composable
fun ImportExportWindow(
    step: ImportExportStep,
    onNoticeContinue: (dontShowAgain: Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = when (step) {
        ImportExportStep.Notice -> "Before you import or export"
        ImportExportStep.Menu -> "Import / Export"
        ImportExportStep.ConfirmImport -> "Import settings?"
    }
    SettingsDialogFrame(title = title, onDismiss = onDismiss) {
        when (step) {
            ImportExportStep.Notice -> {
                var dontShowAgain by rememberSaveable { mutableStateOf(false) }
                DialogNote(
                    "Exported files never include your hidden apps or their PIN, and importing never changes them. " +
                        "Everything else in Settings, including custom names and tags, is saved to the file, so keep it somewhere you trust.",
                )
                DialogOptionRow("Don't show again", false, { dontShowAgain = !dontShowAgain }, trailing = { MiniSwitch(dontShowAgain) }) {}
                HandedButtons(primary = "Continue", onPrimary = { onNoticeContinue(dontShowAgain) }, secondary = "Cancel", onSecondary = onDismiss)
            }
            ImportExportStep.Menu -> {
                DialogNote("Export saves your settings to a file you choose. Import updates your settings with the ones in the file. Anything not in the file stays as it is.")
                ActionRow(R.drawable.ic_open_in_new, "Export settings", onClick = onExport)
                ActionRow(R.drawable.ic_settings, "Import settings", onClick = onImport)
            }
            ImportExportStep.ConfirmImport -> {
                DialogNote("Import updates your settings with the ones in the file. Anything not in the file stays as it is. Hidden apps and their PIN stay as they are. Arcessa restarts afterwards.")
                HandedButtons(primary = "Import", onPrimary = onConfirmImport, secondary = "Cancel", onSecondary = onDismiss)
            }
        }
    }
}

/** A primary and a secondary button on the thumb side, the primary nearest the thumb ([HandOrder]). */
@Composable
private fun HandedButtons(primary: String, onPrimary: () -> Unit, secondary: String, onSecondary: () -> Unit) {
    val leftHanded = LocalHandedness.current == Handedness.Left
    val buttons: List<@Composable () -> Unit> = listOf(
        { PillButton(primary, onPrimary, primary = true) },
        { PillButton(secondary, onSecondary) },
    )
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, LocalHandedness.current.horizontalAlignment),
    ) {
        for (button in HandOrder.arrange(buttons, leftHanded)) button()
    }
}

/** Dock > Grid size > Dynamic (#74): cards adapt their width to the number of favorites, and the wheels step aside. */
@Composable
fun DynamicDockToggle(on: Boolean, onToggle: () -> Unit) {
    DialogOptionRow(
        "Dynamic",
        false,
        onToggle,
        trailing = { MiniSwitch(on) },
        subtitle = "Cards share the dock's width, however many favorites you have",
    ) {}
}

/**
 * The quick category switcher (#179): opened by tapping the category label at the bottom of a browsed
 * Settings category. A text list of every Settings category in dock order; the current one is
 * highlighted, and tapping one jumps straight to it. Back and a tap outside close it.
 */
@Composable
fun CategorySwitcherWindow(current: SettingsCategory, onSelect: (SettingsCategory) -> Unit, onDismiss: () -> Unit) {
    SettingsDialogFrame(title = "Categories", onDismiss = onDismiss) {
        for (category in SettingsCategory.entries) {
            CategorySwitcherRow(category, selected = category == current) { onSelect(category) }
        }
    }
}

/** One text row of [CategorySwitcherWindow], following the handedness like the other dialog rows. */
@Composable
private fun CategorySwitcherRow(category: SettingsCategory, selected: Boolean, onClick: () -> Unit) {
    val surface = LocalSurface.current
    val rowShape = RoundedCornerShape(CardCornerRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .then(if (selected) Modifier.background(surface.selected) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = category.label,
            modifier = Modifier.weight(1f),
            textAlign = LocalHandedness.current.textAlign,
            color = surface.content,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (selected) {
            Spacer(Modifier.width(16.dp))
            Image(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = "Current category",
                colorFilter = ColorFilter.tint(surface.content),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
