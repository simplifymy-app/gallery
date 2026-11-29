package app.simplifymy.gallery.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val STEP = 1.25f
private const val MAX_STRETCH = 0.12f

@Stable
class PinchColumns internal constructor(
    private val range: IntRange,
    private val scope: CoroutineScope,
    private val stored: () -> Int,
    private val onStep: () -> Unit,
    private val onCommit: (Int) -> Unit,
) {
    private var preview by mutableStateOf<Int?>(null)
    internal val scale = Animatable(1f)
    internal var origin by mutableStateOf(TransformOrigin.Center)

    val columns: Int get() = preview ?: stored()

    internal fun begin(centroid: Offset, width: Int, height: Int) {
        preview = stored()
        if (centroid.isSpecified && width > 0 && height > 0) origin = TransformOrigin(centroid.x / width, centroid.y / height)
    }

    internal fun stretch(zoom: Float): Float {
        val current = columns
        val next = when {
            zoom > STEP -> current - 1
            zoom < 1 / STEP -> current + 1
            else -> current
        }
        if (next != current && next in range) {
            preview = next
            onStep()
            scope.launch { scale.snapTo(1f) }
            return 1f
        }
        scope.launch { scale.snapTo(zoom.coerceIn(1 - MAX_STRETCH, 1 + MAX_STRETCH)) }
        return zoom
    }

    internal fun end() {
        scope.launch { scale.animateTo(1f, spring()) }
        val chosen = preview ?: return
        if (chosen != stored()) onCommit(chosen)
    }

    internal fun settle() {
        if (preview == stored()) preview = null
    }
}

@Composable
fun rememberPinchColumns(columns: Int, range: IntRange, onCommit: (Int) -> Unit): PinchColumns {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val current by rememberUpdatedState(columns)
    val commit by rememberUpdatedState(onCommit)
    val state = remember(range) {
        PinchColumns(
            range = range,
            scope = scope,
            stored = { current },
            onStep = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            onCommit = { commit(it) },
        )
    }
    LaunchedEffect(columns) { state.settle() }
    return state
}

fun Modifier.pinchColumns(state: PinchColumns): Modifier = this
    .graphicsLayer {
        scaleX = state.scale.value
        scaleY = state.scale.value
        transformOrigin = state.origin
    }
    .pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var zoom = 1f
            var pinching = false
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!pinching && event.changes.count { it.pressed } > 1) {
                    pinching = true
                    state.begin(event.calculateCentroid(useCurrent = true), size.width, size.height)
                }
                if (pinching) {
                    event.changes.forEach { it.consume() }
                    zoom = state.stretch(zoom * event.calculateZoom())
                }
            } while (event.changes.any { it.pressed })
            if (pinching) state.end()
        }
    }
