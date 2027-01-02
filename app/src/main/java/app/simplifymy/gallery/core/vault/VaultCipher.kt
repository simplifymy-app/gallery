package app.simplifymy.gallery.core.vault

import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import com.google.crypto.tink.subtle.AesGcmJce
import com.google.crypto.tink.subtle.Hkdf
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.SeekableByteChannel
import java.util.Base64

private const val ALGORITHM = "HmacSha256"
private const val MAC = "HMACSHA256"
const val KEY_BYTES = 32
private const val SEGMENT = 256 * 1024

fun fileCipher(key: ByteArray) = AesGcmHkdfStreaming(key, ALGORITHM, KEY_BYTES, SEGMENT, 0)

class VaultCipher(master: ByteArray) {

    private val files = fileCipher(subkey(master, "files"))
    private val texts = AesGcmJce(subkey(master, "texts"))

    fun encrypt(output: OutputStream, label: String): OutputStream = files.newEncryptingStream(output, label.toByteArray())

    fun decrypt(input: InputStream, label: String): InputStream = files.newDecryptingStream(input, label.toByteArray())

    fun decrypt(channel: SeekableByteChannel, label: String): SeekableByteChannel =
        files.newSeekableDecryptingChannel(channel, label.toByteArray())

    fun seal(text: String, label: String): String =
        Base64.getEncoder().encodeToString(texts.encrypt(text.toByteArray(), label.toByteArray()))

    fun open(sealed: String, label: String): String =
        texts.decrypt(Base64.getDecoder().decode(sealed), label.toByteArray()).toString(Charsets.UTF_8)

    private fun subkey(master: ByteArray, purpose: String): ByteArray =
        Hkdf.computeHkdf(MAC, master, ByteArray(0), purpose.toByteArray(), KEY_BYTES)
}
