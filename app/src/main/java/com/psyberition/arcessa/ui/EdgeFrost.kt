package com.psyberition.arcessa.ui

import android.os.Build
import androidx.compose.animation.core.EaseInOut
import androidx.compose.foundation.lazy.LazyListState
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** Growth rate of the exponential falloff. Larger = stays fainter for longer near the resting cards. */
internal const val FrostExponentialK = 3f

/**
 * How far the list has to scroll away from its nearer end, in dp, before the frost has grown back
 * to the full strip (#170). Short enough that the blur is clearly visible soon after scrolling
 * begins, long enough that the growth is a gradual slide rather than a jump.
 */
internal const val FrostScrollRampDp = 72f

/** Number of gradient stops used to sample the falloff inside the active part of a strip. */
private const val FrostGradientStops = 24

/**
 * Android's blur takes a Gaussian sigma. The old Haze shader used radius / 2 as sigma, so the
 * look of [EdgeFrostBlurRadius] is kept by scaling it the same way.
 */
private const val BlurSigmaFactor = 0.5f

/**
 * Exponential falloff (#151): [s] is 0 at the inner start of the active frost (the resting edge of
 * the cards) and 1 at the screen edge. 0 at s = 0, 1 at s = 1, flat near s = 0 so the frost starts
 * very subtly and only gets strong close to the screen edge.
 */
internal fun frostFalloff(s: Float): Float {
    val x = s.coerceIn(0f, 1f)
    val k = FrostExponentialK
    return ((exp(k * x) - 1f) / (exp(k) - 1f)).coerceIn(0f, 1f)
}

/**
 * How strong the frost is at [distanceFromEdge] px from the screen edge, for a strip whose active
 * part (from the screen edge to where the resting cards start) is [activePx] long: 0 at and beyond
 * [activePx], 1 at the screen edge, shaped by [frostFalloff] in between.
 */
internal fun edgeIntensity(distanceFromEdge: Float, activePx: Float): Float =
    edgeIntensity(distanceFromEdge, activePx, scrollProgress = 0f)

/**
 * Frost strength at [distanceFromEdge] for an active part of [activePx].
 *
 * [scrollProgress] 0 keeps the #151 exponential falloff, which stays faint near the resting cards.
 * [scrollProgress] 1 uses the EaseInOut falloff the strips had before #151, which is clearly
 * visible across the strip. In between, the two curves are blended, so the strength never jumps
 * as scrolling starts or stops (#170).
 */
internal fun edgeIntensity(distanceFromEdge: Float, activePx: Float, scrollProgress: Float): Float {
    if (activePx <= 0f || distanceFromEdge >= activePx) return 0f
    if (distanceFromEdge <= 0f) return 1f
    val s = 1f - distanceFromEdge / activePx
    val resting = frostFalloff(s)
    val scrolling = 1f - EaseInOut.transform((1f - s).coerceIn(0f, 1f))
    val p = scrollProgress.coerceIn(0f, 1f)
    return (resting + (scrolling - resting) * p).coerceIn(0f, 1f)
}

/**
 * How far the reversed grid has scrolled away from its bottom rest, in px: 0 while the first row
 * is at rest, then the first row's scroll offset, plus whole rows once the first row has left.
 */
internal fun frostDistanceFromStart(firstVisibleIndex: Int, firstVisibleOffsetPx: Int, rowExtentPx: Float): Float {
    val offset = firstVisibleOffsetPx.coerceAtLeast(0).toFloat()
    if (firstVisibleIndex <= 0) return offset
    return firstVisibleIndex * rowExtentPx.coerceAtLeast(0f) + offset
}

/**
 * How far the reversed grid is from its top end, in px. The last row rests with its top at
 * [restTopPx]. [lastItemTopPx] is null when that row is not on screen, which means the end is far.
 */
internal fun frostDistanceFromEnd(lastItemTopPx: Float?, restTopPx: Float): Float {
    if (lastItemTopPx == null) return Float.POSITIVE_INFINITY
    return abs(lastItemTopPx - restTopPx)
}

/**
 * Visual top of a list item, in px from the top of the list.
 *
 * [LazyListItemInfo.offset][androidx.compose.foundation.lazy.LazyListItemInfo.offset] is relative
 * to the content start, [beforeContentPaddingPx] inward from the start edge, and the content area
 * ends at [viewportEndOffsetPx] (the viewport size minus the before content padding). A reversed
 * list measures [offsetPx] from the content end, so its visual top is [viewportEndOffsetPx] minus
 * the offset and the item size. Using the viewport height instead would be off by the before
 * content padding, which in a reversed list is the bottom padding (#170).
 */
internal fun frostItemVisualTop(
    offsetPx: Int,
    sizePx: Int,
    viewportEndOffsetPx: Int,
    beforeContentPaddingPx: Int,
    reverseLayout: Boolean,
): Float =
    if (reverseLayout) (viewportEndOffsetPx - offsetPx - sizePx).toFloat()
    else (offsetPx + beforeContentPaddingPx).toFloat()

/**
 * 0 when the grid rests at either end (a full page at rest, #151), rising smoothly to 1 once it
 * has scrolled [rampPx] away from the nearer end (#170). Smoothstep keeps the slope at 0 at both
 * ends of the ramp, so the frost neither pops on nor snaps off.
 */
internal fun frostScrollProgress(distanceFromStartPx: Float, distanceFromEndPx: Float, rampPx: Float): Float {
    val d = min(distanceFromStartPx, distanceFromEndPx).coerceAtLeast(0f)
    if (!d.isFinite()) return 1f
    if (rampPx <= 0f) return if (d > 0f) 1f else 0f
    val t = (d / rampPx).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Length of the active frost, from the screen edge inward. At rest ([scrollProgress] 0) it stops
 * at [restInsetPx], where the cards rest, so they stay crisp. As the grid scrolls it grows toward
 * the full [stripPx], so cards moving through the edge are blurred over the whole strip (#170).
 */
internal fun frostActiveExtent(restInsetPx: Float, stripPx: Float, scrollProgress: Float): Float {
    val strip = stripPx.coerceAtLeast(0f)
    val rest = restInsetPx.coerceIn(0f, strip)
    val p = scrollProgress.coerceIn(0f, 1f)
    return rest + (strip - rest) * p
}

/**
 * Vertical gradient over a strip of [heightPx], in strip-local coordinates (y = 0 is the strip's
 * top). It is [color] at the screen edge, eases exponentially to transparent at [activePx] from the
 * screen edge, and stays transparent from there to the inner end of the strip. [edgeAtTop] says
 * which end of the strip touches the screen edge.
 */
private fun edgeGradient(color: Color, heightPx: Float, activePx: Float, edgeAtTop: Boolean, scrollProgress: Float): Brush {
    val h = heightPx.coerceAtLeast(1f)
    val active = activePx.coerceIn(0f, h)
    val samples = ArrayList<Pair<Float, Color>>(FrostGradientStops + 3)
    for (i in 0..FrostGradientStops) {
        val d = active * i / FrostGradientStops
        val y = if (edgeAtTop) d else h - d
        samples += (y / h) to color.copy(alpha = color.alpha * edgeIntensity(d, active, scrollProgress))
    }
    // The inner end of the strip, past the active part, is fully transparent.
    samples += (if (edgeAtTop) 1f else 0f) to Color.Transparent
    val stops = samples.distinctBy { it.first }.sortedBy { it.first }.toTypedArray()
    return Brush.verticalGradient(colorStops = stops, startY = 0f, endY = h)
}

/**
 * Grok-style frost at the top and bottom screen edges, applied to the scrolling content itself.
 *
 * Both strips are strongest at the screen edge and ease to zero toward the middle of the screen:
 * inside a strip the sharp content is faded out and a blurred copy of the same content is faded
 * in with the same eased mask, and a dark scrim (also strongest at the edge) goes on top.
 * The blurred copy is a separate layer with a Clamp-edge blur, so the content at the very edge
 * of the screen is blurred like everywhere else instead of fading to nothing.
 *
 * The content is recorded once into a graphics layer and drawn up to three times; scroll state is
 * never read in composition. Below API 31 there is no blur: the sharp content stays and only the
 * (fallback-strength) scrim is drawn.
 *
 * [topHeight] and [bottomHeight] are the full strip heights including the system bars.
 *
 * [topRestInset] and [bottomRestInset] are the distances from the screen edges to where the cards
 * rest on a full page (the grid's content padding). The frost only acts between the screen edge and
 * that resting edge, so resting cards stay crisp and only cards scrolling past it blur and fade
 * (#151). Pass the strip height to use the whole strip.
 *
 * [scrollState] is the reversed grid this frost is drawn on. While it rests at either end the
 * frost stays inside the resting edge. As it scrolls away from both ends, the frost grows back
 * out to the full strip and its falloff eases toward the stronger pre-#151 curve, so the blur
 * while scrolling is clearly visible and spreads over a long enough distance not to flicker
 * (#170). The scroll position is read only while drawing, and the growth follows the scroll
 * distance continuously. Null (a page that does not scroll, like the Grid home) keeps the
 * resting frost.
 */
@Composable
fun Modifier.edgeFrost(
    topHeight: Dp,
    bottomHeight: Dp,
    topRestInset: Dp = topHeight,
    bottomRestInset: Dp = bottomHeight,
    blurRadius: Dp = EdgeFrostBlurRadius,
    scrimEdgeAlpha: Float = EdgeFrostScrimEdgeAlpha,
    scrollState: LazyListState? = null,
): Modifier {
    val density = LocalDensity.current
    val topPx = with(density) { topHeight.toPx() }
    val bottomPx = with(density) { bottomHeight.toPx() }
    val topActivePx = with(density) { topRestInset.toPx() }
    val bottomActivePx = with(density) { bottomRestInset.toPx() }
    val sigmaPx = with(density) { blurRadius.toPx() } * BlurSigmaFactor
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val source = rememberGraphicsLayer()
    val topBlur = rememberGraphicsLayer()
    val bottomBlur = rememberGraphicsLayer()
    val layerPaint = remember { Paint() }

    val blurEffect = remember(sigmaPx, canBlur) {
        if (canBlur) BlurEffect(sigmaPx, sigmaPx, TileMode.Clamp) else null
    }
    SideEffect {
        for (layer in arrayOf(topBlur, bottomBlur)) {
            layer.renderEffect = blurEffect
            layer.clip = true
        }
    }

    val scrimColor = Color.Black.copy(alpha = if (canBlur) scrimEdgeAlpha else EdgeFrostFallbackTint.alpha)
    val rampPx = with(density) { FrostScrollRampDp.dp.toPx() }
    // Resting brushes, used as they are whenever the grid is at rest or there is no scroll state.
    val topMask = remember(topPx, topActivePx) { edgeGradient(Color.Black, topPx, topActivePx, edgeAtTop = true, scrollProgress = 0f) }
    val bottomMask = remember(bottomPx, bottomActivePx) { edgeGradient(Color.Black, bottomPx, bottomActivePx, edgeAtTop = false, scrollProgress = 0f) }
    val topScrim = remember(topPx, topActivePx, scrimColor) { edgeGradient(scrimColor, topPx, topActivePx, edgeAtTop = true, scrollProgress = 0f) }
    val bottomScrim = remember(bottomPx, bottomActivePx, scrimColor) { edgeGradient(scrimColor, bottomPx, bottomActivePx, edgeAtTop = false, scrollProgress = 0f) }

    return this.drawWithContent {
        val w = size.width
        val h = size.height
        val th = topPx.coerceIn(0f, h)
        val bh = bottomPx.coerceIn(0f, h - th)

        val progress = if (scrollState == null) 0f else frostScrollProgress(scrollState, topActivePx, rampPx)
        val scrolling = progress > 0f
        val topActive = if (scrolling) frostActiveExtent(topActivePx, th, progress) else topActivePx
        val bottomActive = if (scrolling) frostActiveExtent(bottomActivePx, bh, progress) else bottomActivePx
        val topMaskNow = if (scrolling) edgeGradient(Color.Black, th, topActive, edgeAtTop = true, scrollProgress = progress) else topMask
        val bottomMaskNow = if (scrolling) edgeGradient(Color.Black, bh, bottomActive, edgeAtTop = false, scrollProgress = progress) else bottomMask
        val topScrimNow = if (scrolling) edgeGradient(scrimColor, th, topActive, edgeAtTop = true, scrollProgress = progress) else topScrim
        val bottomScrimNow = if (scrolling) edgeGradient(scrimColor, bh, bottomActive, edgeAtTop = false, scrollProgress = progress) else bottomScrim

        if (!canBlur) {
            drawContent()
        } else {
            source.record(size = IntSize(w.toInt(), h.toInt())) { this@drawWithContent.drawContent() }
            // Middle of the screen: the sharp content, untouched.
            clipRect(top = th, bottom = h - bh) { drawLayer(source) }
            drawBlurStrip(source, topBlur, 0f, th, topMaskNow, layerPaint)
            drawBlurStrip(source, bottomBlur, h - bh, bh, bottomMaskNow, layerPaint)
        }
        translate(top = 0f) { drawRect(topScrimNow, size = Size(w, th)) }
        translate(top = h - bh) { drawRect(bottomScrimNow, size = Size(w, bh)) }
    }
}

/**
 * Draws one frost strip of [height] starting at screen y = [top]: the sharp [source] content faded
 * out by [mask] (1 at the screen edge), plus a blurred copy faded in by the same mask.
 * [blurLayer] must have the blur render effect.
 */
private fun DrawScope.drawBlurStrip(
    source: GraphicsLayer,
    blurLayer: GraphicsLayer,
    top: Float,
    height: Float,
    mask: Brush,
    paint: Paint,
) {
    if (height <= 0f) return
    val stripSize = Size(size.width, height)
    val bounds = Rect(0f, 0f, stripSize.width, stripSize.height)

    blurLayer.record(size = IntSize(stripSize.width.toInt(), height.toInt())) {
        translate(top = -top) { drawLayer(source) }
    }

    translate(top = top) {
        // Strip composite: sharp * (1 - mask) + blurred * mask.
        drawIntoCanvas { it.saveLayer(bounds, paint) }
        translate(top = -top) { drawLayer(source) }
        drawRect(mask, size = stripSize, blendMode = BlendMode.DstOut)

        drawIntoCanvas { it.saveLayer(bounds, paint) }
        drawLayer(blurLayer)
        drawRect(EdgeFrostTint, size = stripSize)
        drawRect(mask, size = stripSize, blendMode = BlendMode.DstIn)
        drawIntoCanvas { it.restore() }

        drawIntoCanvas { it.restore() }
    }
}

/**
 * Scroll progress of [state] for the frost. Reads the list layout, so calling it while drawing
 * redraws the frost as the list scrolls without recomposing it.
 */
private fun frostScrollProgress(state: LazyListState, topRestPx: Float, rampPx: Float): Float {
    val info = state.layoutInfo
    val visible = info.visibleItemsInfo
    if (info.totalItemsCount <= 0 || visible.isEmpty()) return 0f
    val spacing = info.mainAxisItemSpacing.toFloat()
    val rowExtent = visible.sumOf { it.size }.toFloat() / visible.size + spacing
    val fromStart = frostDistanceFromStart(
        state.firstVisibleItemIndex,
        state.firstVisibleItemScrollOffset,
        rowExtent,
    )
    val lastIndex = info.totalItemsCount - 1
    val last = visible.firstOrNull { it.index == lastIndex }
    // In a reversed list the padding after the last row is the top content padding.
    val restTop = if (info.reverseLayout) info.afterContentPadding.toFloat() else topRestPx
    val lastTop = last?.let {
        frostItemVisualTop(
            it.offset,
            it.size,
            info.viewportEndOffset,
            info.beforeContentPadding,
            info.reverseLayout,
        )
    }
    val fromEnd = frostDistanceFromEnd(lastTop, restTop)
    return frostScrollProgress(fromStart, fromEnd, rampPx)
}
