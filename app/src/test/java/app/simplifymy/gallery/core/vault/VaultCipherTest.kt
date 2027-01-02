package app.simplifymy.gallery.core.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import kotlin.random.Random

class VaultCipherTest {

    private val cipher = VaultCipher(ByteArray(KEY_BYTES) { 7 })
    private val content = Random(1).nextBytes(700_000)

    @Test
    fun aFileComesBackTheSame() {
        val sealed = sealed(content, "a")
        assertArrayEquals(content, cipher.decrypt(ByteArrayInputStream(sealed), "a").readBytes())
    }

    @Test
    fun anyPartCanBeReadOnItsOwn() {
        val file = File.createTempFile("vault", null)
        try {
            file.writeBytes(sealed(content, "a"))
            cipher.decrypt(RandomAccessFile(file, "r").channel, "a").use { channel ->
                assertEquals(content.size.toLong(), channel.size())
                val piece = ByteBuffer.allocate(5_000)
                channel.position(260_000)
                while (piece.hasRemaining() && channel.read(piece) >= 0) Unit
                assertArrayEquals(content.copyOfRange(260_000, 265_000), piece.array())
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun anotherKeyAnotherPlaceOrAChangedByteIsRefused() {
        val sealed = sealed(content, "a")
        val stranger = VaultCipher(ByteArray(KEY_BYTES) { 8 })
        assertThrows(IOException::class.java) { stranger.decrypt(ByteArrayInputStream(sealed), "a").readBytes() }
        assertThrows(IOException::class.java) { cipher.decrypt(ByteArrayInputStream(sealed), "b").readBytes() }
        sealed[sealed.size / 2] = (sealed[sealed.size / 2] + 1).toByte()
        assertThrows(IOException::class.java) { cipher.decrypt(ByteArrayInputStream(sealed), "a").readBytes() }
    }

    @Test
    fun aFileCutShortIsRefused() {
        val cut = sealed(content, "a").copyOf(400_000)
        assertThrows(IOException::class.java) { cipher.decrypt(ByteArrayInputStream(cut), "a").readBytes() }
    }

    @Test
    fun namesAreHiddenAndOpenOnlyInTheirPlace() {
        val sealed = cipher.seal("Відпустка", "folder")
        assertFalse("Відпустка" in sealed)
        assertNotEquals(sealed, cipher.seal("Відпустка", "folder"))
        assertEquals("Відпустка", cipher.open(sealed, "folder"))
        assertThrows(GeneralSecurityException::class.java) { cipher.open(sealed, "name") }
    }

    private fun sealed(content: ByteArray, label: String): ByteArray {
        val output = ByteArrayOutputStream()
        cipher.encrypt(output, label).use { it.write(content) }
        return output.toByteArray()
    }
}
