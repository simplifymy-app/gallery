package app.simplifymy.gallery.core.vault

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel

class VaultProvider : ContentProvider() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun files(): VaultFiles
        fun lock(): VaultLock
    }

    private val entry by lazy { EntryPointAccessors.fromApplication(checkNotNull(context), Entry::class.java) }

    override fun onCreate() = true

    override fun getType(uri: Uri): String? = uri.getQueryParameter(VaultFiles.MIME)

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment?.takeIf { it.isEncrypted && '/' !in it } ?: throw FileNotFoundException()
        val cipher = entry.lock().cipher.value ?: throw FileNotFoundException("Locked.")
        if (mode != "r") throw FileNotFoundException("Read only.")
        val channel = cipher.decrypt(RandomAccessFile(entry.files().file(name), "r").channel, name.id)
        val thread = HandlerThread("vault-read").apply { start() }
        return try {
            checkNotNull(context).getSystemService(StorageManager::class.java)
                .openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, Reader(channel, thread), Handler(thread.looper))
        } catch (error: Exception) {
            channel.close()
            thread.quitSafely()
            throw FileNotFoundException(error.message)
        }
    }

    private class Reader(private val channel: SeekableByteChannel, private val thread: HandlerThread) : ProxyFileDescriptorCallback() {

        override fun onGetSize(): Long = reading("size") { channel.size() }

        override fun onRead(offset: Long, size: Int, data: ByteArray): Int = reading("read") {
            if (offset >= channel.size()) return@reading 0
            channel.position(offset)
            val buffer = ByteBuffer.wrap(data, 0, size)
            while (buffer.hasRemaining() && channel.read(buffer) >= 0) Unit
            buffer.position()
        }

        override fun onRelease() {
            runCatching { channel.close() }
            thread.quitSafely()
        }

        private fun <T> reading(name: String, block: () -> T): T = try {
            block()
        } catch (error: Exception) {
            throw ErrnoException(name, OsConstants.EIO, error)
        }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
