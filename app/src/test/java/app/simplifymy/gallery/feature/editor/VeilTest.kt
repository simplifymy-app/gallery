package app.simplifymy.gallery.feature.editor

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class VeilTest {

    @Test
    fun evenColourStaysTheSame() {
        val pixels = IntArray(12) { 0xFF336699.toInt() }
        assertArrayEquals(pixels, averaged(pixels, 4, 3, radius = 2))
    }

    @Test
    fun averagesAlongRowsAndTurnsThePicture() {
        val black = 0xFF000000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val out = averaged(intArrayOf(black, white, black, white, white, white), 3, 2, radius = 1)
        assertEquals(0xFF555555.toInt(), out[1 * 2 + 0])
        assertEquals(white, out[1 * 2 + 1])
    }
}
