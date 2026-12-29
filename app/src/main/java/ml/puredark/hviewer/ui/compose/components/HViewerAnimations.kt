package ml.puredark.hviewer.ui.compose.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Open-UI style motion: obvious spring entrance, press squash-and-rebound.
 * Previous entrance was fade + 1/5-height slide with positional reuse in
 * lazy lists, so in practice it was nearly invisible.
 */

/** Staggered entrance: rise 72dp, scale 0.90 -> 1, slight tilt, spring overshoot. */
@Composable
fun Modifier.staggerEnter(
    index: Int,
    replayKey: Any = Unit,
    active: Boolean = true,
    animate: Boolean = true,
): Modifier {
    val progress = remember(replayKey) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(replayKey, active, animate) {
        if (!animate) {
            // Already loaded once: show immediately, never replay on scroll-back.
            progress.snapTo(1f)
            return@LaunchedEffect
        }
        if (!active) {
            progress.snapTo(0f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        val delayMs = if (index in 0 until 12) index * 45L else 0L
        if (delayMs > 0L) delay(delayMs)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.62f,
                stiffness = 240f,
            ),
        )
    }
    val risePx = with(LocalDensity.current) { 72.dp.toPx() }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * risePx
        val s = 0.90f + 0.10f * p
        scaleX = s
        scaleY = s
        rotationZ = (1f - p) * -1.6f
    }
}

/**
 * [staggerEnter] wrapper with play-once semantics, shared by the main
 * list cards and the gallery detail thumbnails so both entrances are
 * identical. [seenKeys] is owned by the screen: first composition of a
 * key animates, scroll-back / tab revisit / appended pages do not
 * replay keys already seen. [active] gates the start (e.g. pager page
 * not yet settled) without consuming the one play.
 */
@Composable
fun EnterAnim(
    index: Int,
    replayKey: Any = Unit,
    seenKeys: MutableSet<String>,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    content: @Composable () -> Unit,
) {
    // remember{} keeps the first-composition verdict stable while this item
    // stays composed; after lazy disposal + scroll-back, seenKeys already
    // contains the key, so the entrance does not replay.
    val shouldAnimate = remember(replayKey) { seenKeys.add(replayKey.toString()) }
    // Latch the first activation: staggerEnter restarts from 0 whenever
    // `active` flips, so once a pager page has activated an item it must
    // stay "active" or returning to the tab would replay the entrance.
    var activated by remember(replayKey) { mutableStateOf(active) }
    SideEffect { if (active && !activated) activated = true }
    Box(
        modifier = modifier
            .staggerEnter(
                index,
                replayKey = replayKey,
                active = active || activated,
                animate = shouldAnimate,
            ),
    ) { content() }
}

/** FAB / hero pop-in: scale 0.4 -> 1 with strong overshoot, after a beat. */
@Composable
fun Modifier.popEnter(delayMillis: Long = 220): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMillis)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.48f,
                stiffness = 300f,
            ),
        )
    }
    val risePx = with(LocalDensity.current) { 36.dp.toPx() }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * risePx
        val s = 0.4f + 0.6f * p
        scaleX = s
        scaleY = s
        rotationZ = (1f - p) * -14f
    }
}

/** Dialog sheet entrance: rise 140dp + scale 0.92, spring overshoot. */
@Composable
fun Modifier.sheetEnter(): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.72f,
                stiffness = 260f,
            ),
        )
    }
    val risePx = with(LocalDensity.current) { 140.dp.toPx() }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * risePx
        val s = 0.92f + 0.08f * p
        scaleX = s
        scaleY = s
    }
}

/** Press squash with spring rebound on release. Share the interaction source with clickable. */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.94f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = if (pressed) 0.9f else 0.45f,
            stiffness = if (pressed) 700f else 380f,
        ),
        label = "pressScale",
    )
    return this.graphicsLayer {
        val scale = scaleState.value
        scaleX = scale
        scaleY = scale
    }
}
