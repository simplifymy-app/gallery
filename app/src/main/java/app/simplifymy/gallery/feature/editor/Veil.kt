package app.simplifymy.gallery.feature.editor

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.geometry.Rect
import kotlin.math.roundToInt

private const val BLOCKS = 48
private const val SOFT_EDGE = 192
private const val SOFT_RADIUS = 5
private const val SOFT_PASSES = 3

class Veils(val soft: Bitmap, val blocks: Bitmap)

suspend fun veilsOf(source: Bitmap, edits: PhotoEdits, grading: PhotoEdits?): Veils {
    val (width, height) = orientedSize(source.width, source.height, edits.turns)
    var small = source
    while (maxOf(small.width, small.height) / 2 >= SOFT_EDGE * 2) small = small.halved(keep = source)
    val scale = SOFT_EDGE / maxOf(width, height).toFloat()
    val frame = Bitmap.createBitmap(
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
    )
    val matrix = Matrix().apply {
        setScale(source.width / small.width.toFloat(), source.height / small.height.toFloat())
        postConcat(frameMatrix(source.width, source.height, edits))
        postScale(frame.width / width.toFloat(), frame.height / height.toFloat())
    }
    Canvas(frame).drawBitmap(small, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
    if (small !== source) small.recycle()
    if (grading != null) develop(frame, grading)

    val cell = BLOCKS / SOFT_EDGE.toFloat()
    val half = frame.halved(keep = frame)
    val blocks = Bitmap.createScaledBitmap(
        half,
        (frame.width * cell).roundToInt().coerceAtLeast(1),
        (frame.height * cell).roundToInt().coerceAtLeast(1),
        true,
    )
    return Veils(soft = frame.also { it.soften() }, blocks = blocks)
}

private fun Bitmap.halved(keep: Bitmap): Bitmap {
    val next = Bitmap.createScaledBitmap(this, (width / 2).coerceAtLeast(1), (height / 2).coerceAtLeast(1), true)
    if (this !== keep) recycle()
    return next
}

private fun Bitmap.soften() {
    var pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
    repeat(SOFT_PASSES) {
        pixels = averaged(pixels, width, height, SOFT_RADIUS)
        pixels = averaged(pixels, height, width, SOFT_RADIUS)
    }
    setPixels(pixels, 0, width, 0, 0, width, height)
}

internal fun averaged(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
    val out = IntArray(pixels.size)
    val window = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        for (shift in intArrayOf(24, 16, 8, 0)) {
            fun channel(x: Int) = pixels[row + x.coerceIn(0, width - 1)] ushr shift and 0xFF
            var sum = (-radius..radius).sumOf(::channel)
            for (x in 0 until width) {
                out[x * height + y] = out[x * height + y] or ((sum + radius) / window shl shift)
                sum += channel(x + radius + 1) - channel(x - radius)
            }
        }
    }
    return out
}

fun drawVeils(canvas: Canvas, strokes: List<Stroke>, veils: Veils, window: Rect, width: Float, height: Float) {
    val hiding = strokes.filter { it.tool.hides }
    if (hiding.isEmpty() || window.width <= 0f || window.height <= 0f) return
    val paints = listOf(MarkupTool.Blur to veils.soft, MarkupTool.Pixelate to veils.blocks).associate { (tool, bitmap) ->
        tool to Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            isFilterBitmap = tool == MarkupTool.Blur
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(
                    Matrix().apply {
                        setScale(width / (window.width * bitmap.width), height / (window.height * bitmap.height))
                        postTranslate(-window.left * width / window.width, -window.top * height / window.height)
                    },
                )
            }
        }
    }
    hiding.forEach { stroke ->
        val paint = paints.getValue(stroke.tool)
        paint.strokeWidth = stroke.width * width / window.width
        stroke.pathIn(window, width, height, paint.strokeWidth)?.let { canvas.drawPath(it, paint) }
    }
}
