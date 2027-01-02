package app.simplifymy.gallery.core.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

private const val SECRET = "SECRET"

class IsoCleanerTest {

    @Test
    fun videoLosesItsNotesWithoutMovingAnything() {
        val source = box("ftyp", "isom") +
            box("moov", box("mvhd", "head") + track("vide", box("udta", SECRET)) + box("udta", SECRET) + box("meta", SECRET)) +
            box("uuid", SECRET) + box("mdat", "pixels")
        val cleaned = clean(source)!!
        assertEquals(source.size, cleaned.size)
        assertEquals(-1, cleaned.indexOf(SECRET))
        assertEquals(source.indexOf("pixels"), cleaned.indexOf("pixels"))
        assertEquals(source.indexOf("head"), cleaned.indexOf("head"))
    }

    @Test
    fun cleanVideoNeedsNoCopy() {
        val source = box("ftyp", "isom") + box("moov", box("mvhd", "head") + track("vide")) + box("mdat", "pixels")
        assertEquals(0, patches(source)!!.size)
    }

    @Test
    fun samplesOfALocationTrackAreWiped() {
        val start = box("ftyp", "isom") + int(8 + 12) + "mdat".toByteArray()
        val table = box("stsz", int(0) + int(3) + int(2)) + box("stsc", int(0) + int(1) + int(1) + int(2) + int(1)) +
            box("stco", int(0) + int(1) + int(start.size + 3))
        val source = start + "abc${SECRET}xyz".toByteArray() + box("moov", box("mvhd", "head") + track("meta", table = table))
        val cleaned = clean(source)!!
        assertEquals(-1, cleaned.indexOf(SECRET))
        assertTrue(cleaned.indexOf("abc") > 0 && cleaned.indexOf("xyz") > 0)
    }

    @Test
    fun heicKeepsOnlyTheDateInItsExif() {
        val exif = ByteArray(100) { 'S'.code.toByte() }
        val stamp = "2024:05:06 07:08:09"
        fun meta(offset: Int) = box(
            "meta",
            int(0) + box("hdlr", int(0) + int(0) + "pict".toByteArray()) +
                box("iinf", int(0) + short(1) + box("infe", bytes(2, 0, 0, 0) + short(7) + short(0) + "Exif\u0000".toByteArray())) +
                box("iloc", int(0) + bytes(0x44, 0) + short(1) + short(7) + short(0) + short(1) + int(offset) + int(exif.size)),
        )
        val before = box("ftyp", "heic").size + meta(0).size + 8
        val source = box("ftyp", "heic") + meta(before) + box("mdat", exif + "pixels".toByteArray())
        val cleaned = clean(source, stamp)!!
        assertEquals(-1, cleaned.indexOf("SSSS"))
        assertEquals(before, cleaned.indexOf("\u0000\u0000\u0000\u0006Exif"))
        assertTrue(cleaned.indexOf(stamp) > 0)
        assertEquals(source.indexOf("pixels"), cleaned.indexOf("pixels"))
    }

    @Test
    fun whatCantBeUnderstoodIsRefused() {
        assertNull(patches("not a box at all".toByteArray()))
        assertNull(patches(box("ftyp", "isom") + box("moov", track("meta"))))
        assertNotNull(patches(box("ftyp", "isom")))
    }

    private fun track(handler: String, extra: ByteArray = ByteArray(0), table: ByteArray = ByteArray(0)) = box(
        "trak",
        box("tkhd", "track") +
            box("mdia", box("hdlr", int(0) + int(0) + handler.toByteArray()) + box("minf", box("stbl", table))) + extra,
    )

    private fun patches(source: ByteArray, taken: String? = null) = withFile(source) { it.channel.let { c -> isoPatches(c, taken) } }

    private fun clean(source: ByteArray, taken: String? = null) = withFile(source) { file ->
        isoPatches(file.channel, taken)?.let { patches ->
            patches.forEach(file::apply)
            file.seek(0)
            ByteArray(file.length().toInt()).also(file::readFully)
        }
    }

    private fun <T> withFile(source: ByteArray, block: (RandomAccessFile) -> T): T {
        val file = File.createTempFile("iso", null)
        try {
            file.writeBytes(source)
            return RandomAccessFile(file, "rw").use(block)
        } finally {
            file.delete()
        }
    }

    private fun box(type: String, body: ByteArray) = int(body.size + 8) + type.toByteArray() + body
    private fun box(type: String, body: String) = box(type, body.toByteArray())
    private fun int(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()
    private fun short(value: Int) = bytes(value shr 8, value)
    private fun ByteArray.indexOf(text: String) = toString(Charsets.ISO_8859_1).indexOf(text)
}
