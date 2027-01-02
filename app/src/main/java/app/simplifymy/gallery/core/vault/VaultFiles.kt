package app.simplifymy.gallery.core.vault

import android.content.Context
import android.net.Uri
import app.simplifymy.gallery.core.database.VaultMediumEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val ENCRYPTED = "sealed"

class Written(val name: String, val size: Long)

@Singleton
class VaultFiles @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir get() = File(context.noBackupFilesDir, "vault").apply { mkdirs() }
    private val authority = "${context.packageName}.private"

    fun file(name: String) = File(dir, name)

    fun uriOf(name: String, mime: String?): Uri =
        if (!name.isEncrypted) Uri.fromFile(file(name))
        else Uri.Builder().scheme("content").authority(authority).appendPath(name).apply { if (mime != null) appendQueryParameter(MIME, mime) }.build()

    fun open(name: String, cipher: VaultCipher?): InputStream {
        val input = file(name).inputStream()
        return if (name.isEncrypted) checkNotNull(cipher) { "Locked." }.decrypt(input, name.id) else input
    }

    fun write(extension: String, cipher: VaultCipher?, id: String = UUID.randomUUID().toString(), open: () -> InputStream?): Written? {
        val name = if (cipher != null) "$id.$ENCRYPTED" else if (extension.isEmpty()) id else "$id.$extension"
        val file = file(name)
        val size = runCatching {
            val read = MessageDigest.getInstance(SHA)
            val size = FileOutputStream(file).use { disk ->
                val output = if (cipher != null) cipher.encrypt(Unclosed(disk), id) else Unclosed(disk)
                val size = output.use { DigestInputStream(checkNotNull(open()), read).use { input -> input.copyTo(it, BUFFER) } }
                disk.fd.sync()
                size
            }
            size.takeIf { it > 0 && MessageDigest.isEqual(read.digest(), open(name, cipher).use(::digest)) }
        }.getOrNull()
        if (size == null) file.delete()
        return size?.let { Written(name, it) }
    }

    private fun digest(input: InputStream): ByteArray {
        val digest = MessageDigest.getInstance(SHA)
        val buffer = ByteArray(BUFFER)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return digest.digest()
            digest.update(buffer, 0, read)
        }
    }

    fun clearLeftovers(media: List<VaultMediumEntity>) {
        val kept = media.associate { it.file.id to it.file }
        dir.listFiles()?.filter { kept[it.name.id].let { name -> name != null && name != it.name } }?.forEach { it.delete() }
    }

    private class Unclosed(private val output: OutputStream) : OutputStream() {
        override fun write(byte: Int) = output.write(byte)
        override fun write(bytes: ByteArray, offset: Int, length: Int) = output.write(bytes, offset, length)
        override fun flush() = output.flush()
    }

    companion object {
        const val MIME = "type"
        private const val SHA = "SHA-256"
        private const val BUFFER = 256 * 1024
    }
}

val String.id: String get() = substringBefore('.')
val String.isEncrypted: Boolean get() = endsWith(".$ENCRYPTED")
