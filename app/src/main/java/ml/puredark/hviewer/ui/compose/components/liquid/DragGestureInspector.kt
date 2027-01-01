/*
 * Adapted from Kyant0/AndroidLiquidGlass catalog examples
 * (https://github.com/Kyant0/AndroidLiquidGlass), Apache License 2.0.
 * Gesture arbitration added: a horizontal drag past touch slop is
 * claimed and consumed here (child Main pass runs before the parent
 * pager/scrollable), so dragging a switch inside the WARP/VLESS pager
 * moves the switch instead of flipping the card; a vertical-dominant
 * drag aborts without toggling so lists still scroll. If a parent
 * steals the gesture first, abort instead of settling/toggling.
 */
package ml.puredark.hviewer.ui.compose.components.liquid

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.util.fastFirstOrNull
import kotlin.math.abs

suspend fun PointerInputScope.inspectDragGestures(
    onDragStart: (down: PointerInputChange) -> Unit = {},
    onDragEnd: (change: PointerInputChange) -> Unit = {},
    onDragCancel: () -> Unit = {},
    onDragAbort: () -> Unit = onDragCancel,
    onDrag: (change: PointerInputChange, dragAmount: Offset) -> Unit
) {
    awaitEachGesture {
        val down = awaitFirstDown(false)
        onDragStart(down)
        onDrag(down, Offset.Zero)

        var total = Offset.Zero
        var claimed = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.fastFirstOrNull { it.id == down.id }
            if (change == null) {
                onDragAbort()
                break
            }
            if (change.changedToUpIgnoreConsumed()) {
                if (!claimed && change.isConsumed) {
                    onDragAbort()
                } else {
                    // Always consume the up, tap included, so the click does
                    // not bubble to the card/row underneath (tapping the
                    // WARP switch also opened its management panel).
                    change.consume()
                    onDragEnd(change)
                }
                break
            }
            if (!claimed && change.isConsumed) {
                // Parent (pager/scrollable) took the gesture first.
                onDragAbort()
                break
            }
            val delta = change.positionChange()
            if (delta == Offset.Zero) continue
            total += delta
            if (!claimed) {
                if (total.getDistance() <= viewConfiguration.touchSlop) continue
                if (abs(total.x) < abs(total.y)) {
                    // Vertical scroll intent: hand it back, no toggle.
                    onDragAbort()
                    break
                }
                claimed = true
                change.consume()
                onDrag(change, total)
            } else {
                change.consume()
                onDrag(change, delta)
            }
        }
    }
}
