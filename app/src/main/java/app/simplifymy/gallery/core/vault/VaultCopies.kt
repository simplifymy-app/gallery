package app.simplifymy.gallery.core.vault

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import com.google.crypto.tink.subtle.AesGcmHkdfStreaming
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

private val MAGIC = "SGPRIV01".toByteArray(Charsets.US_ASCII)
private const val SALT_BYTES = 16
private const val ITERATIONS = 600_000
private const val MAX_ITERATIONS = 10_000_000
private const val HEADER_BYTES = 8 + SALT_BYTES + 4
private const val ITEM = 1
private const val END = 0
private const val MIN_PASSWORD = 8

class WrongPassword : IOException()
class NotACopy : IOException()

fun isStrongPassword(password: String) = password.length >= MIN_PASSWORD && !password.all(Char::isDigit)

class CopyWriter(output: OutputStream, password: String, iterations: Int = ITERATIONS) : AutoCloseable {

    private val data: DataOutputStream
    private var count = 0

    init {
        val header = ByteBuffer.allocate(HEADER_BYTES)
            .put(MAGIC).put(ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)).putInt(iterations).array()
        output.write(header)
        data = DataOutputStream(copyCipher(password, header).newEncryptingStream(output, header))
    }

    fun write(item: VaultItem, input: InputStream, onBytes: (Long) -> Unit = {}) {
        data.writeByte(ITEM)
        listOf(item.folder, item.name, item.originalPath, item.mime).forEach(data::writeUTF)
        data.writeByte(item.type)
        data.writeLong(item.dateTaken)
        data.writeLong(item.durationMs)
        data.writeLong(item.size)
        val buffer = ByteArray(1 shl 16)
        var left = item.size
        while (left > 0) {
            val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) throw EOFException("${item.size} bytes expected.")
            data.write(buffer, 0, read)
            left -= read
            onBytes(read.toLong())
        }
        count++
    }

    fun finish() {
        data.writeByte(END)
        data.writeInt(count)
    }

    override fun close() = data.close()
}

fun readCopy(input: InputStream, password: String, onItem: (VaultItem, InputStream) -> Unit): Int {
    val header = ByteArray(HEADER_BYTES)
    try {
        DataInputStream(input).readFully(header)
    } catch (_: EOFException) {
        throw NotACopy()
    }
    if (!header.copyOf(MAGIC.size).contentEquals(MAGIC)) throw NotACopy()
    val data = DataInputStream(copyCipher(password, header).newDecryptingStream(input, header).buffered(1 shl 16))
    var mark = try {
        data.readUnsignedByte()
    } catch (_: IOException) {
        throw WrongPassword()
    }
    var count = 0
    while (mark == ITEM) {
        val (folder, name, path, mime) = List(4) { data.readUTF() }
        val type = data.readUnsignedByte()
        val taken = data.readLong()
        val duration = data.readLong()
        val size = data.readLong()
        val content = Limited(data, size)
        onItem(VaultItem(folder, name, path, mime, type, size, taken, duration), content)
        content.skipRest()
        count++
        mark = data.readUnsignedByte()
    }
    if (mark != END || data.readInt() != count || data.read() != -1) throw IOException("Damaged copy.")
    return count
}

private fun copyCipher(password: String, header: ByteArray): AesGcmHkdfStreaming {
    val salt = header.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
    val iterations = ByteBuffer.wrap(header, MAGIC.size + SALT_BYTES, 4).int
    if (iterations !in 1..MAX_ITERATIONS) throw NotACopy()
    return fileCipher(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BYTES * 8)).encoded
    )
}

private class Limited(input: InputStream, private var left: Long) : FilterInputStream(input) {
    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xFF }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        if (left <= 0) return -1
        val read = super.read(bytes, offset, minOf(left, length.toLong()).toInt())
        if (read < 0) throw EOFException()
        left -= read
        return read
    }

    fun skipRest() {
        val buffer = ByteArray(1 shl 16)
        while (read(buffer, 0, buffer.size) >= 0) Unit
    }

    override fun close() = Unit
}

sealed interface CopyResult {
    data object Saved : CopyResult
    data object SaveFailed : CopyResult
    data class Restored(val added: Int, val complete: Boolean) : CopyResult
    data object WrongPassword : CopyResult
    data object NotACopy : CopyResult
}

@Singleton
class VaultCopies @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: VaultStore,
    private val lock: VaultLock,
) {
    private val prefs = context.getSharedPreferences("vault_lock", Context.MODE_PRIVATE)
    private val copiedUpTo = MutableStateFlow(prefs.getLong(KEY_COPIED, 0L))

    @OptIn(ExperimentalCoroutinesApi::class)
    val uncopied: Flow<Int> = copiedUpTo.flatMapLatest(store::countAfter)

    suspend fun save(target: Uri, password: String, onProgress: (Float) -> Unit): CopyResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        runCatching {
            val items = store.items()
            val total = items.sumOf { it.second.size }.coerceAtLeast(1) * 2f
            var done = 0L
            val onBytes = { count: Long ->
                done += count
                onProgress(done / total)
            }
            checkNotNull(resolver.openOutputStream(target, "wt")).buffered(1 shl 16).use { output ->
                CopyWriter(output, password).use { copy ->
                    items.forEach { (_, item, open) -> open().use { copy.write(item, it, onBytes) } }
                    copy.finish()
                }
            }
            val count = checkNotNull(resolver.openInputStream(target)).use { input ->
                readCopy(input, password) { item, _ -> onBytes(item.size) }
            }
            check(count == items.size)
            markCopied(items.maxOfOrNull { it.first } ?: 0L)
            CopyResult.Saved
        }.getOrElse {
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            CopyResult.SaveFailed
        }
    }

    suspend fun restore(source: Uri, password: String, onItem: (Int) -> Unit): CopyResult = withContext(Dispatchers.IO) {
        val cipher = lock.cipher.value.takeIf { lock.config.value?.encrypts == true }
        if (cipher == null && lock.config.value?.encrypts == true) return@withContext CopyResult.Restored(0, complete = false)
        val present = store.items().mapTo(HashSet()) { it.second.key() }
        val allCopied = uncopied.first() == 0
        var added = 0
        var complete = true
        try {
            checkNotNull(context.contentResolver.openInputStream(source)).buffered(1 shl 16).use { input ->
                readCopy(input, password) { item, content ->
                    if (!present.add(item.key())) return@readCopy
                    if (runBlocking { store.add(item, cipher) { content } } != null) onItem(++added) else complete = false
                }
            }
            if (complete && allCopied) markCopied(store.items().maxOfOrNull { it.first } ?: 0L)
            CopyResult.Restored(added, complete)
        } catch (_: WrongPassword) {
            CopyResult.WrongPassword
        } catch (_: NotACopy) {
            CopyResult.NotACopy
        } catch (_: Exception) {
            CopyResult.Restored(added, complete = false)
        }
    }

    private fun markCopied(last: Long) {
        prefs.edit { putLong(KEY_COPIED, last) }
        copiedUpTo.value = last
    }

    private fun VaultItem.key() = listOf(folder, name, size, dateTaken)

    private companion object {
        const val KEY_COPIED = "copied_up_to"
    }
}
