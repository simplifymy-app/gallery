package app.simplifymy.gallery.core.codec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mpeg1PictureClockTest {

    private val clock = Mpeg1PictureClock().apply { frameRateCode = 3 }

    @Test
    fun nothingIsTimedBeforeTheFirstGivenTime() {
        clock.startGroup()
        assertNull(clock.timeOf(0, null))
        assertEquals(1_000_000L, clock.timeOf(1, 1_000_000L))
    }

    @Test
    fun picturesWithoutATimeFollowTheirDisplayOrder() {
        clock.startGroup()
        assertEquals(0L, clock.timeOf(0, 0L))
        assertEquals(120_000L, clock.timeOf(3, null))
        assertEquals(40_000L, clock.timeOf(1, null))
        assertEquals(80_000L, clock.timeOf(2, null))
    }

    @Test
    fun theNextGroupContinuesWhereTheLastOneEnded() {
        clock.startGroup()
        clock.timeOf(0, 0L)
        clock.timeOf(3, null)
        clock.timeOf(1, null)
        clock.startGroup()
        assertEquals(160_000L, clock.timeOf(0, null))
    }

    @Test
    fun theCounterMayWrapAround() {
        clock.startGroup()
        clock.timeOf(1023, 40_920_000L)
        assertEquals(40_960_000L, clock.timeOf(0, null))
        assertEquals(41_000_000L, clock.timeOf(1, null))
    }

    @Test
    fun aSequenceExtensionTellsMpeg2FromMpeg1() {
        val sequence = byteArrayOf(0, 0, 1, 0xB3.toByte(), 10, 0, 120, 0x13, 1, 1, 1, 1)
        fun followedBy(code: Int) = sequence + byteArrayOf(0, 0, 1, code.toByte())
        assertEquals(MpegVideo.Mpeg1, followedBy(0xB8).mpegVideoIn(0, 16))
        assertEquals(MpegVideo.Mpeg2, followedBy(0xB5).mpegVideoIn(0, 16))
        assertNull(sequence.mpegVideoIn(0, 12))
    }
}
