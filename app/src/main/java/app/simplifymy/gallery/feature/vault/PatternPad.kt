package app.simplifymy.gallery.feature.vault

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.ui.theme.GalleryTheme

private const val GRID = 3
private const val HIT_RADIUS = 0.32f

fun patternDot(point: Offset, side: Float): Int? {
    val cell = side / GRID
    val column = (point.x / cell).toInt()
    val row = (point.y / cell).toInt()
    if (point.x < 0 || point.y < 0 || column >= GRID || row >= GRID) return null
    val center = Offset((column + 0.5f) * cell, (row + 0.5f) * cell)
    return if ((point - center).getDistance() <= cell * HIT_RADIUS) row * GRID + column else null
}

@Composable
fun PatternPad(onComplete: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = GalleryTheme.colors
    val complete by rememberUpdatedState(onComplete)
    var path by remember { mutableStateOf(emptyList<Int>()) }
    var finger by remember { mutableStateOf<Offset?>(null) }

    fun touch(point: Offset, side: Float) {
        finger = point
        patternDot(point, side)?.takeIf { it !in path }?.let { path = path + it }
    }

    fun clear() {
        path = emptyList()
        finger = null
    }

    Canvas(
        modifier
            .size(264.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { touch(it, size.width.toFloat()) },
                    onDrag = { change, _ -> touch(change.position, size.width.toFloat()) },
                    onDragEnd = {
                        if (path.isNotEmpty()) complete(path.joinToString(""))
                        clear()
                    },
                    onDragCancel = ::clear,
                )
            },
    ) {
        val cell = size.width / GRID
        val stroke = 4.dp.toPx()
        fun center(dot: Int) = Offset((dot % GRID + 0.5f) * cell, (dot / GRID + 0.5f) * cell)
        path.zipWithNext { from, to -> drawLine(colors.accent, center(from), center(to), stroke, StrokeCap.Round) }
        val last = path.lastOrNull()
        val point = finger
        if (last != null && point != null) {
            drawLine(colors.accent.copy(alpha = 0.5f), center(last), point, stroke, StrokeCap.Round)
        }
        repeat(GRID * GRID) { dot ->
            val on = dot in path
            drawCircle(if (on) colors.accent else colors.textFaint, (if (on) 9.dp else 6.dp).toPx(), center(dot))
        }
    }
}
