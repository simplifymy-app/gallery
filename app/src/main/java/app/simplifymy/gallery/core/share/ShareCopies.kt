package app.simplifymy.gallery.core.share

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import app.simplifymy.gallery.core.media.panoramaXmp
import app.simplifymy.gallery.core.model.Medium
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

enum class Container { Jpeg, Png, Webp, Iso, Bare, Unknown }

private val ISO_STARTS = setOf("ftyp", "moov", "mdat", "wide", "free", "skip", "pnot")

fun containerOf(head: ByteArray): Container {
    val text = head.toString(Charsets.ISO_8859_1)
    return when {
        text.startsWith("\u00FF\u00D8\u00FF") -> Container.Jpeg
        text.startsWith("\u0089PNG") -> Container.Png
        text.startsWith("RIFF") && text.startsWith("WEBP", 8) -> Container.Webp
        text.length >= 8 && text.substring(4, 8) in ISO_STARTS -> Container.Iso
        text.startsWith("GIF8") || text.startsWith("BM") -> Container.Bare
        else -> Container.Unknown
    }
}

@Singleton
class ShareCopies @Inject constructor(@ApplicationContext private val context: Context) {

    private val resolver get() = context.contentResolver
    private val root get() = File(context.cacheDir, "shared")

    suspend fun clean(medium: Medium): Uri? = withContext(Dispatchers.IO) {
        ensureActive()
        val folder = File(root, UUID.randomUUID().toString())
        val uri = runCatching { cleaned(medium, folder) }.getOrNull()
        if (uri == null || uri == medium.uri) folder.deleteRecursively()
        uri
    }

    suspend fun clearOld() = withContext(Dispatchers.IO) {
        val limit = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        root.listFiles()?.filter { it.lastModified() < limit }?.forEach { it.deleteRecursively() }
        Unit
    }

    private fun cleaned(medium: Medium, folder: File): Uri? {
        val target by lazy { File(folder.apply { mkdirs() }, medium.name) }
        when (containerOf(open(medium) { input -> ByteArray(12).let { it.copyOf(input.read(it).coerceAtLeast(0)) } })) {
            Container.Jpeg -> redraw(medium, target) { input, exif ->
                target.outputStream().buffered().use { cleanJpeg(input, it, exif.panoramaXmp()) }
            }
            Container.Png -> redraw(medium, target) { input, _ -> target.outputStream().buffered().use { cleanPng(input, it) } }
            Container.Webp -> redraw(medium, target) { input, _ -> cleanWebp(input, target) }
            Container.Iso -> {
                val patches = patchesFor(medium) ?: return null
                if (patches.isEmpty()) return medium.uri
                open(medium) { input -> target.outputStream().use { input.copyTo(it) } }
                RandomAccessFile(target, "rw").use { file -> patches.forEach(file::apply) }
            }
            Container.Bare -> return medium.uri
            Container.Unknown -> return null
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.shared", target)
    }

    private fun redraw(medium: Medium, target: File, write: (InputStream, ExifInterface) -> Unit) {
        val exif = open(medium) { ExifInterface(it) }
        open(medium) { write(it, exif) }
        val kept = KEPT_TAGS.mapNotNull { tag -> exif.getAttribute(tag)?.let { tag to it } }
        if (kept.isEmpty()) return
        ExifInterface(target).run {
            kept.forEach { (tag, value) -> setAttribute(tag, value) }
            saveAttributes()
        }
    }

    private fun patchesFor(medium: Medium): List<Patch>? {
        val taken = runCatching { open(medium) { ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) } }.getOrNull()
        return resolver.openFileDescriptor(medium.uri, "r")?.use { fd ->
            FileInputStream(fd.fileDescriptor).channel.use { isoPatches(it, taken) }
        }
    }

    private fun <T> open(medium: Medium, read: (InputStream) -> T): T =
        resolver.openInputStream(medium.uri)?.buffered()?.use(read) ?: error("Unable to read ${medium.uri}.")

    private companion object {
        val KEPT_TAGS = listOf(ExifInterface.TAG_ORIENTATION, ExifInterface.TAG_DATETIME_ORIGINAL)
    }
}

fun RandomAccessFile.apply(patch: Patch) {
    seek(patch.position)
    write(patch.head)
    val blank = ByteArray(1 shl 16) { patch.fill }
    var left = patch.length - patch.head.size
    while (left > 0) {
        val step = minOf(left, blank.size.toLong()).toInt()
        write(blank, 0, step)
        left -= step
    }
}
