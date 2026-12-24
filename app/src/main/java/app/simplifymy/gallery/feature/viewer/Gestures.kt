package app.simplifymy.gallery.feature.viewer

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

internal fun isSideZone(x: Float, width: Int) = x < width / 3f || x > width * 2f / 3f

internal fun Modifier.verticalSwipe(
    enabled: (start: Offset, size: IntSize) -> Boolean,
    onDrag: (start: Offset, dy: Float) -> Unit,
    onRelease: (dy: Float) -> Unit,
) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var total = Offset.Zero
        var tracking = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed || change.isConsumed || event.changes.count { it.pressed } > 1) break
            total += change.positionChange()
            if (!tracking) {
                if (total.getDistance() < viewConfiguration.touchSlop) continue
                if (!enabled(down.position, size) || abs(total.y) < abs(total.x) * 2) break
                tracking = true
            }
            change.consume()
            onDrag(down.position, total.y)
        }
        if (tracking) onRelease(total.y)
    }
}

internal fun Modifier.instantTap(action: (start: Offset, size: IntSize) -> (() -> Unit)?) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val onTap = action(down.position, size) ?: return@awaitEachGesture
        val lift = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitMoveOrLift(down) } ?: return@awaitEachGesture
        if (lift.isConsumed || lift.pressed) return@awaitEachGesture
        lift.consume()
        onTap()
    }
}

internal fun Modifier.holdToSpeedUp(
    enabled: (start: Offset, size: IntSize) -> Boolean,
    onHold: (held: Boolean) -> Unit,
) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!enabled(down.position, size)) return@awaitEachGesture
        val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitMoveOrLift(down) }
        if (interrupted != null) return@awaitEachGesture
        onHold(true)
        try {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        } finally {
            onHold(false)
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitMoveOrLift(down: PointerInputChange): PointerInputChange {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val change = event.changes.firstOrNull { it.id == down.id } ?: return down
        if (!change.pressed || change.isConsumed || event.changes.count { it.pressed } > 1) return change
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return change
    }
}
