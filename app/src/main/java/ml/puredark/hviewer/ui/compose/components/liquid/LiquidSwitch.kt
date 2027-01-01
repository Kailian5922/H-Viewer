/*
 * Drag deformation adapted from the LiquidToggle example in
 * Kyant0/AndroidLiquidGlass (https://github.com/Kyant0/AndroidLiquidGlass),
 * Apache License 2.0. Only the liquid motion is kept (follow-finger drag,
 * velocity stretch, press swell, snap on release); the thumb is a solid
 * theme color, no glass material.
 */
package ml.puredark.hviewer.ui.compose.components.liquid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp

/**
 * Liquid-motion switch: drag the thumb follow-finger (it stretches with
 * velocity and swells while pressed) and release to snap on/off, or tap
 * to toggle. [onCheckedChange] fires once, only when the settled state
 * actually changes, so a half-drag that springs back never toggles
 * (important for WARP/VLESS start/stop).
 */
@Composable
fun LiquidSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainer
    // Material thumb colors: soft outline when off, onPrimary when on
    // (dark green in dark theme, never glaring pure white at night).
    val thumbOffColor = MaterialTheme.colorScheme.outline
    val thumbOnColor = MaterialTheme.colorScheme.onPrimary
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20f.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    // The drag callbacks below are remembered once; read the latest
    // checked/callback through updated state so a tap never toggles
    // against a stale value (which flashed the thumb back).
    val currentChecked by rememberUpdatedState(checked)
    val currentOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val currentIsLtr by rememberUpdatedState(isLtr)
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }
    var reconcileToken by remember { mutableStateOf(0) }
    val interactive = enabled && onCheckedChange != null

    val dampedDragAnimation = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.3f,
            onDragStarted = {},
            onDragStopped = {
                if (didDrag) {
                    fraction = if (fraction >= 0.5f) 1f else 0f
                    didDrag = false
                } else {
                    fraction = if (currentChecked) 0f else 1f
                }
                settleToValue(fraction)
                val target = fraction == 1f
                if (target != currentChecked) currentOnCheckedChange?.invoke(target)
                reconcileToken++
            },
            onDragAborted = {
                didDrag = false
                val target = if (currentChecked) 1f else 0f
                fraction = target
                settleToValue(target)
            },
            onDrag = { _, dragAmount ->
                if (!didDrag) {
                    didDrag = dragAmount.x != 0f
                }
                val delta = dragAmount.x / dragWidth
                fraction = if (currentIsLtr) {
                    (fraction + delta).fastCoerceIn(0f, 1f)
                } else {
                    (fraction - delta).fastCoerceIn(0f, 1f)
                }
                snapToValue(fraction)
            },
        )
    }

    // External state changes and rejected/deferred toggles: reconcile thumb back to checked.
    LaunchedEffect(checked, reconcileToken) {
        val target = if (checked) 1f else 0f
        if (target != fraction) {
            fraction = target
            dampedDragAnimation.settleToValue(target)
        }
    }

    val capsule = RoundedCornerShape(percent = 50)

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .semantics {
                role = Role.Switch
                toggleableState =
                    if (checked) ToggleableState.On else ToggleableState.Off
            }
            .then(if (interactive) dampedDragAnimation.modifier else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Track color follows the drag progress.
        Box(
            Modifier
                .clip(capsule)
                .drawBehind {
                    drawRect(lerp(trackColor, accentColor, dampedDragAnimation.value))
                }
                .size(52f.dp, 32f.dp),
        )
        // Solid round thumb (stretches only while dragging); liquid feel
        // comes from press swell + velocity stretch.
        Box(
            Modifier
                .graphicsLayer {
                    val padding = 4f.dp.toPx()
                    translationX = if (isLtr) {
                        lerp(padding, padding + dragWidth, dampedDragAnimation.value)
                    } else {
                        lerp(-padding, -(padding + dragWidth), dampedDragAnimation.value)
                    }
                    scaleX = dampedDragAnimation.scaleX
                    scaleY = dampedDragAnimation.scaleY
                    val velocity = dampedDragAnimation.velocity / 50f
                    scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                    scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                }
                .shadow(elevation = 2.dp, shape = CircleShape)
                .clip(CircleShape)
                .drawBehind {
                    drawRect(lerp(thumbOffColor, thumbOnColor, dampedDragAnimation.value))
                }
                .size(24f.dp),
        )
    }
}
