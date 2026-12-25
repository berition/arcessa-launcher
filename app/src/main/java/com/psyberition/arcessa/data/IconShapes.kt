package com.psyberition.arcessa.data

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** Icon mask shapes. [System] keeps the device's own adaptive-icon mask. */
enum class IconShape(val label: String) {
    System("System default"),
    Circle("Circle"),
    Square("Square"),
    Squircle("Squircle"),
    RoundedSquare("Rounded square"),
    Teardrop("Teardrop"),
    RandomTeardrop("Random teardrop"),
}

/**
 * The shape a contact picture (photo or letter fallback) is cut to under [style]: the icon shape
 * setting itself, the same one app icons get. Force shape only decides whether non-adaptive app
 * icons are shaped at all, and Colored cards only fills the card, so neither changes it.
 */
fun contactMaskShape(style: IconStyle): IconShape = style.shape

/**
 * The saved name of the former "Full card" shape (0.3.1 to 0.6.0). It became the separate
 * "Colored cards" toggle, so a saved value is migrated to that toggle with the System shape.
 */
const val LEGACY_FULL_CARD_SHAPE = "FullCard"

/**
 * User-facing icon options. [large] enlarges icons, [force] also shapes non-adaptive icons, and
 * [coloredCards] fills each card with the icon's background colour (independent of [shape]).
 */
data class IconStyle(
    val large: Boolean = false,
    val shape: IconShape = IconShape.System,
    val force: Boolean = false,
    val cardBackground: CardBackground = CardBackground.Adaptive,
) {
    /** Adaptive cards: the former "Colored cards" look, which draws System-shape icons as the glyph alone. */
    val coloredCards: Boolean get() = cardBackground.glyphOnlyIcons
}

/** Builds the outline of [shape] in a [size] x [size] box. [seed] picks the random teardrop's corner. */
fun iconShapePath(shape: IconShape, size: Float, seed: Int = 0): Path {
    val path = Path()
    val rect = RectF(0f, 0f, size, size)
    when (shape) {
        IconShape.System, IconShape.Square -> path.addRect(rect, Path.Direction.CW)
        IconShape.Circle -> path.addOval(rect, Path.Direction.CW)
        IconShape.RoundedSquare -> {
            val r = size * 0.24f
            path.addRoundRect(rect, r, r, Path.Direction.CW)
        }
        IconShape.Squircle -> {
            // Superellipse |x|^4 + |y|^4 = 1.
            val half = size / 2f
            val steps = 96
            for (i in 0 until steps) {
                val t = 2.0 * PI * i / steps
                val c = cos(t)
                val s = sin(t)
                val x = half + half * sign(c).toFloat() * abs(c).pow(0.5).toFloat()
                val y = half + half * sign(s).toFloat() * abs(s).pow(0.5).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        IconShape.Teardrop -> path.teardrop(size, corner = 1)
        IconShape.RandomTeardrop -> path.teardrop(size, corner = Math.floorMod(seed xor (seed ushr 16), 4))
    }
    return path
}

/** Three round corners and one small one. [corner]: 0 top-left, 1 top-right, 2 bottom-right, 3 bottom-left. */
private fun Path.teardrop(size: Float, corner: Int) {
    val big = size / 2f
    val small = size * 0.1f
    val radii = FloatArray(8) { big }
    radii[corner * 2] = small
    radii[corner * 2 + 1] = small
    addRoundRect(RectF(0f, 0f, size, size), radii, Path.Direction.CW)
}

/** An app icon ready to draw, plus the colours of its card when "Colored cards" is on. */
class RenderedIcon(
    val bitmap: Bitmap,
    /** The app card's fill colour (opaque), or null for the usual transparent card. */
    val cardColor: Int? = null,
    /** Use a dark label on [cardColor] (false = light label). */
    val darkLabel: Boolean = false,
    /**
     * How a contact card is filled in "Colored cards" mode (photo pastel or surface style); null for
     * anything that isn't a contact.
     */
    val contactFill: ContactCardFill? = null,
) {
    /** Wrapped once when rendered (off the main thread), not on every recomposition. */
    val image: ImageBitmap = bitmap.asImageBitmap()
}

/**
 * Turns an app's icon drawable into the [RenderedIcon] shown in the list, applying [IconStyle]:
 *  - adaptive icons get the chosen shape;
 *  - other icons (including most icon-pack icons) are only shaped when [IconStyle.force] is on, in
 *    which case they are placed on a background colour taken from the icon;
 *  - "Colored cards" reports the icon's background colour as the card colour (the adaptive
 *    background layer, or the sampled colour for other icons). With the System shape the icon is
 *    then drawn as its foreground / glyph only, as the old "Full card" did; any other shape is
 *    applied to the icon as usual, so e.g. a circle icon sits on the coloured card.
 * Results are cached by the caller, so nothing here runs while scrolling.
 */
class IconShaper(private val resources: Resources) {

    fun render(icon: Drawable, sizePx: Int, style: IconStyle, seed: Int): RenderedIcon {
        val adaptive = icon as? AdaptiveIconDrawable
        val shaped = style.shape != IconShape.System
        val bitmap = when {
            // Colored cards + System shape: the glyph alone, which the card colour sits behind.
            style.coloredCards && !shaped -> flatten(adaptive ?: wrapLegacy(icon, sizePx), sizePx, background = false)
            adaptive != null && !shaped -> icon.toBitmap(sizePx, sizePx)
            adaptive == null && !style.force -> icon.toBitmap(sizePx, sizePx)
            else -> {
                val layers = adaptive ?: wrapLegacy(icon, sizePx)
                // System shape: the platform applies the device's own mask.
                if (!shaped) layers.toBitmap(sizePx, sizePx) else maskToShape(layers, sizePx, style.shape, seed)
            }
        }
        if (!style.coloredCards) return RenderedIcon(bitmap)
        val background = backgroundColor(adaptive ?: wrapLegacy(icon, sizePx))
        return RenderedIcon(
            bitmap = bitmap,
            cardColor = background,
            darkLabel = contrastRatio(DARK_LABEL, background) >= contrastRatio(Color.WHITE, background),
        )
    }

    /**
     * A contact's picture (photo or letter fallback) as a square [Bitmap], cut to the icon shape in
     * [style] exactly like an app icon: a chosen shape uses [iconShapePath]; the System shape uses the
     * device's own adaptive-icon mask. The picture fills the shape edge to edge (no adaptive overscan),
     * and "Colored cards" doesn't change the picture itself (contacts fill their card separately).
     * [sizePx] defaults to the picture's own size.
     */
    fun renderContact(picture: Bitmap, style: IconStyle, seed: Int, sizePx: Int = min(picture.width, picture.height)): Bitmap {
        val square = if (picture.width == sizePx && picture.height == sizePx) picture
        else Bitmap.createScaledBitmap(picture, sizePx, sizePx, true)
        val out = createBitmap(sizePx, sizePx)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val path = if (contactMaskShape(style) == IconShape.System) systemMaskPath(sizePx)
        else iconShapePath(style.shape, sizePx.toFloat(), seed)
        Canvas(out).drawPath(path, paint)
        if (square !== picture) square.recycle()
        return out
    }

    /** The device's adaptive-icon mask, scaled from its 100 x 100 definition to [sizePx]. */
    private fun systemMaskPath(sizePx: Int): Path {
        val mask = Path(AdaptiveIconDrawable(null, null).iconMask)
        val scale = sizePx / SYSTEM_MASK_SIZE
        mask.transform(Matrix().apply { setScale(scale, scale) })
        return mask
    }

    /** Cuts the flattened adaptive icon out with the anti-aliased outline of [shape]. */
    private fun maskToShape(layers: AdaptiveIconDrawable, sizePx: Int, shape: IconShape, seed: Int): Bitmap {
        val flat = flatten(layers, sizePx, background = true)
        val out = createBitmap(sizePx, sizePx)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(flat, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        Canvas(out).drawPath(iconShapePath(shape, sizePx.toFloat(), seed), paint)
        flat.recycle()
        return out
    }

    /**
     * Draws the adaptive layers over the 108dp-style canvas (the visible area is the centre
     * 72/108) into a [sizePx] bitmap.
     */
    private fun flatten(layers: AdaptiveIconDrawable, sizePx: Int, background: Boolean): Bitmap {
        val flat = createBitmap(sizePx, sizePx)
        val canvas = Canvas(flat)
        val pad = (sizePx * LAYER_OVERSCAN).roundToInt()
        if (background) layers.background?.apply { setBounds(-pad, -pad, sizePx + pad, sizePx + pad); draw(canvas) }
        layers.foreground?.apply { setBounds(-pad, -pad, sizePx + pad, sizePx + pad); draw(canvas) }
        return flat
    }

    /** The background layer's colour: exact for a colour, otherwise its average; falls back to the glyph. */
    private fun backgroundColor(layers: AdaptiveIconDrawable): Int {
        val bg = layers.background
        if (bg is ColorDrawable && Color.alpha(bg.color) >= 250) return bg.color or 0xFF000000.toInt()
        if (bg != null) {
            averageColor(bg.toBitmap(PROBE, PROBE))?.let { return it }
        }
        return averageColor(flatten(layers, PROBE, background = false)) ?: Color.DKGRAY
    }

    /** Average colour of the opaque-ish pixels, or null if there are none. */
    private fun averageColor(bitmap: Bitmap): Int? {
        val probe = if (bitmap.width == PROBE && bitmap.height == PROBE) bitmap
        else Bitmap.createScaledBitmap(bitmap, PROBE, PROBE, true)
        var count = 0L
        var r = 0L
        var g = 0L
        var b = 0L
        for (y in 0 until PROBE) for (x in 0 until PROBE) {
            val p = probe.getPixel(x, y)
            if (Color.alpha(p) >= 128) {
                count++
                r += Color.red(p)
                g += Color.green(p)
                b += Color.blue(p)
            }
        }
        if (probe !== bitmap) probe.recycle()
        if (count == 0L) return null
        return Color.rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt())
    }

    private fun contrastRatio(a: Int, b: Int): Double {
        val la = ColorUtils.calculateLuminance(a)
        val lb = ColorUtils.calculateLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** Wraps a non-adaptive icon as adaptive layers: a background colour plus the icon, inset. */
    private fun wrapLegacy(icon: Drawable, sizePx: Int): AdaptiveIconDrawable {
        val bitmap = icon.toBitmap(sizePx, sizePx)
        val probe = Bitmap.createScaledBitmap(bitmap, PROBE, PROBE, true)
        var opaque = 0
        for (y in 0 until PROBE) for (x in 0 until PROBE) {
            if (Color.alpha(probe.getPixel(x, y)) >= 250) opaque++
        }
        val sampled = averageColor(probe)
        probe.recycle()
        var background = sampled ?: Color.DKGRAY
        // A near-white average (e.g. a white glyph) would vanish, so put it on a dark background.
        if (sampled != null && ColorUtils.calculateLuminance(background) > 0.82) background = Color.rgb(48, 48, 52)

        // Full-bleed icons fill the visible area; icons with transparency sit smaller inside it.
        val fullBleed = opaque >= PROBE * PROBE * 0.9
        val inset = if (fullBleed) 0.1667f else 0.2222f
        return AdaptiveIconDrawable(
            ColorDrawable(background),
            InsetDrawable(BitmapDrawable(resources, bitmap), inset),
        )
    }

    companion object {
        private const val PROBE = 24
        private const val LAYER_OVERSCAN = 0.25f

        /** The coordinate space of [AdaptiveIconDrawable.getIconMask]. */
        private const val SYSTEM_MASK_SIZE = 100f

        /** Near-black label colour on light "Colored cards" backgrounds. */
        val DARK_LABEL: Int = Color.rgb(17, 17, 17)
    }
}
