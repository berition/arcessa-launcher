package com.psyberition.arcessa.data

/**
 * The parts of the launcher with their own Surface style and Border rows in Settings (1.6). General
 * (the app-wide style) is not one of them: it keeps the original keys ([SurfaceStyle], [SurfaceStyle.PREF_BORDER]).
 * [Cards] is the former Card background and keeps its keys ([CardBackground.PREF], [CardBackground.PREF_CUSTOM_COLOR]).
 */
enum class SurfaceArea(val id: String, val label: String) {
    Cards("cards", "Cards"),
    Home("home", "Home"),
    Dock("dock", "Dock"),
    Search("search", "Search"),
    Drawer("drawer", "Drawer"),
    ;

    /** The saved choice: an [AreaStyle] name. Missing = [AreaStyle.Auto]. Cards uses [CardBackground.PREF]. */
    val styleKey: String get() = "surface_style_" + id

    /** The saved Custom colour of this area (ARGB int). Cards uses [CardBackground.PREF_CUSTOM_COLOR]. */
    val customColorKey: String get() = "surface_custom_color_" + id

    /** The saved Border: true/false for On/Off, "auto" for Auto, missing = Auto (follow General's Border) (#101). */
    val borderKey: String get() = "surface_border_" + id

    companion object {
        /** An area's stored Border: a boolean is On/Off, "auto" or missing is Auto (null), anything else is Auto. */
        fun parseBorder(stored: Any?): Boolean? = stored as? Boolean

        /** The stored value of an area's Border set to Auto (#101); On and Off stay saved as booleans. */
        const val BORDER_AUTO = "auto"
    }
}

/** A choice on an area's Surface style row. [Adaptive] is offered only by Cards. */
enum class AreaStyle(val label: String, val description: String) {
    Dark("Dark", "Translucent black"),
    Transparent("Transparent", "No fill"),
    Auto("Auto", "Follow General"),
    ForYou("For you", "Material You colors from your wallpaper"),
    Custom("Custom", "A color you pick, just for this"),
    Adaptive("Adaptive", "Each card takes its icon's color"),
    ;

    /** The fixed [SurfaceStyle] this choice is, or null for Auto and Adaptive. */
    val style: SurfaceStyle?
        get() = when (this) {
            Dark -> SurfaceStyle.Dark
            Transparent -> SurfaceStyle.Transparent
            ForYou -> SurfaceStyle.ForYou
            Custom -> SurfaceStyle.Custom
            Auto, Adaptive -> null
        }
}

/** One area's saved choice: style, its own custom colour and its Border (null = follow General). */
data class AreaSurface(
    val style: AreaStyle = AreaStyle.Auto,
    val customColor: Int = SurfaceStyle.DEFAULT_CUSTOM_COLOR,
    val border: Boolean? = null,
)

/** A surface as drawn: the style, the colour Custom uses, and whether it has an outline. */
data class ResolvedSurface(val style: SurfaceStyle, val customColor: Int, val border: Boolean)

/** Every area's saved choice plus General's; resolves what each area draws. */
data class SurfaceChoices(
    val general: SurfaceStyle = SurfaceStyle.Default,
    val generalCustomColor: Int = SurfaceStyle.DEFAULT_CUSTOM_COLOR,
    val generalBorder: Boolean = false,
    val areas: Map<SurfaceArea, AreaSurface> = emptyMap(),
) {
    operator fun get(area: SurfaceArea): AreaSurface = areas[area] ?: AreaSurface()

    fun with(area: SurfaceArea, surface: AreaSurface): SurfaceChoices = copy(areas = areas + (area to surface))

    val resolvedGeneral: ResolvedSurface get() = ResolvedSurface(general, generalCustomColor, generalBorder)

    /** What [area] draws: its own style, or General's when Auto (Adaptive, Cards only, draws General's surface under each card's colour). */
    fun resolve(area: SurfaceArea): ResolvedSurface {
        val choice = get(area)
        val style = choice.style.style
        return ResolvedSurface(
            style = style ?: general,
            customColor = if (style == null) generalCustomColor else choice.customColor,
            border = choice.border ?: generalBorder,
        )
    }
}

object SurfaceAreas {
    /** The choices a Surface style row offers, in the order the window lists them. */
    fun options(area: SurfaceArea?): List<AreaStyle> = when (area) {
        null -> listOf(AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.ForYou, AreaStyle.Custom)
        SurfaceArea.Cards -> listOf(AreaStyle.Adaptive, AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.Auto, AreaStyle.ForYou, AreaStyle.Custom)
        else -> listOf(AreaStyle.Dark, AreaStyle.Transparent, AreaStyle.Auto, AreaStyle.ForYou, AreaStyle.Custom)
    }

    /** A saved area choice; anything unknown (or never saved) is Auto. Adaptive only stands for Cards. */
    fun parse(stored: String?, area: SurfaceArea): AreaStyle {
        val style = AreaStyle.entries.firstOrNull { it.name == stored } ?: return AreaStyle.Auto
        return if (style == AreaStyle.Adaptive && area != SurfaceArea.Cards) AreaStyle.Auto else style
    }

    /** Cards' choice from the saved [CardBackground]: Surface style is Auto. Never saved is Adaptive. */
    fun cardsStyle(background: CardBackground): AreaStyle = when (background) {
        CardBackground.Surface -> AreaStyle.Auto
        CardBackground.Adaptive -> AreaStyle.Adaptive
        CardBackground.Custom -> AreaStyle.Custom
        CardBackground.Dark -> AreaStyle.Dark
        CardBackground.Transparent -> AreaStyle.Transparent
        CardBackground.ForYou -> AreaStyle.ForYou
    }

    /** The [CardBackground] saved for Cards' [style]; the inverse of [cardsStyle]. */
    fun cardBackground(style: AreaStyle): CardBackground = when (style) {
        AreaStyle.Auto -> CardBackground.Surface
        AreaStyle.Adaptive -> CardBackground.Adaptive
        AreaStyle.Custom -> CardBackground.Custom
        AreaStyle.Dark -> CardBackground.Dark
        AreaStyle.Transparent -> CardBackground.Transparent
        AreaStyle.ForYou -> CardBackground.ForYou
    }

    /** The summary line of an area's Surface style row, such as "Auto (Dark)". */
    fun summary(area: SurfaceArea, choices: SurfaceChoices): String {
        val choice = choices[area].style
        return if (choice == AreaStyle.Auto) "Auto (" + choices.general.label + ")" else choice.label
    }
}

/**
 * Name tags (1.6): the Cards row is the app-wide default; each screen's row is On, Off or Auto
 * (follow Cards). A screen's saved [GridSize.labelsKey] is its explicit choice; no key is Auto.
 */
object NameTags {
    /** The Cards row: the app-wide default. On for a fresh install. */
    const val PREF_DEFAULT = "name_tags_default"
    const val DEFAULT_ON = true

    /** Set once installs from before 1.6 have had their old per-screen defaults written as explicit choices. */
    const val PREF_AUTO_MIGRATED = "name_tags_auto_migrated"

    /** What a screen shows: its own choice, or the Cards default when Auto. */
    fun effective(choice: Boolean?, cardsDefault: Boolean): Boolean = choice ?: cardsDefault

    /**
     * Beta.6 (#94): the dock and Grid home start with name tags Off. Runs once per install: a screen here
     * with no saved choice (Auto) gets Off saved as its explicit choice, so it no longer follows Cards.
     * A screen with a saved On or Off keeps it. Afterwards the user can still pick Auto.
     */
    const val PREF_OFF_DEFAULTS_MIGRATED = "name_tags_off_defaults_migrated"
    val OFF_BY_DEFAULT = listOf(GridSurface.Dock, GridSurface.Home)

    fun offDefaults(saved: (GridSurface) -> Boolean): Map<GridSurface, Boolean> =
        OFF_BY_DEFAULT.filter { !saved(it) }.associateWith { false }

    /**
     * Before 1.6 a screen with no saved choice used its own default ([GridSurface.labelsByDefault]).
     * For an existing install (one that ran the grid size migration), the screens whose old default
     * differs from Auto's (the dock, which had no names) get that default saved, so nothing changes on
     * screen. Returns the keys and values to write.
     */
    fun legacyDefaults(existingInstall: Boolean, saved: (GridSurface) -> Boolean, cardsDefault: Boolean): Map<GridSurface, Boolean> {
        if (!existingInstall) return emptyMap()
        return GridSurface.entries
            .filter { it.configurable && it != GridSurface.HiddenApps && !saved(it) && it.labelsByDefault != cardsDefault }
            .associateWith { it.labelsByDefault }
    }

    /**
     * #96: name tags only ever sit beside the icon, so they show only while the screen's [labels] are on
     * and it has at most [MAX_SIDE_COLUMNS] columns. From 3 columns there is no room beside the icon.
     */
    const val MAX_SIDE_COLUMNS = 2

    /** The note a Name tags row disabled at 3+ columns starts with. */
    const val UNAVAILABLE_PREFIX = "Not available at this grid size"

    fun visible(labels: Boolean, columns: Int): Boolean = labels && columns <= MAX_SIDE_COLUMNS

    /** Why a screen's Name tags row is disabled at [columns] columns, or null when tags can show there. */
    fun unavailableReason(columns: Int?): String? =
        if (columns != null && columns > MAX_SIDE_COLUMNS) {
            "Name tags sit beside the icon, which needs 2 columns or fewer. This screen has " + columns + " columns, so no name tags show here. The name is still in the long-press menu."
        } else {
            null
        }

    /**
     * Whether the icon of a side-tag card is on the right: a full-width card (1 column) follows the hand,
     * and at 2 columns the two columns mirror each other, icons on the outer edges.
     * [column] is the card's drawn column, 0 = leftmost.
     */
    fun sideIconOnRight(columns: Int, column: Int, leftHanded: Boolean): Boolean =
        if (columns <= 1) !leftHanded else column >= columns - 1

    /** The summary of a screen's Name tags row. */
    fun summary(choice: Boolean?, cardsDefault: Boolean): String = when (choice) {
        null -> "Auto (" + (if (cardsDefault) "On" else "Off") + ")"
        true -> "On"
        false -> "Off"
    }
}
