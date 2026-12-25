package com.psyberition.arcessa.ui

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The launcher's small shared animation system: one set of springs and sizes, so every card moves the
 * same way, and one switch ([LocalAnimatorScale]) that follows the system "Animator duration scale" and
 * "Remove animations" setting. With the scale at 0 nothing animates.
 */
object Motion {
    /** Scale of a card while a finger is on it. */
    const val PressedScale = 0.95f

    /** Scale of a card whose context menu is open (see [selectedAccent]). */
    const val SelectedScale = 0.94f

    /** Press-in: quick and firm. */
    val PressIn: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh)

    /** Press-out: springs past 1 and settles, the "bounce". */
    val BounceOut: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)

    /** Selecting and deselecting a card. */
    val Select: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)

    /** Cards of a list sliding to their new places: no overshoot, so they move as little as possible. */
    val Place: FiniteAnimationSpec<IntOffset> =
        spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, IntOffset.VisibilityThreshold)

    /** A bottom sheet (the Call / Message chooser) sliding up: no overshoot. */
    val Sheet: FiniteAnimationSpec<IntOffset> =
        spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, IntOffset.VisibilityThreshold)

    /** Widget resize handles springing in, and growing or stepping back while one is dragged (#146). */
    val ResizePop: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)

    /**
     * Widget resize handles grabbed, snapping to a cell and let go (#165): the same medium bounce as [ResizePop],
     * kept separate so the handle bounce can be tuned on its own.
     */
    val ResizeHandleSpring: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium)

    /** Cards arriving when a page opens. */
    val Enter: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)

    /** How far (dp) arriving cards travel. */
    val EnterOffset: Dp = 28.dp

    /** The longest the press-in may delay a launch, in milliseconds. */
    const val MaxPressInMillis = 45

    /** Pause between neighbouring rows arriving, and the cap on the total stagger. */
    private const val ENTER_STEP_MILLIS = 22
    private const val ENTER_MAX_STAGGER_MILLIS = 220

    /** Rows composed within this long after a page opens are "arriving"; later ones (scrolling) just appear. */
    const val ENTER_WINDOW_MILLIS = 500L

    /** When row [index] (0 = nearest the search bar) starts arriving. */
    fun enterDelayMillis(index: Int): Int =
        (index.coerceAtLeast(0) * ENTER_STEP_MILLIS).coerceAtMost(ENTER_MAX_STAGGER_MILLIS)

    /** Whether animations run at all for this system animator scale (0 = "Remove animations"). */
    fun enabled(animatorScale: Float): Boolean = animatorScale > 0f

    /** The scale of the card for the current touch state: a menu open beats a finger down. */
    fun targetScale(selected: Boolean, pressed: Boolean): Float = when {
        selected -> SelectedScale
        pressed -> PressedScale
        else -> 1f
    }
}

/** The system's animator duration scale; 0 means animations are removed. */
val LocalAnimatorScale = staticCompositionLocalOf { 1f }

/** True unless the system removed animations. */
val animationsEnabled: Boolean
    @Composable get() = Motion.enabled(LocalAnimatorScale.current)

/** Provides [LocalAnimatorScale], kept up to date while the setting changes. */
@Composable
fun ProvideMotion(content: @Composable () -> Unit) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(readAnimatorScale(context.contentResolver)) }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scale = readAnimatorScale(resolver)
            }
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        scale = readAnimatorScale(resolver)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    CompositionLocalProvider(LocalAnimatorScale provides scale, content = content)
}

private fun readAnimatorScale(resolver: android.content.ContentResolver): Float =
    runCatching { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)

/** The Material You accent (the wallpaper's primary colour, Android 12+); white before that. */
@Composable
fun rememberAccentColor(): Color {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val fallback = MaterialTheme.colorScheme.primary
    return remember(context, dark, fallback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).primary
        } else {
            fallback
        }
    }
}

/**
 * Marks a card as selected: it shrinks a little and gets a Material You accent border, springing in and
 * out. Reusable for anything that can be "the selected one" (a context menu's app now, tags later).
 * Apply it outside any clip, and give it the card's [shape].
 */
@Composable
fun Modifier.selectedAccent(selected: Boolean, shape: Shape): Modifier {
    val on = animationsEnabled
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (on) Motion.Select else tween(0),
        label = "selected",
    )
    val accent = rememberAccentColor()
    return this
        .graphicsLayer {
            val scale = 1f - (1f - Motion.SelectedScale) * progress
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (progress > 0.001f) {
                val width = SelectedBorderWidth.toPx()
                val inner = Size(size.width - width, size.height - width)
                val outline = shape.createOutline(inner, layoutDirection, this)
                translate(width / 2, width / 2) {
                    drawOutline(outline, accent.copy(alpha = progress.coerceIn(0f, 1f)), style = Stroke(width))
                }
            }
        }
}

private val SelectedBorderWidth = 2.dp

/**
 * A card's press feedback: it dips while a finger is down and springs back past full size when
 * released. [click] runs the tap action after the dip (at most [Motion.MaxPressInMillis] later; usually
 * at once, as the dip started on touch-down), with the bounce playing as the app opens.
 * With animations removed it is a plain click.
 */
@Stable
class PressMotion internal constructor(
    val interactionSource: MutableInteractionSource,
    private val scale: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    private val onClickRun: (action: () -> Unit) -> Unit,
) {
    /** The scale modifier; goes before the card's clip and background. */
    val modifier: Modifier = Modifier.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }

    fun click(action: () -> Unit) = onClickRun(action)
}

private class ClickState { var clicking = false }

@Composable
fun rememberPressMotion(): PressMotion {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val on = animationsEnabled
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val state = remember { ClickState() }

    LaunchedEffect(pressed, on) {
        if (state.clicking) return@LaunchedEffect // the tap action plays its own bounce
        if (!on) {
            scale.snapTo(1f)
        } else {
            val target = Motion.targetScale(selected = false, pressed = pressed)
            scale.animateTo(target, if (pressed) Motion.PressIn else Motion.BounceOut)
        }
    }

    return remember(interactionSource, scale, on) {
        PressMotion(interactionSource, scale) { action ->
            if (!on) {
                action()
            } else {
                state.clicking = true
                scope.launch {
                    try {
                        if (scale.value > Motion.PressedScale + 0.02f) {
                            scale.animateTo(Motion.PressedScale, tween(Motion.MaxPressInMillis))
                        }
                        action()
                        scale.animateTo(1f, Motion.BounceOut)
                    } finally {
                        state.clicking = false
                    }
                }
            }
        }
    }
}

/**
 * Cards arriving when a page opens: each fades in while rising a short way, bottom rows first. [play] is
 * decided once, when the row is first composed (see [Motion.ENTER_WINDOW_MILLIS]); [index] is the row's
 * distance from the bottom. Does nothing when animations are removed.
 */
@Composable
fun Modifier.arrive(index: Int, play: Boolean): Modifier {
    val on = animationsEnabled && play
    val progress = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(Motion.enterDelayMillis(index).toLong())
            progress.animateTo(1f, Motion.Enter)
        }
    }
    if (!on) return this
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * Motion.EnterOffset.toPx()
    }
}
