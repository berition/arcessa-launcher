package com.psyberition.arcessa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.SettingAvailability
import com.psyberition.arcessa.data.ShortcutChoices
import com.psyberition.arcessa.data.ShortcutEntry
import com.psyberition.arcessa.data.SlotMetrics
import com.psyberition.arcessa.data.ShortcutGroup

/** One line of the Shortcuts page, in logical order: the first is at the bottom (see [SharedGrid]). */
private sealed interface ShortcutLine {
    val key: String

    class App(val group: ShortcutGroup<ShortcutEntry>, val expanded: Boolean) : ShortcutLine {
        override val key get() = "app:${group.appKey}"
    }

    class Item(val entry: ShortcutEntry, val appKey: String) : ShortcutLine {
        override val key get() = entry.key
    }
}

/**
 * Settings > App shortcuts: the global switch in the top corner (placed like the lock on the Hidden apps page),
 * and under it one row per app that publishes shortcuts, with its own switch and an expander for its shortcuts.
 * Off hides things; nothing is deleted. Search filters apps and shortcuts by name.
 */
@Composable
fun ShortcutsScreen(
    viewModel: AppListViewModel,
    searchBarHeight: Dp,
    onToggleGlobal: () -> Unit,
    onBack: () -> Unit,
) {
    val globalOn by viewModel.shortcutsEnabled.collectAsState()
    val hasAccess by viewModel.shortcutsAccess.collectAsState()
    val all by viewModel.allShortcuts.collectAsState()
    val choices by viewModel.shortcutChoices.collectAsState()
    val iconEpoch by viewModel.iconEpoch.collectAsState()
    // "Large icons" scales this page's icons like the grid's, and the app rows grow to fit.
    val iconStyle by viewModel.iconStyle.collectAsState()
    val large = iconStyle.large
    fun scaled(base: Dp) = SlotMetrics.largeScaled(base.value, large, CardIconSize.value, CardIconSizeLarge.value).dp
    var query by rememberSaveable { mutableStateOf("") }
    var expandedKeys by rememberSaveable { mutableStateOf(listOf<String>()) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val leftHanded = LocalHandedness.current == Handedness.Left
    val surface = LocalSurface.current

    // The list is read while this page is open, even with the global switch off: it is shown disabled then.
    DisposableEffect(viewModel) {
        viewModel.setBrowsingShortcuts(true)
        onDispose { viewModel.setBrowsingShortcuts(false) }
    }
    val back = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        onBack()
    }
    BackHandler(onBack = back)

    val unavailable = SettingAvailability.shortcutsUnavailableReason(hasAccess)
    val searching = query.isNotBlank()
    val lines = remember(all, choices, query, expandedKeys) {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        fun matches(text: String) = words.all { it in text.lowercase() }
        val lines = ArrayList<ShortcutLine>()
        for (group in ShortcutChoices.groupByApp(all, { ShortcutChoices.appKeyOf(it.key) ?: it.packageName }, { it.appLabel }, { it.label })) {
            val appMatches = !searching || matches(group.appLabel)
            val shown = if (appMatches) group.items else group.items.filter { matches(it.label + " " + group.appLabel) }
            if (shown.isEmpty() && !appMatches) continue
            // A search opens the apps that match only through a shortcut, so the hit is visible.
            val expanded = group.appKey in expandedKeys || (searching && !appMatches)
            lines += ShortcutLine.App(ShortcutGroup(group.appKey, group.appLabel, shown), expanded)
            if (expanded) shown.forEach { lines += ShortcutLine.Item(it, group.appKey) }
        }
        lines.toList()
    }

    val listState = rememberLazyListState()
    ListPageFrame(
        searchBarHeight = searchBarHeight,
        scrollState = listState,
        bottomBar = {
            BottomBar(
                query = query,
                onQueryChange = { query = it },
                hint = "Search shortcuts",
                buttonDescription = "Back",
                onButton = back,
                idleIcon = { RoundButtonGlyph(R.drawable.ic_back) },
                onSearch = { focusManager.clearFocus(force = true); keyboard?.hide() },
                searchDescription = "Search shortcuts",
            )
        },
    ) { frost, padding ->
        Box(Modifier.fillMaxSize()) {
            // The shared grid, packed, in one column like Settings. A collapsed app is its own card; an expanded
            // app and its shortcuts form one grouped (segmented) list with the grouped-card corners of Settings.
            val groupCorners = remember(lines) { lines.map { it.key }.zip(shortcutGroupCorners(lines.map { line -> (line as? ShortcutLine.App)?.takeIf { it.expanded }?.group?.appKey ?: (line as? ShortcutLine.Item)?.appKey })).toMap() }
            SharedGrid(
                items = lines,
                key = { it.key },
                modifier = frost,
                state = listState,
                columns = 1,
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding() + ShortcutTopClearance,
                    bottom = padding.calculateBottomPadding(),
                ),
            ) { line, _, _ ->
                    val corners = groupCorners.getValue(line.key)
                    when (line) {
                        is ShortcutLine.App -> {
                            val appOn = choices.isAppOn(line.group.appKey)
                            val first = line.group.items.firstOrNull()
                            ShortcutRow(
                                title = line.group.appLabel,
                                subtitle = shortcutCountText(line.group.items.size),
                                on = appOn,
                                disabledReason = ShortcutChoices.disabledReason(globalOn, appOff = false),
                                expanded = line.expanded,
                                expandable = line.group.items.isNotEmpty(),
                                onToggle = { viewModel.setShortcutAppOn(line.group.appKey, it) },
                                large = large,
                                corners = corners,
                                onExpand = {
                                    expandedKeys = if (line.group.appKey in expandedKeys) expandedKeys - line.group.appKey else expandedKeys + line.group.appKey
                                },
                                icon = {
                                    first?.let { AppIconOf(viewModel, it, iconEpoch, scaled(ShortcutAppIconSize)) }
                                },
                            )
                        }
                        is ShortcutLine.Item -> {
                            val appOn = choices.isAppOn(line.appKey)
                            ShortcutRow(
                                title = line.entry.label,
                                subtitle = null,
                                on = choices.isShortcutOn(line.entry.key),
                                disabledReason = ShortcutChoices.disabledReason(globalOn, appOff = !appOn),
                                expanded = false,
                                expandable = false,
                                nested = true,
                                large = large,
                                corners = corners,
                                onToggle = { viewModel.setShortcutOn(line.entry.key, it) },
                                onExpand = {},
                                icon = { ShortcutIconOf(viewModel, line.entry, iconEpoch, scaled(ShortcutIconSize)) },
                            )
                        }
                    }
            }
            // The global switch: top corner, placed exactly like the lock on the Hidden apps page.
            Box(
                modifier = Modifier
                    .align(if (leftHanded) Alignment.TopStart else Alignment.TopEnd)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(12.dp),
            ) {
                Box(
                    Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(surface.control)
                        .toggleable(
                            value = globalOn,
                            role = Role.Switch,
                            onValueChange = { onToggleGlobal() },
                        )
                        .semantics {
                            contentDescription = "App shortcuts"
                            stateDescription = if (globalOn) "On" else "Off"
                        }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { MiniSwitch(globalOn) }
            }
            val note = when {
                unavailable != null -> "Needs default launcher\n" + unavailable
                all.isEmpty() -> "No app publishes shortcuts right now."
                lines.isEmpty() -> "No matches."
                else -> null
            }
            if (note != null) {
                Text(
                    text = note,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 32.dp, end = 32.dp, bottom = padding.calculateBottomPadding() + 24.dp)
                        .alpha(if (unavailable != null) 0.6f else 1f),
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = LabelShadow),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Clears the round switch in the top corner, so the first rows scrolled to the top never sit under it. */
private val ShortcutTopClearance = 56.dp

/** The app icon of an app row, and the shortcut icon of a nested row, at the normal icon size. */
private val ShortcutAppIconSize = 40.dp
private val ShortcutIconSize = 32.dp

private fun shortcutCountText(count: Int) = if (count == 1) "1 shortcut" else "${count} shortcuts"

@Composable
private fun AppIconOf(vm: AppListViewModel, entry: ShortcutEntry, epoch: Int, size: Dp) {
    val icon by produceState(vm.cachedShortcutAppIcon(entry.packageName, entry.user), entry.packageName, entry.user, epoch) {
        value = vm.cachedShortcutAppIcon(entry.packageName, entry.user) ?: vm.loadShortcutAppIcon(entry.packageName, entry.user)
    }
    icon?.let { Image(bitmap = it.image, contentDescription = null, modifier = Modifier.size(size)) } ?: Spacer(Modifier.size(size))
}

@Composable
private fun ShortcutIconOf(vm: AppListViewModel, entry: ShortcutEntry, epoch: Int, size: Dp) {
    val icon by produceState(vm.cachedShortcutIcon(entry), entry.key, epoch) {
        value = vm.cachedShortcutIcon(entry) ?: vm.loadShortcutIcon(entry)
    }
    icon?.let { Image(bitmap = it.image, contentDescription = null, modifier = Modifier.size(size)) } ?: Spacer(Modifier.size(size))
}

/**
 * One app or shortcut row. The switch is on the thumb's side, the rest follows [HandOrder] (the thumb side is
 * the first of the logical order). The name and the switch are announced to TalkBack as one switch with its
 * state; a disabled switch also says why. An app's name area is the expander and announces expanded or collapsed.
 */
@Composable
private fun ShortcutRow(
    title: String,
    subtitle: String?,
    on: Boolean,
    disabledReason: String?,
    expanded: Boolean,
    expandable: Boolean,
    onToggle: (Boolean) -> Unit,
    onExpand: () -> Unit,
    icon: @Composable () -> Unit,
    nested: Boolean = false,
    large: Boolean = false,
    corners: CardCorners = CardCorners.All,
) {
    val surface = LocalSurface.current
    val leftHanded = LocalHandedness.current == Handedness.Left
    val enabled = disabledReason == null
    val shape = remember(corners) { corners.toShape() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Nested rows are 56dp, which fits the large shortcut icon (about 41dp) with its padding.
            .height(if (nested) 56.dp else cardHeight(if (large) CardIconSizeLarge else CardIconSize))
            .clip(shape)
            .surfaceFill(surface, shape)
            .alpha(if (enabled) 1f else ShortcutDisabledAlpha)
            .padding(horizontal = CardInnerHorizontalPadding, vertical = if (nested) 6.dp else CardInnerVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val switch = @Composable {
            Box(
                Modifier
                    .size(width = 56.dp, height = 48.dp)
                    .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onToggle)
                    .semantics {
                        contentDescription = title
                        stateDescription = (if (on) "On" else "Off") + (disabledReason?.let { ", disabled. $it" } ?: "")
                        if (!enabled) disabled()
                    },
                contentAlignment = Alignment.Center,
            ) { MiniSwitch(on) }
        }
        val body: @Composable RowScope.() -> Unit = {
            val parts: List<@Composable RowScope.() -> Unit> = listOf(
                { icon() },
                {
                    Column(Modifier.weight(1f).padding(horizontal = CardIconLabelSpacing)) {
                        Text(
                            text = title,
                            modifier = Modifier.fillMaxWidth(),
                            color = surface.content,
                            style = MaterialTheme.typography.bodyLarge.copy(shadow = surface.contentShadow),
                            textAlign = LocalHandedness.current.textAlign,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                modifier = Modifier.fillMaxWidth(),
                                color = surface.contentMuted,
                                style = MaterialTheme.typography.bodySmall.copy(shadow = surface.contentShadow),
                                textAlign = LocalHandedness.current.textAlign,
                                maxLines = 1,
                            )
                        }
                    }
                },
                {
                    if (expandable) {
                        Image(
                            painter = painterResource(R.drawable.ic_arrow_right),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(surface.contentMuted),
                            // Rows open upward in this bottom-up list: up while collapsed, down while open.
                            modifier = Modifier.size(22.dp).rotate(if (expanded) 90f else -90f),
                        )
                    } else {
                        Spacer(Modifier.width(22.dp))
                    }
                },
            )
            // Logical order: the icon is nearest the thumb, the expander farthest.
            HandOrder.arrange(parts, leftHanded).forEach { part -> part() }
        }
        val bodyModifier = Modifier
            .height(48.dp)
            .let {
                if (expandable) {
                    it.clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse" else "Expand", onClick = onExpand)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "${title}, ${subtitle.orEmpty()}"
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                        }
                } else {
                    // The switch announces the name; the text beside it is not read a second time.
                    it.clearAndSetSemantics { }
                }
            }
        val logical: List<@Composable RowScope.() -> Unit> = listOf(
            { switch() },
            { Row(bodyModifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { body() } },
        )
        HandOrder.arrange(logical, leftHanded).forEach { part -> part() }
    }
}

private const val ShortcutDisabledAlpha = 0.4f

/**
 * The corners of each shortcut line (list order: first = bottom of the screen). Lines with the same
 * non-null group key in a row form one grouped card: an expanded app with its shortcuts, which sit above
 * it. Only the group's outer corners are large; everything else is its own card.
 */
internal fun shortcutGroupCorners(groups: List<String?>): List<CardCorners> = groups.indices.map { i ->
    val key = groups[i]
    // Higher indices are drawn above (the list fills from the bottom up).
    val above = key != null && groups.getOrNull(i + 1) == key
    val below = key != null && groups.getOrNull(i - 1) == key
    cardCorners(above = above, below = below, left = false, right = false)
}
