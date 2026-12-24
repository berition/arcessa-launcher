package com.psyberition.arcessa.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Settings > Icons > Card background: what the cards of the grid, history and dock are filled with.
 * It replaces the former "Colored cards" toggle.
 */
enum class CardBackground(val label: String, val summary: String) {
    /** Cards follow the selected Surface style, like search, settings and dialogs. */
    Surface("Surface style", "Cards follow the Surface style"),

    /** The former "Colored cards": app cards use the icon's background colour, contacts a pastel from the photo. The default. */
    Adaptive("Adaptive", "Each card takes its icon's color"),

    /** One colour picked by the user for every card. */
    Custom("Custom color", "One color for every card"),

    /** 1.6: every card in a fixed surface style, whatever the screen's own Surface style. */
    Dark("Dark", "Translucent black cards"),
    Transparent("Transparent", "Cards with no fill"),
    ForYou("For you", "Material You colored cards"),
    ;

    /** True when app icons with the System shape are drawn as the glyph alone (the card colour sits behind it). */
    val glyphOnlyIcons: Boolean get() = this == Adaptive

    companion object {
        /** The saved choice (an enum name). */
        const val PREF = "card_background"

        /** The saved custom card colour (ARGB int). */
        const val PREF_CUSTOM_COLOR = "card_custom_color"

        /** The custom colour before the user picks one. */
        const val DEFAULT_CUSTOM_COLOR: Int = 0xFF3F51B5.toInt()

        /**
         * The saved choice. A saved [PREF] wins, so a Cards choice already stored stays as it is.
         * Otherwise the former "Colored cards" toggle is migrated: on (or a saved "Full card" shape
         * from 0.3.1 to 0.6.0) becomes [Adaptive]. Never saved becomes [Adaptive], the Cards default.
         */
        fun resolve(stored: String?, legacyColoredCards: Boolean, legacyFullCard: Boolean = false): CardBackground {
            entries.firstOrNull { it.name == stored }?.let { return it }
            return Adaptive
        }
    }
}

/**
 * What a card is filled with, before the surface palette is applied. Pure, so it can be unit tested;
 * the composable [com.psyberition.arcessa.ui.cardFill] turns it into colours.
 */
sealed interface CardFillSpec {
    /** The current surface style's fill, outline and text colour. */
    data object Surface : CardFillSpec

    /** A solid [color] (ARGB) with a dark ([darkLabel]) or light label. */
    data class Solid(val color: Int, val darkLabel: Boolean) : CardFillSpec

    /** Adaptive, and the app icon isn't rendered yet: transparent, white label. */
    data object Pending : CardFillSpec

    /** A fixed [style]'s fill and text colour (Cards set to Dark, Transparent or For you). */
    data class Style(val style: SurfaceStyle) : CardFillSpec
}

/**
 * The fill of one card under [mode]. [isContact] cards carry [contactFill] in Adaptive mode (null when
 * the contact wasn't rendered for it); [appColor] and [appDarkLabel] are the app icon's card colour.
 */
fun cardFillSpec(
    mode: CardBackground,
    customColor: Int,
    isContact: Boolean,
    contactFill: ContactCardFill?,
    appColor: Int?,
    appDarkLabel: Boolean,
): CardFillSpec = when (mode) {
    CardBackground.Surface -> CardFillSpec.Surface
    CardBackground.Dark -> CardFillSpec.Style(SurfaceStyle.Dark)
    CardBackground.Transparent -> CardFillSpec.Style(SurfaceStyle.Transparent)
    CardBackground.ForYou -> CardFillSpec.Style(SurfaceStyle.ForYou)
    CardBackground.Custom -> CardFillSpec.Solid(customColor or OPAQUE, darkLabelOn(customColor))
    CardBackground.Adaptive -> when {
        isContact -> when (contactFill) {
            is ContactCardFill.Photo -> CardFillSpec.Solid(contactFill.color, darkLabel = true)
            ContactCardFill.Surface, null -> CardFillSpec.Surface
        }
        appColor != null -> CardFillSpec.Solid(appColor, appDarkLabel)
        // The icon isn't rendered yet: nothing to show behind it for now.
        else -> CardFillSpec.Pending
    }
}

private const val OPAQUE = 0xFF shl 24

/** Near-black label, the same as the one on light "Colored cards". */
const val DARK_CARD_LABEL: Int = 0xFF111111.toInt()

/** White label. */
const val LIGHT_CARD_LABEL: Int = 0xFFFFFFFF.toInt()

/** WCAG relative luminance of an opaque ARGB [color]. */
fun relativeLuminance(color: Int): Double {
    fun channel(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel((color shr 16) and 0xFF) + 0.7152 * channel((color shr 8) and 0xFF) + 0.0722 * channel(color and 0xFF)
}

/** WCAG contrast ratio between two opaque ARGB colours (1 to 21). */
fun contrastRatio(a: Int, b: Int): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

/** True when a dark label reads better than a white one on [background]. */
fun darkLabelOn(background: Int): Boolean =
    contrastRatio(DARK_CARD_LABEL, background or OPAQUE) >= contrastRatio(LIGHT_CARD_LABEL, background or OPAQUE)

/** The label colour (ARGB) to use on [background]: dark or light, whichever has more contrast. */
fun labelColorOn(background: Int): Int = if (darkLabelOn(background)) DARK_CARD_LABEL else LIGHT_CARD_LABEL

/** Colour helpers for the custom colour picker. Pure Kotlin. */
object CardColorMath {
    /** Hue (0..360), saturation (0..1) and value (0..1) of an ARGB [color]. */
    fun toHsv(color: Int): FloatArray {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        var h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        if (h < 0f) h += 360f
        return floatArrayOf(h, if (mx == 0f) 0f else d / mx, mx)
    }

    /** The opaque ARGB colour of [hue] (degrees), [saturation] and [value] (0..1). */
    fun fromHsv(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r, g, b) = when ((h / 60f).toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(f: Float) = ((f + m) * 255f).roundToInt().coerceIn(0, 255)
        return OPAQUE or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** "#RRGGBB" of [color]. */
    fun toHex(color: Int): String = "#%06X".format(color and 0xFFFFFF)

    /** The opaque colour of a hex entry like "#6750A4", "6750a4" or the short "abc"; null when it isn't one. */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        val full = when {
            t.length == 6 -> t
            t.length == 3 -> t.map { "$it$it" }.joinToString("")
            else -> return null
        }
        if (!full.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return OPAQUE or full.toInt(16)
    }
}
