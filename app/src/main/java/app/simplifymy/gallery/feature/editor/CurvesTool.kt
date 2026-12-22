package app.simplifymy.gallery.feature.editor

import android.graphics.Paint

import androidx.compose.foundation.Canvas

import androidx.compose.foundation.background

import androidx.compose.foundation.gestures.detectDragGestures

import androidx.compose.foundation.gestures.detectTapGestures

import androidx.compose.foundation.layout.height

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.runtime.Composable

import androidx.compose.runtime.getValue

import androidx.compose.runtime.mutableIntStateOf

import androidx.compose.runtime.mutableStateOf

import androidx.compose.runtime.remember

import androidx.compose.runtime.rememberUpdatedState

import androidx.compose.runtime.setValue

import androidx.compose.ui.Modifier

import androidx.compose.ui.draw.clip

import androidx.compose.ui.geometry.CornerRadius

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.geometry.Size

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.Path

import androidx.compose.ui.graphics.PathEffect

import androidx.compose.ui.graphics.drawscope.DrawScope

import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke

import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

import androidx.compose.ui.graphics.nativeCanvas

import androidx.compose.ui.graphics.toArgb

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.unit.dp

import app.simplifymy.gallery.ui.theme.ControlRadius

import app.simplifymy.gallery.ui.theme.GalleryTheme

import java.util.Locale

import kotlin.math.roundToInt


@Composable
fun CurveGraph(
    points: List<Offset>,
    line: Color,
    fonts: EditorFonts,
    onStart: () -> Unit,
    onChange: (List<Offset>) -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    val current by rememberUpdatedState(points)
    val change by rememberUpdatedState(onChange)
    var active by remember { mutableIntStateOf(-1) }
    var leaving by remember { mutableStateOf(false) }
    val label = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fonts.mono } }

    fun toCurve(position: Offset, size: Size) = Offset(position.x / size.width, 1f - position.y / size.height)

    Canvas(
        modifier
            .clip(RoundedCornerShape(ControlRadius))
            .background(colors.surfaceAlt)
            .pointerInput(Unit) {
                val bounds = Size(size.width.toFloat(), size.height.toFloat())
                detectTapGestures(
                    onTap = { position ->
                        addedCurvePoint(current, toCurve(position, bounds))?.let { (next, _) ->
                            start()
                            change(next)
                            end()
                        }
                    },
                    onDoubleTap = { position ->
                        val nearest = nearestPoint(current, position, bounds, 28.dp.toPx())
                        if (nearest in 1 until current.lastIndex) {
                            start()
                            change(current.filterIndexed { i, _ -> i != nearest })
                            end()
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                val bounds = Size(size.width.toFloat(), size.height.toFloat())
                detectDragGestures(
                    onDragStart = { position ->
                        start()
                        val nearest = nearestPoint(current, position, bounds, 28.dp.toPx())
                        active = if (nearest >= 0) nearest else {
                            addedCurvePoint(current, toCurve(position, bounds))?.let { (next, index) ->
                                change(next)
                                index
                            } ?: -1
                        }
                    },
                    onDrag = { change, _ ->
                        if (active < 0) return@detectDragGestures
                        change.consume()
                        val point = toCurve(change.position, bounds)
                        leaving = active in 1 until current.lastIndex && (point.y < -0.15f || point.y > 1.15f)
                        change(movedCurvePoint(current, active, point))
                    },
                    onDragEnd = {
                        if (leaving && active in 1 until current.lastIndex) {
                            change(current.filterIndexed { i, _ -> i != active })
                        }
                        active = -1
                        leaving = false
                        end()
                    },
                    onDragCancel = {
                        active = -1
                        leaving = false
                        end()
                    },
                )
            }
    ) {
        for (step in 1..3) {
            val x = size.width * step / 4f
            val y = size.height * step / 4f
            drawLine(colors.hairline, Offset(x, 0f), Offset(x, size.height))
            drawLine(colors.hairline, Offset(0f, y), Offset(size.width, y))
        }
        drawLine(
            colors.textFaint,
            Offset(0f, size.height),
            Offset(size.width, 0f),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
        )
        val curve = MonotoneCurve(points)
        val path = Path().apply {
            for (step in 0..64) {
                val x = step / 64f
                val px = x * size.width
                val py = (1f - curve.at(x).coerceIn(0f, 1f)) * size.height
                if (step == 0) moveTo(px, py) else lineTo(px, py)
            }
        }
        drawPath(path, line, style = DrawStroke(width = 1.5.dp.toPx()))
        points.forEachIndexed { index, point ->
            val center = Offset(point.x * size.width, (1f - point.y) * size.height)
            if (index == active) {
                drawCircle(colors.accent, radius = 7.dp.toPx(), center = center)
            } else {
                drawCircle(colors.surface, radius = 6.dp.toPx(), center = center)
                drawCircle(line, radius = 6.dp.toPx(), center = center, style = DrawStroke(width = 1.5.dp.toPx()))
            }
        }
        points.getOrNull(active)?.let { point -> drawReadout(point, label, colors.text, colors.background) }
    }
}

private fun nearestPoint(points: List<Offset>, position: Offset, size: Size, reach: Float): Int {
    val index = points.indices.minByOrNull {
        (Offset(points[it].x * size.width, (1f - points[it].y) * size.height) - position).getDistance()
    } ?: return -1
    val distance = (Offset(points[index].x * size.width, (1f - points[index].y) * size.height) - position).getDistance()
    return if (distance <= reach) index else -1
}

private fun DrawScope.drawReadout(point: Offset, paint: Paint, fill: Color, ink: Color) {
    val text = String.format(Locale.ROOT, "%d → %d", (point.x * 100).roundToInt(), (point.y * 100).roundToInt())
    paint.textSize = 11.dp.toPx()
    paint.color = ink.toArgb()
    val width = paint.measureText(text) + 16.dp.toPx()
    val height = 22.dp.toPx()
    val x = (point.x * size.width - width / 2f).coerceIn(0f, size.width - width)
    val y = ((1f - point.y) * size.height - height - 12.dp.toPx()).coerceIn(0f, size.height - height)
    drawRoundRect(fill, Offset(x, y), Size(width, height), CornerRadius(height / 2f, height / 2f))
    drawIntoCanvas { it.nativeCanvas.drawText(text, x + 8.dp.toPx(), y + height / 2f + paint.textSize / 3f, paint) }
}
