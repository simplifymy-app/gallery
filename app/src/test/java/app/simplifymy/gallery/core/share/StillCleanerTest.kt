package app.simplifymy.gallery.core.share

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

private const val SECRET = "SECRET"

class StillCleanerTest {

    @Test
    fun jpegLosesEveryNoteButKeepsThePicture() {
        val scan = byteArrayOf(1, 2, 0xFF.toByte(), 0, 3, 0xFF.toByte(), 0xD0.toByte(), 4)
        val source = bytes(0xFF, 0xD8) +
            segment(0xE0, "JFIF\u0000rest") +
            segment(0xE1, "Exif\u0000\u0000$SECRET") +
            segment(0xE1, "http://ns.adobe.com/xap/1.0/\u0000$SECRET") +
            segment(0xE2, "ICC_PROFILE\u0000colour") +
            segment(0xE2, "MPF\u0000$SECRET") +
            segment(0xED, "Photoshop 3.0\u0000$SECRET") +
            segment(0xFE, SECRET) +
            segment(0xDB, "tables") +
            segment(0xDA, "scan") + scan + bytes(0xFF, 0xD9) +
            SECRET.toByteArray()
        val expected = bytes(0xFF, 0xD8) +
            segment(0xE0, "JFIF\u0000rest") +
            segment(0xE2, "ICC_PROFILE\u0000colour") +
            segment(0xDB, "tables") +
            segment(0xDA, "scan") + scan + bytes(0xFF, 0xD9)
        val output = ByteArrayOutputStream()
        cleanJpeg(ByteArrayInputStream(source), output)
        assertArrayEquals(expected, output.toByteArray())
    }

    @Test
    fun jpegCutShortStillEndsProperly() {
        val source = bytes(0xFF, 0xD8) + segment(0xDA, "scan") + bytes(1, 2, 3)
        val output = ByteArrayOutputStream()
        cleanJpeg(ByteArrayInputStream(source), output)
        assertArrayEquals(source + bytes(0xFF, 0xD9), output.toByteArray())
    }

    @Test
    fun pngKeepsOnlyChunksThatDraw() {
        val signature = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val source = signature + chunk("IHDR", "size") + chunk("tEXt", SECRET) + chunk("eXIf", SECRET) +
            chunk("IDAT", "pixels") + chunk("prVt", SECRET) + chunk("IEND", "") + SECRET.toByteArray()
        val output = ByteArrayOutputStream()
        cleanPng(ByteArrayInputStream(source), output)
        assertArrayEquals(signature + chunk("IHDR", "size") + chunk("IDAT", "pixels") + chunk("IEND", ""), output.toByteArray())
    }

    @Test
    fun webpDropsNotesAndFixesItsHeader() {
        val body = "WEBP".toByteArray() + riff("VP8X", bytes(0x2C, 0, 0, 0, 1, 0, 0, 1, 0, 0)) + riff("VP8 ", bytes(1, 2, 3)) +
            riff("EXIF", SECRET.toByteArray()) + riff("XMP ", SECRET.toByteArray())
        val target = File.createTempFile("clean", ".webp")
        try {
            cleanWebp(ByteArrayInputStream("RIFF".toByteArray() + little(body.size) + body), target)
            val kept = "WEBP".toByteArray() + riff("VP8X", bytes(0x20, 0, 0, 0, 1, 0, 0, 1, 0, 0)) + riff("VP8 ", bytes(1, 2, 3))
            assertArrayEquals("RIFF".toByteArray() + little(kept.size) + kept, target.readBytes())
        } finally {
            target.delete()
        }
    }

    @Test
    fun containerIsReadFromTheContentNotTheName() {
        assertEquals(Container.Jpeg, containerOf(bytes(0xFF, 0xD8, 0xFF, 0xE1)))
        assertEquals(Container.Iso, containerOf(bytes(0, 0, 0, 24) + "ftypheic".toByteArray()))
        assertEquals(Container.Webp, containerOf("RIFF1234WEBP".toByteArray()))
        assertEquals(Container.Unknown, containerOf("RIFF1234AVI ".toByteArray()))
        assertEquals(Container.Unknown, containerOf(ByteArray(0)))
    }

    private fun segment(marker: Int, text: String): ByteArray {
        val body = text.toByteArray(Charsets.ISO_8859_1)
        return bytes(0xFF, marker, (body.size + 2) shr 8, body.size + 2) + body
    }

    private fun chunk(type: String, text: String) =
        bytes(0, 0, 0, text.length) + type.toByteArray() + text.toByteArray() + bytes(9, 9, 9, 9)

    private fun riff(type: String, body: ByteArray) =
        type.toByteArray() + little(body.size) + body + if (body.size % 2 == 1) bytes(0) else ByteArray(0)

    private fun little(value: Int) = bytes(value, value shr 8, value shr 16, value shr 24)
}

internal fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
