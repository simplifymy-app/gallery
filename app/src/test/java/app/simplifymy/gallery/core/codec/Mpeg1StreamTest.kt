package app.simplifymy.gallery.core.codec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class Mpeg1StreamTest {

    @Test
    fun onlyAnMpeg1PackHasAnMpeg1Clock() {
        val mpeg1 = bytes("000001ba2100010001a1a1ad")
        val mpeg2 = bytes("000001ba4400040004014343")
        assertEquals(Mpeg1Unit.Pack, mpeg1.mpeg1UnitAt(0))
        assertNotNull(mpeg1.mpeg1PackTimeUs(0))
        assertNull(mpeg2.mpeg1PackTimeUs(0))
    }

    @Test
    fun startCodesTellTheStreamsApart() {
        assertEquals(Mpeg1Unit.Audio, bytes("000001c0").mpeg1UnitAt(0))
        assertEquals(Mpeg1Unit.Video, bytes("000001e0").mpeg1UnitAt(0))
        assertEquals(Mpeg1Unit.Other, bytes("000001be").mpeg1UnitAt(0))
        assertEquals(Mpeg1Unit.Unknown, bytes("000001b3").mpeg1UnitAt(0))
        assertEquals(Mpeg1Unit.Unknown, bytes("ff0001e0").mpeg1UnitAt(0))
    }

    @Test
    fun aPacketHeaderIsSkippedWhateverItCarries() {
        val second = timestamp(2, 90_000)
        val stamped = bytes("ffff") + bytes("6020") + second + bytes("aabb")
        assertPayload(stamped, start = 9, timeUs = 1_000_000L)

        val both = timestamp(3, 180_000) + timestamp(1, 90_000) + bytes("aabb")
        assertPayload(both, start = 10, timeUs = 2_000_000L)

        assertPayload(bytes("0faabb"), start = 1, timeUs = null)
    }

    @Test
    fun aHeaderCutShortHasNoTime() {
        assertPayload(bytes("ffff"), start = 2, timeUs = null)
        assertPayload(bytes("2100"), start = 2, timeUs = null)
    }

    @Test
    fun timesKeepAllThirtyThreeBits() {
        val ticks = (1L shl 33) - 1
        assertPayload(timestamp(2, ticks), start = 5, timeUs = ticks * 100 / 9)
    }

    @Test
    fun clocksAndTimesAreFoundInTheMiddleOfAFile() {
        val pack = bytes("000001ba") + timestamp(2, 45_000) + bytes("801b91")
        val video = bytes("000001e00007") + timestamp(2, 90_000) + bytes("aabb")
        val window = bytes("0102030405") + pack + video
        assertEquals(listOf(5 to 500_000L), window.mpeg1Clocks(window.size).map { it.position to it.timeUs }.toList())
        assertEquals(listOf(1_000_000L), window.mpeg1PresentationTimes(window.size).toList())
    }

    private fun assertPayload(packet: ByteArray, start: Int, timeUs: Long?) {
        val payload = packet.mpeg1Payload(0, packet.size)
        assertEquals(start, payload.start)
        assertEquals(timeUs, payload.timeUs)
    }

    private fun timestamp(prefix: Int, ticks: Long): ByteArray {
        val middle = (ticks shr 15 and 0x7FFF).toInt() shl 1 or 1
        val low = (ticks and 0x7FFF).toInt() shl 1 or 1
        val high = prefix shl 4 or ((ticks shr 30).toInt() and 7 shl 1) or 1
        return listOf(high, middle shr 8, middle, low shr 8, low).map(Int::toByte).toByteArray()
    }

    private fun bytes(hex: String): ByteArray = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
