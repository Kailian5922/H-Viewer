package ml.puredark.hviewer.ui.compose.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.min

enum class PatternDisplayMode {
    Normal,
    Correct,
    Wrong,
}

/**
 * Pure Jetpack Compose M3E 3x3 pattern lock grid.
 *
 * Cell indices are 0..8 in row-major order (`row * 3 + col`), matching AOSP LockPatternView
 * and `me.zhanghai.android.patternlock.PatternUtils`. Automatically connects intermediate
 * skipped dots (e.g., 0->2 adds 1, 0->8 adds 4, 2->6 adds 4, 3->5 adds 4).
 */
@Composable
fun PatternLockGrid(
    modifier: Modifier = Modifier,
    displayMode: PatternDisplayMode = PatternDisplayMode.Normal,
    enabled: Boolean = true,
    clearTrigger: Int = 0,
    onPatternStart: () -> Unit = {},
    onPatternComplete: (List<Int>) -> Unit,
) {
    val view = LocalView.current
    val selectedCells = remember { mutableStateListOf<Int>() }
    val linePath = remember { Path() }
    var isDragging by remember { mutableStateOf(false) }
    var currentPointer by remember { mutableStateOf<Offset?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnPatternStart by rememberUpdatedState(onPatternStart)
    val currentOnPatternComplete by rememberUpdatedState(onPatternComplete)

    LaunchedEffect(clearTrigger) {
        if (clearTrigger > 0 && !isDragging) {
            selectedCells.clear()
            currentPointer = null
        }
    }

    val targetActiveColor = when (displayMode) {
        PatternDisplayMode.Normal -> MaterialTheme.colorScheme.primary
        PatternDisplayMode.Correct -> MaterialTheme.colorScheme.primary
        PatternDisplayMode.Wrong -> MaterialTheme.colorScheme.error
    }
    val activeColor by animateColorAsState(
        targetValue = targetActiveColor,
        animationSpec = tween(durationMillis = 160),
        label = "pattern_active_color",
    )
    val inactiveDotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    val inactiveRingColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)

    // Per-cell spring animation for expressive dot scale & halo expansion
    val cellProgress = List(9) { index ->
        val selected = index in selectedCells
        animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
            label = "pattern_cell_$index",
        ).value
    }

    fun cellCenter(index: Int, width: Float, height: Float): Offset {
        val gridSize = min(width, height)
        val offsetX = (width - gridSize) / 2f
        val offsetY = (height - gridSize) / 2f
        val cellSize = gridSize / 3f
        val row = index / 3
        val col = index % 3
        return Offset(
            x = offsetX + cellSize * (col + 0.5f),
            y = offsetY + cellSize * (row + 0.5f),
        )
    }

    fun hitTestCell(position: Offset): Int? {
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        if (w <= 0f || h <= 0f) return null
        val cellSize = min(w, h) / 3f
        // 0.32 * cellSize gives generous touch targets while keeping knight moves clear
        // (distance from knight-move chord to adjacent dots is ~0.447 * cellSize).
        val hitRadius = cellSize * 0.32f
        for (i in 0 until 9) {
            val center = cellCenter(i, w, h)
            if (hypot(position.x - center.x, position.y - center.y) <= hitRadius) {
                return i
            }
        }
        return null
    }

    fun addCellWithIntermediate(cellIndex: Int) {
        if (cellIndex in selectedCells) return
        if (selectedCells.isNotEmpty()) {
            val prev = selectedCells.last()
            val mid = intermediateCell(prev, cellIndex)
            if (mid != null && mid !in selectedCells) {
                selectedCells.add(mid)
            }
        }
        selectedCells.add(cellIndex)
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = "图案解锁区域" }
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUpIgnoreConsumed() || !change.pressed) break
                        }
                        return@awaitEachGesture
                    }

                    selectedCells.clear()
                    isDragging = true
                    currentPointer = down.position
                    currentOnPatternStart()

                    hitTestCell(down.position)?.let { addCellWithIntermediate(it) }
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed() || !change.pressed) {
                            change.consume()
                            break
                        }
                        change.consume()
                        currentPointer = change.position
                        hitTestCell(change.position)?.let { addCellWithIntermediate(it) }
                    }

                    isDragging = false
                    currentPointer = null
                    if (selectedCells.isNotEmpty()) {
                        currentOnPatternComplete(selectedCells.toList())
                    }
                }
            },
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val lineWidthPx = 4.dp.toPx()
        val inactiveDotRadius = 6.dp.toPx()
        val activeDotRadius = 8.5.dp.toPx()
        val inactiveHaloRadius = 22.dp.toPx()
        val activeHaloRadius = 26.dp.toPx()

        // 1. Draw connecting path (and live trailing segment to finger while dragging)
        if (selectedCells.isNotEmpty()) {
            linePath.reset()
            val firstCenter = cellCenter(selectedCells[0], w, h)
            linePath.moveTo(firstCenter.x, firstCenter.y)
            for (i in 1 until selectedCells.size) {
                val c = cellCenter(selectedCells[i], w, h)
                linePath.lineTo(c.x, c.y)
            }
            val pointer = currentPointer
            if (isDragging && pointer != null) {
                linePath.lineTo(pointer.x, pointer.y)
            }
            drawPath(
                path = linePath,
                color = activeColor.copy(alpha = 0.65f),
                style = Stroke(
                    width = lineWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        // 2. Draw all 9 dots with M3E subtle resting target and spring-animated active halo
        for (i in 0 until 9) {
            val center = cellCenter(i, w, h)
            val progress = cellProgress[i].coerceIn(0f, 1.35f)
            val isSelected = i in selectedCells

            if (isSelected || progress > 0.01f) {
                drawCircle(
                    color = activeColor.copy(alpha = (0.20f * progress).coerceIn(0f, 0.24f)),
                    radius = inactiveHaloRadius + (activeHaloRadius - inactiveHaloRadius) * progress,
                    center = center,
                )
            } else {
                drawCircle(
                    color = inactiveRingColor,
                    radius = inactiveHaloRadius,
                    center = center,
                )
            }

            val dotRadius = inactiveDotRadius + (activeDotRadius - inactiveDotRadius) * progress
            val dotColor = if (isSelected) activeColor else inactiveDotColor
            drawCircle(
                color = dotColor,
                radius = dotRadius,
                center = center,
            )
        }
    }
}

/**
 * Returns the intermediate skipped dot index between [from] and [to] on a 3x3 grid,
 * or null if the two cells are adjacent or form a knight's move.
 */
internal fun intermediateCell(from: Int, to: Int): Int? {
    if (from == to) return null
    val r1 = from / 3
    val c1 = from % 3
    val r2 = to / 3
    val c2 = to % 3
    if ((r1 + r2) % 2 == 0 && (c1 + c2) % 2 == 0) {
        val midRow = (r1 + r2) / 2
        val midCol = (c1 + c2) / 2
        return midRow * 3 + midCol
    }
    return null
}
