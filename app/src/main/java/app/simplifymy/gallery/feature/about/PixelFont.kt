package app.simplifymy.gallery.feature.about

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import java.text.Normalizer

private const val GLYPH_WIDTH = 5
private const val GLYPH_HEIGHT = 7
private const val GLYPH_ADVANCE = GLYPH_WIDTH + 1
private const val UNKNOWN_GLYPH = '?'

private val GlyphBits: Map<Char, Long> = mapOf(
    '0' to 0x3A33AE62EL, '1' to 0x11842108EL, '2' to 0x3A211111FL, '3' to 0x7C441062EL,
    '4' to 0x8CA97C42L, '5' to 0x7E1E0862EL, '6' to 0x1910F462EL, '7' to 0x7C2222108L,
    '8' to 0x3A317462EL, '9' to 0x3A317844CL, ' ' to 0x0L, 'A' to 0x3A31FC631L,
    'B' to 0x7A31F463EL, 'C' to 0x3A308422EL, 'D' to 0x7A318C63EL, 'E' to 0x7E10F421FL,
    'F' to 0x7E10F4210L, 'G' to 0x3A30BC62EL, 'H' to 0x4631FC631L, 'I' to 0x38842108EL,
    'J' to 0x1C4210A4CL, 'K' to 0x4654C5251L, 'L' to 0x42108421FL, 'M' to 0x4775AC631L,
    'N' to 0x47359C631L, 'O' to 0x3A318C62EL, 'P' to 0x7A31F4210L, 'Q' to 0x3A318D64DL,
    'R' to 0x7A31F5251L, 'S' to 0x3E107043EL, 'T' to 0x7C8421084L, 'U' to 0x46318C62EL,
    'V' to 0x46318C544L, 'W' to 0x4631AD771L, 'X' to 0x462A22A31L, 'Y' to 0x462A21084L,
    'Z' to 0x7C222221FL, '.' to 0x18CL, ',' to 0x3088L, '!' to 0x108421004L,
    '?' to 0x3A2111004L, '-' to 0x70000L, '\u2014' to 0xF8000L, '+' to 0x84F9080L,
    ':' to 0x18C03180L, ';' to 0x18C03088L, '\u0027' to 0x108800000L, '\u2019' to 0x108800000L,
    '"' to 0x294000000L, '\u00ab' to 0xAAA28A0L, '\u00bb' to 0x28A2AA80L, '(' to 0x88842082L,
    ')' to 0x208210888L, '/' to 0x42222210L, '\u005c' to 0x420820821L, '*' to 0x2AEFBAA0L,
    '#' to 0x295F57D4AL, '=' to 0x1F07C00L, '_' to 0x1FL, '<' to 0x88882082L,
    '>' to 0x208208888L, '%' to 0x672222273L, '\u00b7' to 0x20000L, '\u2026' to 0x15L,
    '\u2665' to 0x15FFB880L, '\u0411' to 0x7E10F463EL, '\u0413' to 0x7E1084210L, '\u0490' to 0x7F084210L,
    '\u0414' to 0x194A52BF1L, '\u0404' to 0x3A30E422EL, '\u0416' to 0x56AE23AB5L, '\u0417' to 0x3A213062EL,
    '\u0418' to 0x4633AE631L, '\u0419' to 0x28919D731L, '\u0407' to 0x280E2108EL, '\u041b' to 0x1D294A531L,
    '\u041f' to 0x7E318C631L, '\u0423' to 0x46317862EL, '\u0424' to 0x11D5AB884L, '\u0426' to 0x4A5294BE1L,
    '\u0427' to 0x463178421L, '\u0428' to 0x56B5AD6BFL, '\u0429' to 0x56B5AD7E1L, '\u042c' to 0x4210F463EL,
    '\u042e' to 0x4AB5ED6B2L, '\u042f' to 0x3E3179531L, '\u0410' to 0x3A31FC631L, '\u0412' to 0x7A31F463EL,
    '\u0415' to 0x7E10F421FL, '\u0406' to 0x38842108EL, '\u041a' to 0x4654C5251L, '\u041c' to 0x4775AC631L,
    '\u041d' to 0x4631FC631L, '\u041e' to 0x3A318C62EL, '\u0420' to 0x7A31F4210L, '\u0421' to 0x3A308422EL,
    '\u0422' to 0x7C8421084L, '\u0425' to 0x462A22A31L, '\u00a1' to 0x100421084L, '\u00bf' to 0x10041062EL,
)

internal object PixelFont {
    private val outlines = HashMap<Char, Path>()
    private val placement = Matrix()
    private val placed = Path()

    fun clean(text: String): String {
        val cleaned = StringBuilder(text.length)
        for (ch in text.uppercase()) {
            if (ch in GlyphBits) {
                cleaned.append(ch)
                continue
            }
            val base = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            if (base.isNotEmpty() && base.all { it in GlyphBits }) cleaned.append(base) else cleaned.append(UNKNOWN_GLYPH)
        }
        return cleaned.toString()
    }

    fun width(text: String, px: Float): Float = text.length * GLYPH_ADVANCE * px - px

    fun advance(px: Float): Float = GLYPH_ADVANCE * px

    fun height(px: Float): Float = GLYPH_HEIGHT * px

    fun glyph(canvas: Canvas, ch: Char, x: Float, y: Float, px: Float, paint: Paint) {
        if (ch == ' ') return
        placement.setScale(px, px)
        placement.postTranslate(x, y)
        outline(ch).transform(placement, placed)
        canvas.drawPath(placed, paint)
    }

    fun text(canvas: Canvas, text: String, x: Float, y: Float, px: Float, paint: Paint) {
        var cursor = x
        for (ch in text) {
            glyph(canvas, ch, cursor, y, px, paint)
            cursor += GLYPH_ADVANCE * px
        }
    }

    private fun outline(ch: Char): Path = outlines.getOrPut(ch) {
        val bits = GlyphBits[ch] ?: GlyphBits.getValue(UNKNOWN_GLYPH)
        val path = Path()
        for (row in 0 until GLYPH_HEIGHT) {
            var column = 0
            while (column < GLYPH_WIDTH) {
                if (!bits.lit(row, column)) {
                    column++
                    continue
                }
                val start = column
                while (column < GLYPH_WIDTH && bits.lit(row, column)) column++
                path.addRect(start.toFloat(), row.toFloat(), column.toFloat(), row + 1f, Path.Direction.CW)
            }
        }
        path
    }

    private fun Long.lit(row: Int, column: Int): Boolean =
        (this shr (GLYPH_WIDTH * GLYPH_HEIGHT - 1 - (row * GLYPH_WIDTH + column))) and 1L == 1L
}
