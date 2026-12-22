package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.geometry.lerp

import androidx.compose.ui.graphics.PathFillType

import java.util.Locale

import kotlin.math.abs

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor

import androidx.compose.ui.graphics.PathEffect

import androidx.compose.foundation.gestures.awaitEachGesture

import androidx.compose.foundation.gestures.awaitFirstDown

import kotlin.math.roundToInt

import androidx.compose.foundation.gestures.detectDragGestures

import androidx.compose.foundation.layout.Arrangement

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.Row

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.width

import androidx.compose.runtime.Composable

import androidx.compose.runtime.getValue

import androidx.compose.runtime.mutableStateOf

import androidx.compose.runtime.remember

import androidx.compose.runtime.rememberUpdatedState

import androidx.compose.runtime.setValue

import androidx.compose.ui.Modifier

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.geometry.Rect

import androidx.compose.ui.geometry.Size

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.Path

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.unit.Dp

import androidx.compose.ui.unit.round

import androidx.compose.ui.layout.onSizeChanged

import androidx.compose.foundation.layout.offset

import androidx.compose.foundation.layout.Spacer

import androidx.compose.ui.unit.Constraints

import androidx.compose.ui.platform.LocalDensity

import androidx.compose.ui.layout.layout

import androidx.compose.ui.graphics.drawscope.translate

import androidx.compose.ui.graphics.drawscope.DrawScope

import androidx.compose.foundation.systemGestureExclusion

import androidx.compose.foundation.gestures.drag

import androidx.compose.ui.unit.IntSize

import androidx.compose.ui.unit.dp

import app.simplifymy.gallery.R

import androidx.compose.ui.res.stringResource

import app.simplifymy.gallery.ui.component.GalleryIcons

import app.simplifymy.gallery.ui.theme.GalleryTheme


@Composable
fun CropBox(
    crop: Rect,
    ratio: Float?,
    interactive: Boolean,
    lines: Int,
    onStart: () -> Unit,
    onCrop: (Rect) -> Unit,
    onEnd: () -> Unit,
) {
    val current by rememberUpdatedState(crop)
    var overlay by remember { mutableStateOf(IntSize.Zero) }
    val marginPx = with(LocalDensity.current) { CROP_MARGIN.toPx() }
    val image = Size(overlay.width - marginPx * 2, overlay.height - marginPx * 2)

    Box(Modifier.outset(CROP_MARGIN).onSizeChanged { overlay = it }) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(ratio, interactive, image) {
                if (!interactive || image.minDimension <= 0f) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = current.onCanvas(image)
                    val grip = gripAt(down.position - Offset(marginPx, marginPx), start, CROP_GRAB.toPx())
                    if (grip == CropGrip.None) return@awaitEachGesture
                    down.consume()
                    onStart()
                    drag(down.id) { change ->
                        change.consume()
                        val moved = start.dragged(grip, change.position - down.position, ratio, image, CROP_MIN.toPx())
                        onCrop(moved.toFractions(image))
                    }
                    onEnd()
                }
            }
        ) {
            if (image.minDimension <= 0f) return@Canvas
            translate(marginPx, marginPx) { drawCropFrame(crop.onCanvas(image), image, lines, interactive) }
        }
        if (interactive && image.minDimension > 0f) {
            val box = crop.onCanvas(image)
            listOf(
                box.topLeft, box.topRight, box.bottomLeft, box.bottomRight,
                box.topCenter, box.bottomCenter, box.centerLeft, box.centerRight,
            ).forEach { corner ->
                Spacer(
                    Modifier
                        .offset { corner.round() }
                        .size(CROP_MARGIN * 2)
                        .systemGestureExclusion()
                )
            }
        }
    }
}

private fun DrawScope.drawCropFrame(box: Rect, image: Size, lines: Int, interactive: Boolean) {
    drawRect(CROP_SHADE, size = Size(image.width, box.top))
    drawRect(CROP_SHADE, topLeft = Offset(0f, box.bottom), size = Size(image.width, image.height - box.bottom))
    drawRect(CROP_SHADE, topLeft = Offset(0f, box.top), size = Size(box.left, box.height))
    drawRect(CROP_SHADE, topLeft = Offset(box.right, box.top), size = Size(image.width - box.right, box.height))

    drawRect(CROP_EDGE, topLeft = box.topLeft, size = box.size, style = DrawStroke(width = 1.dp.toPx()))
    (1 until lines).forEach { step ->
        val fraction = step.toFloat() / lines
        val x = box.left + box.width * fraction
        val y = box.top + box.height * fraction
        drawLine(CROP_GUIDE, Offset(x, box.top), Offset(x, box.bottom))
        drawLine(CROP_GUIDE, Offset(box.left, y), Offset(box.right, y))
    }
    if (!interactive) return
    val arm = 20.dp.toPx().coerceAtMost(box.minDimension / 3f)
    val thick = 3.dp.toPx()
    listOf(
        box.topLeft to (Offset(arm, 0f) to Offset(0f, arm)),
        box.topRight to (Offset(-arm, 0f) to Offset(0f, arm)),
        box.bottomLeft to (Offset(arm, 0f) to Offset(0f, -arm)),
        box.bottomRight to (Offset(-arm, 0f) to Offset(0f, -arm)),
    ).forEach { (origin, arms) ->
        drawLine(CROP_CORNER, origin, origin + arms.first, strokeWidth = thick)
        drawLine(CROP_CORNER, origin, origin + arms.second, strokeWidth = thick)
    }
    val half = arm * 0.6f
    listOf(
        box.topCenter to Offset(half, 0f),
        box.bottomCenter to Offset(half, 0f),
        box.centerLeft to Offset(0f, half),
        box.centerRight to Offset(0f, half),
    ).forEach { (middle, reach) ->
        drawLine(CROP_CORNER, middle - reach, middle + reach, strokeWidth = thick)
    }
}

private fun Modifier.outset(margin: Dp) = layout { measurable, constraints ->
    val extra = margin.roundToPx()
    val placeable = measurable.measure(
        Constraints.fixed(constraints.maxWidth + extra * 2, constraints.maxHeight + extra * 2)
    )
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-extra, -extra) }
}

val CROP_MARGIN = 24.dp
private val CROP_GRAB = 32.dp
private val CROP_MIN = 48.dp
private val CROP_SHADE = Color(0x8C0B0B0C)
private val CROP_GUIDE = Color(0x47EDEDEF)
private val CROP_EDGE = Color(0xD9EDEDEF)
private val CROP_CORNER = Color(0xFFEDEDEF)

@Composable
fun PerspectiveBox(
    quad: List<Offset>,
    onStart: () -> Unit,
    onCorner: (Int, Offset) -> Unit,
    onEnd: () -> Unit,
) {
    val current by rememberUpdatedState(quad)
    val shade = Color(0x8C0B0B0C)
    val guide = Color(0x47EDEDEF)
    val edge = Color(0xD9EDEDEF)
    val handle = Color(0xFFEDEDEF)

    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            var corner = -1
            detectDragGestures(
                onDragStart = { point ->
                    val bounds = Size(size.width.toFloat(), size.height.toFloat())
                    val nearest = current.indices.minBy { (current[it].onCanvas(bounds) - point).getDistance() }
                    corner = if ((current[nearest].onCanvas(bounds) - point).getDistance() <= GRAB_RADIUS.toPx()) nearest else -1
                    if (corner >= 0) onStart()
                },
                onDrag = { change, delta ->
                    if (corner < 0) return@detectDragGestures
                    change.consume()
                    val at = current[corner]
                    onCorner(corner, Offset(at.x + delta.x / size.width, at.y + delta.y / size.height))
                },
                onDragEnd = { if (corner >= 0) onEnd(); corner = -1 },
                onDragCancel = { if (corner >= 0) onEnd(); corner = -1 },
            )
        }
    ) {
        val points = quad.map { it.onCanvas(size) }
        val outline = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
            close()
        }
        val outside = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addPath(outline)
        }
        drawPath(outside, shade)
        listOf(1f / 3f, 2f / 3f).forEach { t ->
            drawLine(guide, lerp(points[0], points[1], t), lerp(points[3], points[2], t))
            drawLine(guide, lerp(points[0], points[3], t), lerp(points[1], points[2], t))
        }
        drawPath(outline, edge, style = DrawStroke(width = 1.dp.toPx()))
        points.forEach { drawCircle(handle, radius = 7.dp.toPx(), center = it) }
    }
}

private val GRAB_RADIUS = 28.dp

private fun Offset.onCanvas(size: Size) = Offset(x * size.width, y * size.height)

@Composable
fun CropPanel(
    state: EditorUiState,
    viewModel: EditorViewModel,
    onStraightening: (Boolean) -> Unit,
) {
    val edits = state.edits
    PanelColumn {
        RatioRow(edits.ratio, viewModel::pickRatio)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val action: @Composable (ImageVector, Int, Boolean, () -> Unit) -> Unit = { icon, label, on, onClick ->
                ToolItem(icon, stringResource(label), selected = on, onClick = onClick, modifier = Modifier.weight(1f))
            }
            action(GalleryIcons.RotateLeft, R.string.crop_left, false) { viewModel.rotate(false) }
            action(GalleryIcons.RotateRight, R.string.crop_right, false) { viewModel.rotate(true) }
            action(GalleryIcons.Mirror, R.string.action_mirror, false, viewModel::mirror)
            action(GalleryIcons.FlipVertical, R.string.crop_flip, false, viewModel::flipVertically)
            action(GalleryIcons.Perspective, R.string.crop_skew, state.perspective, viewModel::togglePerspective)
            action(GalleryIcons.Reset, R.string.action_reset, false, viewModel::resetGeometry)
        }
        ValueSlider(
            label = stringResource(R.string.editor_straighten),
            value = (edits.straighten * 2).roundToInt(),
            range = (-STRAIGHTEN_LIMIT * 2).toInt()..(STRAIGHTEN_LIMIT * 2).toInt(),
            onChange = { viewModel.setStraighten(it / 2f) },
            onStart = {
                onStraightening(true)
                viewModel.beginGesture()
            },
            onEnd = {
                onStraightening(false)
                viewModel.endGesture()
            },
            modifier = Modifier.padding(SLIDER_PADDING),
            labelWidth = 0.dp,
            readout = angleLabel(edits.straighten),
            ticks = 36,
        )
    }
}

fun angleLabel(degrees: Float): String {
    val magnitude = String.format(Locale.ROOT, "%.1f", abs(degrees))
    return when {
        degrees < 0f -> "\u2212$magnitude\u00B0"
        degrees > 0f -> "+$magnitude\u00B0"
        else -> "$magnitude\u00B0"
    }
}

@Composable
fun RatioRow(selected: CropRatio, onPick: (CropRatio) -> Unit) {
    ChipRow(
        options = CropRatio.entries,
        selected = selected,
        onSelect = onPick,
        label = { ratio -> ratio.labelRes?.let { stringResource(it) } ?: ratio.label },
        leading = { ratio -> RatioGlyph(ratio) },
    )
}

@Composable
private fun RatioGlyph(ratio: CropRatio) {
    val colors = GalleryTheme.colors
    val aspect = ratio.ratio ?: if (ratio == CropRatio.Free) 14f / 12f else 1f
    val width = if (aspect >= 1f) 16.dp else 16.dp * aspect
    val height = if (aspect >= 1f) 16.dp / aspect else 16.dp
    val ink = LocalContentColor.current
    Canvas(Modifier.size(width.coerceAtLeast(8.dp), height.coerceAtLeast(8.dp))) {
        drawRect(
            color = ink,
            style = DrawStroke(
                width = 1.5.dp.toPx(),
                pathEffect = if (ratio == CropRatio.Free) PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null,
            ),
        )
    }
}
