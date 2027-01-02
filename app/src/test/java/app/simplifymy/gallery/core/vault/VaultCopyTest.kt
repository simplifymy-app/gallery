package app.simplifymy.gallery.core.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import kotlin.random.Random

private const val PASSWORD = "correct horse"

class VaultCopyTest {

    private val photo = Random(1).nextBytes(600_000)
    private val note = ByteArray(10) { it.toByte() }

    @Test
    fun everythingComesBackWithItsNames() {
        val found = mutableListOf<Pair<VaultItem, ByteArray>>()
        assertEquals(2, readCopy(copy().inputStream(), PASSWORD) { item, input -> found += item to input.readBytes() })
        assertEquals(listOf("Відпустка", "Papers"), found.map { it.first.folder })
        assertEquals(listOf("IMG.jpg", "note.png"), found.map { it.first.name })
        assertEquals(1234L, found.first().first.dateTaken)
        assertArrayEquals(photo, found[0].second)
        assertArrayEquals(note, found[1].second)
    }

    @Test
    fun skippedItemsDontBreakTheNextOne() {
        var last: ByteArray? = null
        readCopy(copy().inputStream(), PASSWORD) { item, input -> if (item.name == "note.png") last = input.readBytes() }
        assertArrayEquals(note, last)
    }

    @Test
    fun nothingReadableIsLeftInTheFile() {
        val text = copy().toString(Charsets.ISO_8859_1)
        assertFalse("IMG.jpg" in text || "Papers" in text)
    }

    @Test
    fun aWrongPasswordAndAForeignFileAreToldApart() {
        assertThrows(WrongPassword::class.java) { readCopy(copy().inputStream(), "wrong") { _, _ -> } }
        assertThrows(NotACopy::class.java) { readCopy(ByteArray(900) { 1 }.inputStream(), PASSWORD) { _, _ -> } }
        assertThrows(NotACopy::class.java) { readCopy(ByteArray(3).inputStream(), PASSWORD) { _, _ -> } }
    }

    @Test
    fun aCutOrUnfinishedCopyIsNotTakenForAWholeOne() {
        val whole = copy()
        assertThrows(IOException::class.java) { readCopy(whole.copyOf(whole.size - 40).inputStream(), PASSWORD) { _, _ -> } }
        assertThrows(IOException::class.java) { readCopy(copy(finish = false).inputStream(), PASSWORD) { _, _ -> } }
    }

    @Test
    fun aFileShorterThanPromisedStopsTheCopy() {
        CopyWriter(ByteArrayOutputStream(), PASSWORD, iterations = 1).use { copy ->
            assertThrows(EOFException::class.java) { copy.write(item("a", "b", 100), ByteArrayInputStream(note)) }
        }
    }

    @Test
    fun passwordsThatAreEasyToGuessAreRefused() {
        assertTrue(isStrongPassword(PASSWORD))
        assertFalse(isStrongPassword("short"))
        assertFalse(isStrongPassword("1234567890"))
    }

    private fun copy(finish: Boolean = true): ByteArray {
        val output = ByteArrayOutputStream()
        CopyWriter(output, PASSWORD, iterations = 1).use { copy ->
            copy.write(item("Відпустка", "IMG.jpg", photo.size), photo.inputStream())
            copy.write(item("Papers", "note.png", note.size), note.inputStream())
            if (finish) copy.finish()
        }
        return output.toByteArray()
    }

    private fun item(folder: String, name: String, size: Int) =
        VaultItem(folder, name, "Pictures/", "image/jpeg", type = 0, size.toLong(), dateTaken = 1234, durationMs = 0)
}
