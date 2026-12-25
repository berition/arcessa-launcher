package com.psyberition.arcessa.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.psyberition.arcessa.data.CardBackground
import com.psyberition.arcessa.data.CardBackground.Companion.DEFAULT_CUSTOM_COLOR
import com.psyberition.arcessa.data.CardFillSpec
import com.psyberition.arcessa.data.cardFillSpec
import com.psyberition.arcessa.data.DARK_CARD_LABEL
import com.psyberition.arcessa.data.RenderedIcon
import androidx.compose.ui.graphics.toArgb
import com.psyberition.arcessa.data.contrastRatio

/** The card background choice (Settings > Icons) and the colour used when it is Custom. */
@Immutable
data class CardBackgroundChoice(
    val mode: CardBackground = CardBackground.Adaptive,
    val customColor: Int = DEFAULT_CUSTOM_COLOR,
    /** Cards > Border: true or false, or null to follow the Border of the screen the card is on. */
    val border: Boolean? = null,
)

/** Provided once at the top (see MainActivity), so every card on every screen follows it. */
val LocalCardBackground = staticCompositionLocalOf { CardBackgroundChoice() }

/**
 * A card's background ([fill], null = transparent), its [border] (the Transparent surface style's faint
 * outline, otherwise null) and its label colour. [labelShadow] is true when the label needs the
 * wallpaper shadow, as labels over a see-through fill do.
 */
data class CardFill(val fill: Color?, val label: Color, val border: Color? = null, val labelShadow: Boolean = false)

/**
 * The colours of a grid, history or dock card, under the current [LocalCardBackground]:
 *  - Surface style: the surface style's fill, outline and text colour, for app and contact cards alike;
 *  - Adaptive (the former "Colored cards"): app cards use the icon's background colour; contact cards use
 *    a pastel from the contact photo (dark label), or the surface style when the contact has no photo;
 *  - Custom color: [CardBackgroundChoice.customColor] for every card, with a dark or light label chosen
 *    by contrast.
 */
@Composable
internal fun cardFill(icon: RenderedIcon?): CardFill {
    val choice = LocalCardBackground.current
    val surface = LocalSurface.current
    val spec = cardFillSpec(
        mode = choice.mode,
        customColor = choice.customColor,
        isContact = icon?.contactFill != null,
        contactFill = icon?.contactFill,
        appColor = icon?.cardColor,
        appDarkLabel = icon?.darkLabel == true,
    )
    val styled = (spec as? CardFillSpec.Style)?.let { rememberSurfacePalette(it.style) }
    val fill = when (spec) {
        CardFillSpec.Surface -> CardFill(
            fill = surface.fill,
            label = surface.content,
            border = surface.border,
            labelShadow = surface.contentShadow != null || surface.fill.alpha < 0.9f,
        )
        CardFillSpec.Pending -> CardFill(fill = null, label = CardTextColor, labelShadow = true)
        is CardFillSpec.Solid -> CardFill(
            fill = Color(spec.color),
            label = if (spec.darkLabel) Color(DARK_CARD_LABEL) else Color.White,
        )
        is CardFillSpec.Style -> CardFill(
            fill = styled!!.fill,
            label = styled.content,
            labelShadow = styled.contentShadow != null || styled.fill.alpha < 0.9f,
        )
    }
    // Cards > Border, once set, decides the outline of every card; until then it follows the screen's
    // Border. Only Surface-style cards carry that outline already, so the others take it from here.
    val borderOn = choice.border ?: (surface.border != null)
    if (!borderOn) return if (fill.border == null) fill else fill.copy(border = null)
    if (fill.border != null) return fill
    val opaqueFill = fill.fill?.takeIf { it.alpha >= OPAQUE_FILL_ALPHA }
    if (opaqueFill != null) {
        // Adaptive and Custom cards, and opaque Surface-style cards (Custom, For you) (#108, #122):
        // the outline is a shade of the card's own fill.
        return fill.copy(border = Color(solidCardBorder(opaqueFill.toArgb())))
    }
    return fill.copy(border = fill.label.copy(alpha = com.psyberition.arcessa.data.SurfaceStyle.BORDER_ALPHA))
}

/**
 * The outline of a card or surface whose opaque fill is [fill] (ARGB) (#108, #122): a tint of the
 * fill's own hue. It moves toward white while the fill is dark enough for white to reach the minimum, and
 * otherwise toward black, stopping at the smallest step that gives at least [SOLID_BORDER_CONTRAST]
 * against the fill, so the
 * outline stays close to the card and keeps its hue (grey fills get a grey outline).
 */
fun solidCardBorder(fill: Int): Int {
    val f = fill or (0xFF shl 24)
    val target = if (contrastRatio(0xFFFFFFFF.toInt(), f) >= SOLID_BORDER_CONTRAST) 0xFF else 0x00
    var best = f
    for (step in 1..255) {
        best = mixChannel(f, target, step)
        if (contrastRatio(best, f) >= SOLID_BORDER_CONTRAST) break
    }
    return best
}

private fun mixChannel(color: Int, target: Int, step: Int): Int {
    var out = 0xFF shl 24
    for (shift in intArrayOf(16, 8, 0)) {
        val c = (color shr shift) and 0xFF
        out = out or (Math.round(c + (target - c) * step / 255f) shl shift)
    }
    return out
}

/**
 * Minimum contrast of a card or surface outline against its fill. 3:1 for #108; raised to 3.75:1 by #122
 * so Adaptive outlines stand out as clearly as the others. Higher targets push mid-tone outlines to
 * near-black and lose the hue to rounding; 3.75 keeps it.
 */
const val SOLID_BORDER_CONTRAST = 3.75

/** Fills at least this opaque get an outline derived from their own colour; see-through ones keep the text-colour outline. */
internal const val OPAQUE_FILL_ALPHA = 0.9f
