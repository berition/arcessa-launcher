package com.psyberition.arcessa.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.R
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.IconShaper
import com.psyberition.arcessa.data.NameTags
import com.psyberition.arcessa.data.RenderedIcon
import com.psyberition.arcessa.data.ShortcutEntry

/** The most lines a card title takes before it is cut off with an ellipsis. */
const val CardTitleMaxLines = 2

/**
 * The one height of every card: room for [CardTitleMaxLines] lines of title or the icon (whichever
 * is taller), plus the inner padding. It follows the font scale, so two lines always fit.
 */
@Composable
fun cardHeight(iconSize: Dp): Dp {
    val lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
    val density = LocalDensity.current
    val text = with(density) { (lineHeight * CardTitleMaxLines).toDp() }
    return maxOf(iconSize, text) + CardInnerVerticalPadding * 2
}

/** The icon size of cards at [columns] columns: [iconSize] shrunk for high column counts (see [GridSize.iconScale]). */
fun gridIconSize(iconSize: Dp, columns: Int): Dp = iconSize * GridSize.iconScale(columns)

/** A tile's (3 or more columns) side padding. */
private val TileHorizontalPadding = 4.dp

/**
 * The one height of every card of a list at [columns] columns with icons of [iconSize] (already
 * scaled, see [gridIconSize]): a classic card ([cardHeight]) with names on, and just the icon with names
 * off or from [GridSize.TILE_MIN_COLUMNS] columns, where no name tags show (#96).
 */
@Composable
fun gridCardHeight(iconSize: Dp, columns: Int, labels: Boolean): Dp {
    if (NameTags.visible(labels, columns)) return cardHeight(iconSize)
    return iconSize + CardInnerVerticalPadding * 2
}

/** What the cards of the apps page need from the outside: pictures and taps. */
@Stable
class ResultActions(
    val cachedIcon: (iconKey: String) -> RenderedIcon?,
    val loadIcon: suspend (iconKey: String) -> RenderedIcon?,
    val cachedBadge: (ShortcutEntry) -> RenderedIcon?,
    val loadBadge: suspend (ShortcutEntry) -> RenderedIcon?,
    val onClick: (HomeItem) -> Unit,
    val onLongClick: (HomeItem) -> Unit,
    /** Set while the free-arranged home page is on: press, hold and drag a card to put it there. */
    val homeDrag: HomeDragSource? = null,
    /** A drag started from the menu a long-press opened (#92): close that menu. */
    var onMenuInterrupted: (() -> Unit)? = null,
    /**
     * The cards are on a page that goes away when the drag starts (the drawer, #92): the drag is carried on to
     * Home by [HomeDragSource.startCarried] instead of being followed by the card.
     */
    val carryToHome: Boolean = false,
)

/**
 * The scrolling two-column list of results (apps, plus contacts and shortcuts while searching),
 * laid out bottom-up and right to left by [SharedGrid] (item 1, the A, is bottom-right).
 *
 * Each result is a transparent rounded card (no fill; press ripple is clipped to the rounded shape).
 * The corners are adaptive: cards form one block, so only the block's outer corners are large.
 * Outer-icon rule by column, regardless of order: left-column cards put the icon on the outer
 * (left) edge with the label after it; right-column cards are mirrored, with the label
 * right-aligned and the icon on the outer (right) edge. Titles take up to [CardTitleMaxLines] lines
 * (then an ellipsis) in a card of fixed height, with the icon vertically centred.
 */
@Composable
fun ResultList(
    items: List<HomeItem>,
    actions: ResultActions,
    iconEpoch: Int = 0,
    iconSize: Dp = CardIconSize,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    state: LazyListState = rememberLazyListState(),
    /** The grid size (Settings > Grid size): 1 and 2 are the classic layouts, 3 or more tile the single-column look. */
    columns: Int = 2,
    /** Name tags: false shows icons only (the name stays in the menu and for the screen reader). */
    labels: Boolean = true,
    userScrollEnabled: Boolean = true,
    /** Key of the card whose context menu is open (shown as selected), if any. */
    selectedKey: String? = null,
    /** Keys of cards shown as picked in an edit mode (outlined and checked), like a gallery selection. */
    selectedKeys: Set<String> = emptySet(),
    /** Play the arrival animation for the cards visible as the page opens (the app drawer). */
    arriveOnOpen: Boolean = false,
) {
    val icon = gridIconSize(iconSize, columns)
    val tile = GridSize.isTile(columns)
    val labels = NameTags.visible(labels, columns)
    val height = gridCardHeight(icon, columns, labels)
    SharedGrid(
        items = items,
        key = { it.key },
        modifier = modifier,
        contentPadding = contentPadding,
        state = state,
        columns = columns,
        userScrollEnabled = userScrollEnabled,
        animateRows = true,
        arriveOnOpen = arriveOnOpen,
    ) { item, iconOnRight, corners ->
        ResultCard(item, iconOnRight, corners, icon, height, labels, tile, actions, iconEpoch, selected = item.key == selectedKey || item.key in selectedKeys, checked = item.key in selectedKeys)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultCard(
    item: HomeItem,
    iconOnRight: Boolean,
    corners: CardCorners,
    iconSize: Dp,
    height: Dp,
    labels: Boolean,
    tile: Boolean,
    actions: ResultActions,
    iconEpoch: Int,
    selected: Boolean,
    checked: Boolean,
) {
    val icon by rememberRenderedIcon(item.iconKey, actions, iconEpoch)
    val press = rememberPressMotion()
    // The card is filled by the card background choice (Surface style, Adaptive or Custom color).
    val card = cardFill(icon)
    // A folder card is its micro cards (#154), so it draws no card fill of its own.
    val microFolder = folderShowsMicroCards(item)
    val cardColor = if (microFolder) null else card.fill
    val labelColor = card.label
    // Large corners only on the outer corners of the block of cards (see [cardCorners]); the card fill
    // and the press highlight both follow this shape.
    val shape = remember(corners) { corners.toShape() }
    val cardModifier = Modifier
        .fillMaxWidth()
        .height(height)
        .selectedAccent(selected, shape)
        .then(press.modifier)
        .clip(shape)
        .cardSurface(cardColor, shape, if (microFolder) null else card.border)
        .then(
            // With the free-arranged home page on, holding a card can also drag it there, so the
            // menu opens when the finger lifts without moving (like the dock), not at the hold time.
            actions.homeDrag?.let { drag ->
                Modifier
                    .indication(press.interactionSource, LocalIndication.current)
                    .dragToHomeSource(
                        item = item,
                        source = drag,
                        interactionSource = press.interactionSource,
                        onClick = { press.click { actions.onClick(item) } },
                        onLongClick = { actions.onLongClick(item) },
                        carry = actions.carryToHome,
                    )
            } ?: Modifier
                .indication(press.interactionSource, LocalIndication.current)
                .holdThenMenuOnRelease(
                    interactionSource = press.interactionSource,
                    onClick = { press.click { actions.onClick(item) } },
                    onLongClick = { actions.onLongClick(item) },
                ),
        )
        // Without a drawn name, the screen reader still reads it.
        .then(if (labels) Modifier else Modifier.semantics { contentDescription = item.label })
    val innerPadding = Modifier.padding(horizontal = if (tile) TileHorizontalPadding else CardInnerHorizontalPadding, vertical = CardInnerVerticalPadding)
    if (item is FolderItem && microFolder) {
        // The micro cards fill the whole card. An empty folder falls through to the normal card, with its name (#154 review).
        Box(cardModifier) {
            FolderMicroCardsView(item, actions, iconEpoch)
            if (labels) {
                Text(
                    text = item.label,
                    modifier = Modifier
                        .align(if (iconOnRight) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = FolderNameOnMicroCards,
                    style = cardLabelTextStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }
    when {
        !labels -> Box(
            cardModifier.then(innerPadding),
            contentAlignment = when {
                tile -> Alignment.Center
                iconOnRight -> Alignment.CenterEnd
                else -> Alignment.CenterStart
            },
        ) {
            ItemIcon(item, icon, iconSize, badgeAtStart = iconOnRight, actions, iconEpoch, checked)
        }
        else -> Row(cardModifier.then(innerPadding), verticalAlignment = Alignment.CenterVertically) {
            val label: @Composable (TextAlign) -> Unit = { align ->
                CardLabel(item.label, align, labelColor, onCard = cardColor != null && !card.labelShadow, Modifier.weight(1f))
            }
            if (iconOnRight) {
                label(TextAlign.End)
                Spacer(Modifier.width(CardIconLabelSpacing))
                ItemIcon(item, icon, iconSize, badgeAtStart = true, actions, iconEpoch, checked)
            } else {
                ItemIcon(item, icon, iconSize, badgeAtStart = false, actions, iconEpoch, checked)
                Spacer(Modifier.width(CardIconLabelSpacing))
                label(TextAlign.Start)
            }
        }
    }
}

/**
 * The one text style of every card name tag (#176): the drawer and list cards' label, `bodyLarge`
 * (16 sp). Grid home and the dock used the smaller styles of labels that sat under icons
 * (`labelMedium`, 12 sp, and `labelSmall`, 11 sp) even after name tags moved beside the icon (#96),
 * so their 1- and 2-column cards looked off next to the drawer.
 */
@Composable
internal fun cardLabelTextStyle(): TextStyle = MaterialTheme.typography.bodyLarge

/**
 * How many lines a card name tag takes before an ellipsis, on every card surface: [CardTitleMaxLines].
 * The card height ([cardHeight]) has room for that many lines of [cardLabelTextStyle].
 */
internal const val CardLabelMaxLines = CardTitleMaxLines

@Composable
private fun CardLabel(
    label: String,
    textAlign: TextAlign,
    color: Color,
    onCard: Boolean,
    modifier: Modifier = Modifier,
) {
    Text(
        text = label,
        modifier = modifier,
        color = color,
        // The shadow helps white labels over the wallpaper; on a solid card it only muddies them.
        style = cardLabelTextStyle().let { if (onCard) it else it.copy(shadow = LabelShadow) },
        textAlign = textAlign,
        maxLines = CardLabelMaxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun rememberRenderedIcon(
    iconKey: String,
    actions: ResultActions,
    iconEpoch: Int,
): State<RenderedIcon?> {
    // Keyed by the item only: after a pack or style change the old image stays until the new one is ready.
    val state = remember(iconKey) { mutableStateOf(actions.cachedIcon(iconKey)) }
    LaunchedEffect(iconKey, iconEpoch) {
        val fresh = actions.cachedIcon(iconKey) ?: actions.loadIcon(iconKey)
        if (fresh != null) state.value = fresh
    }
    return state
}

/** The picture of a card, with the corner badge for shortcuts (their app) and linked contacts (a link). */
@Composable
internal fun ItemIcon(
    item: HomeItem,
    icon: RenderedIcon?,
    size: Dp,
    badgeAtStart: Boolean,
    actions: ResultActions,
    iconEpoch: Int,
    checked: Boolean = false,
) {
    Box(Modifier.size(size)) {
        if (item is FolderItem) FolderMicroCardsView(item, actions, iconEpoch, Modifier.padding(size * 0.04f))
        else if (icon != null) Image(bitmap = icon.image, contentDescription = null, modifier = Modifier.fillMaxSize())
        else if (item is CustomLinkItem) Image(
            painter = painterResource(R.drawable.ic_link), contentDescription = null,
            colorFilter = ColorFilter.tint(Color.White), modifier = Modifier.fillMaxSize().padding(size / 4),
        )
        // The badge sits on the corner towards the label, so the card edge never clips it.
        val corner = Modifier
            .align(if (badgeAtStart) Alignment.BottomStart else Alignment.BottomEnd)
            .offset(x = if (badgeAtStart) (-4).dp else 4.dp, y = 4.dp)
        when (item) {
            is ShortcutItem -> AppBadge(item.shortcut, actions, iconEpoch, corner)
            is ContactItem -> if (item.linkedCount > 0) LinkBadge(corner)
            is AppItem, is DeviceSettingItem, is CustomLinkItem, is FolderItem -> Unit
        }
        if (checked) {
            CheckBadge(
                Modifier
                    .align(if (badgeAtStart) Alignment.TopStart else Alignment.TopEnd)
                    .offset(x = if (badgeAtStart) (-4).dp else 4.dp, y = (-4).dp),
            )
        }
    }
}

/** The small check on a card picked in an edit mode, in the accent colour. */
@Composable
private fun CheckBadge(modifier: Modifier) {
    val accent = rememberAccentColor()
    Box(
        modifier.size(BadgeSize).clip(CircleShape).background(accent).border(1.5.dp, BadgeRing, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = "In tag",
            colorFilter = ColorFilter.tint(if (accent.luminance() > 0.5f) Color.Black else Color.White),
            modifier = Modifier.size(12.dp),
        )
    }
}

private val BadgeSize = 20.dp

@Composable
private fun AppBadge(shortcut: ShortcutEntry, actions: ResultActions, iconEpoch: Int, modifier: Modifier) {
    val badge by produceState(actions.cachedBadge(shortcut), shortcut.key, iconEpoch) {
        value = actions.cachedBadge(shortcut) ?: actions.loadBadge(shortcut)
    }
    badge?.let {
        Image(
            bitmap = it.image,
            contentDescription = null,
            modifier = modifier.size(BadgeSize).clip(CircleShape).border(1.5.dp, BadgeRing, CircleShape),
        )
    }
}

@Composable
private fun LinkBadge(modifier: Modifier) {
    Box(
        modifier
            .size(BadgeSize)
            .clip(CircleShape)
            .background(BadgeFill)
            .border(1.5.dp, BadgeRing, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_link),
            contentDescription = "Linked",
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.size(12.dp),
        )
    }
}

private val BadgeRing = Color(0xFF16161A)
private val BadgeFill = Color(0xFF3A3A44)
