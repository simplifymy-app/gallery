package app.simplifymy.gallery.feature.vault

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PatternDotTest {

    @Test
    fun findsDotUnderFinger() {
        assertEquals(0, patternDot(Offset(50f, 50f), 300f))
        assertEquals(4, patternDot(Offset(150f, 150f), 300f))
        assertEquals(8, patternDot(Offset(250f, 260f), 300f))
    }

    @Test
    fun ignoresGapsBetweenDotsAndOutside() {
        assertNull(patternDot(Offset(100f, 100f), 300f))
        assertNull(patternDot(Offset(-5f, 50f), 300f))
        assertNull(patternDot(Offset(310f, 50f), 300f))
    }
}
