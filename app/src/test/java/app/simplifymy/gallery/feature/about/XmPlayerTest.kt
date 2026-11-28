package app.simplifymy.gallery.feature.about

import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class XmPlayerTest {
    private val module = XmModule.parse(File("src/main/res/raw/overclocked_heart.xm").readBytes())

    @Test
    fun parsesTheBundledModule() {
        assertEquals("Overclocked Heart", module.name)
        assertEquals(12, module.channels)
        assertEquals(15, module.orders.size)
        assertEquals(15, module.patterns.size)
        assertEquals(23, module.instruments.size)
        assertTrue(module.patterns.all { it.rows == 64 })
        assertTrue(module.instruments.all { it.samples.size == 1 && it.samples[0].data.isNotEmpty() })
    }

    @Test
    fun playsEveryPatternAudiblyAndLoops() {
        val rate = 44100
        val player = XmPlayer(module, rate)
        val framesPerPattern = (rate * 2.5 / module.bpm).toInt() * module.speed * 64
        val buffer = FloatArray(framesPerPattern * 2)
        val report = StringBuilder()
        for (index in 0..module.orders.size) {
            player.render(buffer, framesPerPattern)
            val rms = sqrt(buffer.sumOf { (it * it).toDouble() } / buffer.size)
            val peak = buffer.maxOf { abs(it) }
            report.append("order $index rms %.3f peak %.3f\n".format(rms, peak))
            assertTrue("order $index is silent", rms > 0.02)
            assertTrue("order $index clips: $peak", peak < 4f)
        }
        System.getenv("XM_DUMP")?.let { path -> File(path).writeText(report.toString()) }
        assertEquals(0, player.order)
    }
}
