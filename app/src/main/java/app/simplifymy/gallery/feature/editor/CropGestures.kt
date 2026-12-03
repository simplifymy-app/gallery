package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs

enum class CropGrip {
    None, Move, TopLeft, TopRight, BottomLeft, BottomRight, Top, Bottom, Left, Right;

    val isSide get() = this == Top || this == Bottom || this == Left || this == Right
}

fun Rect.onCanvas(canvas: Size) =
    Rect(left * canvas.width, top * canvas.height, right * canvas.width, bottom * canvas.height)

fun Rect.toFractions(canvas: Size) =
    Rect(left / canvas.width, top / canvas.height, right / canvas.width, bottom / canvas.height)

fun gripAt(point: Offset, box: Rect, reach: Float): CropGrip {
    val corners = listOf(
        CropGrip.TopLeft to box.topLeft,
        CropGrip.TopRight to box.topRight,
        CropGrip.BottomLeft to box.bottomLeft,
        CropGrip.BottomRight to box.bottomRight,
    )
    val nearest = corners.minBy { (_, corner) -> (corner - point).getDistance() }
    if ((nearest.second - point).getDistance() <= reach) return nearest.first
    sideAt(point, box, reach)?.let { return it }
    return if (box.contains(point)) CropGrip.Move else CropGrip.None
}

private fun sideAt(point: Offset, box: Rect, reach: Float): CropGrip? {
    val acrossX = point.x in box.left..box.right
    val acrossY = point.y in box.top..box.bottom
    val insideX = minOf(reach, box.width / 4f)
    val insideY = minOf(reach, box.height / 4f)
    val sides = listOfNotNull(
        (CropGrip.Top to box.top - point.y).takeIf { acrossX && it.second in -insideY..reach },
        (CropGrip.Bottom to point.y - box.bottom).takeIf { acrossX && it.second in -insideY..reach },
        (CropGrip.Left to box.left - point.x).takeIf { acrossY && it.second in -insideX..reach },
        (CropGrip.Right to point.x - box.right).takeIf { acrossY && it.second in -insideX..reach },
    )
    return sides.maxByOrNull { it.second }?.first
}

fun Rect.dragged(grip: CropGrip, delta: Offset, ratio: Float?, bounds: Size, minimum: Float): Rect {
    if (grip == CropGrip.None) return this
    if (grip == CropGrip.Move) {
        val dx = delta.x.coerceIn(-left, bounds.width - right)
        val dy = delta.y.coerceIn(-top, bounds.height - bottom)
        return translate(dx, dy)
    }

    var l = left
    var t = top
    var r = right
    var b = bottom
    when (grip) {
        CropGrip.TopLeft -> { l += delta.x; t += delta.y }
        CropGrip.TopRight -> { r += delta.x; t += delta.y }
        CropGrip.BottomLeft -> { l += delta.x; b += delta.y }
        CropGrip.BottomRight -> { r += delta.x; b += delta.y }
        CropGrip.Top -> t += delta.y
        CropGrip.Bottom -> b += delta.y
        CropGrip.Left -> l += delta.x
        CropGrip.Right -> r += delta.x
        else -> Unit
    }
    l = l.coerceIn(0f, right - minimum)
    t = t.coerceIn(0f, bottom - minimum)
    r = r.coerceIn(left + minimum, bounds.width)
    b = b.coerceIn(top + minimum, bounds.height)

    val box = Rect(l, t, r, b)
    return when {
        ratio == null -> box
        grip.isSide -> box.sideLockedTo(ratio, grip, bounds, minimum, from = this)
        else -> box.lockedTo(ratio, grip, bounds, minimum, from = this)
    }
}

private fun Rect.sideLockedTo(ratio: Float, grip: CropGrip, bounds: Size, minimum: Float, from: Rect): Rect {
    val vertical = grip == CropGrip.Top || grip == CropGrip.Bottom
    val center = from.center
    var w: Float
    var h: Float
    if (vertical) {
        h = height
        w = h * ratio
        val roomX = 2f * minOf(center.x, bounds.width - center.x)
        if (w > roomX) { w = roomX; h = w / ratio }
    } else {
        w = width
        h = w / ratio
        val roomY = 2f * minOf(center.y, bounds.height - center.y)
        if (h > roomY) { h = roomY; w = h * ratio }
    }
    if (w < minimum) { w = minimum; h = w / ratio }
    if (h < minimum) { h = minimum; w = h * ratio }

    val l = when (grip) {
        CropGrip.Left -> from.right - w
        CropGrip.Right -> from.left
        else -> center.x - w / 2f
    }
    val t = when (grip) {
        CropGrip.Top -> from.bottom - h
        CropGrip.Bottom -> from.top
        else -> center.y - h / 2f
    }
    return Rect(l, t, l + w, t + h)
}

private fun Rect.lockedTo(ratio: Float, grip: CropGrip, bounds: Size, minimum: Float, from: Rect): Rect {
    val anchorX = if (grip == CropGrip.TopLeft || grip == CropGrip.BottomLeft) from.right else from.left
    val anchorY = if (grip == CropGrip.TopLeft || grip == CropGrip.TopRight) from.bottom else from.top
    val towardLeft = anchorX == from.right
    val towardTop = anchorY == from.bottom

    val widthChange = abs(width - from.width)
    val heightChange = abs(height - from.height) * ratio
    var w = if (heightChange > widthChange) height * ratio else width
    var h = w / ratio
    val roomX = if (towardLeft) anchorX else bounds.width - anchorX
    val roomY = if (towardTop) anchorY else bounds.height - anchorY
    if (w > roomX) { w = roomX; h = w / ratio }
    if (h > roomY) { h = roomY; w = h * ratio }
    if (w < minimum) { w = minimum; h = w / ratio }
    if (h < minimum) { h = minimum; w = h * ratio }

    val l = if (towardLeft) anchorX - w else anchorX
    val t = if (towardTop) anchorY - h else anchorY
    return Rect(l, t, l + w, t + h)
}
