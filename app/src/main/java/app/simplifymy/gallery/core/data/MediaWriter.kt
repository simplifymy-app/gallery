package app.simplifymy.gallery.core.data

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext
import app.simplifymy.gallery.core.media.EDITABLE_MIME_TYPES
import app.simplifymy.gallery.core.media.MetadataEdit
import app.simplifymy.gallery.core.media.copyShotDetailsTo
import app.simplifymy.gallery.core.media.write
import app.simplifymy.gallery.core.model.MediaType
import androidx.exifinterface.media.ExifInterface
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.PRIMARY_VOLUME
import app.simplifymy.gallery.core.model.Place
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class CopyPlace { BesideOriginal, Pictures, Movies }

private val PICTURES = "${android.os.Environment.DIRECTORY_PICTURES}/"
private val MOVIES = "${android.os.Environment.DIRECTORY_MOVIES}/"
private val DOWNLOADS = "${android.os.Environment.DIRECTORY_DOWNLOADS}/"

@Singleton
class MediaWriter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    fun trashRequest(media: List<Medium>, trashed: Boolean): IntentSender =
        MediaStore.createTrashRequest(resolver, media.map(Medium::uri), trashed).intentSender

    fun deleteRequest(media: List<Medium>): IntentSender =
        MediaStore.createDeleteRequest(resolver, media.map(Medium::uri)).intentSender

    fun writeRequest(media: List<Medium>): IntentSender =
        MediaStore.createWriteRequest(resolver, media.map(Medium::uri)).intentSender

    suspend fun saveCopy(source: Medium, bitmap: Bitmap): CopyPlace? = withContext(Dispatchers.IO) {
        saveBeside(source, MediaType.Image, editedName(source.name, "jpg"), "image/jpeg", PICTURES, CopyPlace.Pictures) { output ->
            writeWithExif(output, { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }) {
                runCatching { resolver.openInputStream(source.uri)?.use { ExifInterface(it).copyShotDetailsTo(this) } }
                fillMissingDate(source)
                saveAttributes()
            }
        }
    }

    suspend fun saveFrame(source: Medium, frame: Bitmap, at: Long): CopyPlace? = withContext(Dispatchers.IO) {
        saveBeside(source, MediaType.Image, frameName(source.name, at), "image/jpeg", PICTURES, CopyPlace.Pictures) { output ->
            writeWithExif(output, { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) }) {
                if (source.dateTaken > 0) {
                    write(MetadataEdit(taken = source.dateTaken + at))
                    saveAttributes()
                }
            }
        }
    }

    suspend fun saveVideoCopy(source: Medium, video: File): CopyPlace? = withContext(Dispatchers.IO) {
        saveBeside(source, MediaType.Video, editedName(source.name, "mp4"), "video/mp4", MOVIES, CopyPlace.Movies) { output ->
            video.inputStream().use { it.copyTo(output) }
        }
    }

    private fun saveBeside(
        source: Medium,
        type: MediaType,
        name: String,
        mime: String,
        fallback: String,
        fallbackPlace: CopyPlace,
        write: (OutputStream) -> Unit,
    ): CopyPlace? {
        val beside = placeOf(source) ?: Place(fallback)
        return when {
            insert(type, name, mime, beside.path, volume = beside.volume, write = write) != null ->
                if (beside == Place(fallback)) fallbackPlace else CopyPlace.BesideOriginal
            insert(type, name, mime, fallback, write = write) != null -> fallbackPlace
            else -> null
        }
    }

    suspend fun restore(open: () -> InputStream, type: MediaType, name: String, mime: String, folder: String, dateTaken: Long): Boolean = withContext(Dispatchers.IO) {
        val fallback = if (type == MediaType.Video) MOVIES else PICTURES
        listOf(folder, fallback).any { target ->
            insert(type, name, mime, target, dateTaken) { output -> open().use { it.copyTo(output) } } != null
        }
    }

    suspend fun writeMetadata(medium: Medium, edit: MetadataEdit): Boolean = withContext(Dispatchers.IO) {
        val draft = File.createTempFile("metadata", null, context.cacheDir)
        runCatching {
            draft.outputStream().use { copyOriginal(medium, it) }
            ExifInterface(draft).run {
                write(edit)
                saveAttributes()
            }
            resolver.openOutputStream(medium.uri, "wt")?.use { output -> draft.inputStream().use { it.copyTo(output) } }
                ?: error("Unable to write ${medium.uri}.")
        }.also { draft.delete() }.isSuccess
    }

    suspend fun copy(source: Medium, place: Place): Boolean = withContext(Dispatchers.IO) {
        copyOf(source, place) { copyContent(source, it) } != null
    }

    suspend fun move(medium: Medium, place: Place): String? {
        val staysOnVolume = placeOf(medium)?.volume == place.volume
        return if (staysOnVolume && update(medium, MediaStore.MediaColumns.RELATIVE_PATH, place.path)) medium.name
        else moveByCopy(medium, place)
    }

    suspend fun rename(medium: Medium, name: String): String? =
        name.takeIf { update(medium, MediaStore.MediaColumns.DISPLAY_NAME, name) }

    suspend fun copyInto(source: Medium, tree: Uri): Boolean = withContext(Dispatchers.IO) {
        documentCopyOf(source, tree) { copyContent(source, it) } != null
    }

    suspend fun moveInto(medium: Medium, tree: Uri): String? = withContext(Dispatchers.IO) {
        val copy = documentCopyOf(medium, tree) { copyOriginal(medium, it) } ?: return@withContext null
        replaceOriginal(medium, copy) { DocumentsContract.deleteDocument(resolver, copy) }
    }

    private suspend fun moveByCopy(medium: Medium, place: Place): String? = withContext(Dispatchers.IO) {
        val copy = copyOf(medium, place, medium.dateModified) { copyOriginal(medium, it) } ?: return@withContext null
        replaceOriginal(medium, copy) { resolver.delete(copy, null, null) }
    }

    private fun replaceOriginal(medium: Medium, copy: Uri, discardCopy: () -> Unit): String? {
        val removed = runCatching { resolver.delete(medium.uri, null, null) > 0 }.getOrDefault(false)
        if (!removed) {
            runCatching(discardCopy)
            return null
        }
        return displayNameOf(copy) ?: medium.name
    }

    private fun documentCopyOf(source: Medium, tree: Uri, content: (OutputStream) -> Unit): Uri? {
        val mime = resolver.getType(source.uri) ?: return null
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = runCatching { DocumentsContract.createDocument(resolver, folder, mime, source.name) }.getOrNull()
            ?: return null
        runCatching {
            resolver.openOutputStream(created)?.use { output -> writeKeepingDate(source, mime, output, content) }
                ?: error("Unable to open $created.")
        }.onFailure {
            runCatching { DocumentsContract.deleteDocument(resolver, created) }
            return null
        }
        return created
    }

    private fun writeKeepingDate(source: Medium, mime: String, output: OutputStream, content: (OutputStream) -> Unit) {
        if (mime !in EDITABLE_MIME_TYPES) return content(output)
        writeWithExif(output, content) { if (fillMissingDate(source)) saveAttributes() }
    }

    private fun ExifInterface.fillMissingDate(source: Medium): Boolean {
        if (source.dateTaken <= 0 || getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) != null) return false
        write(MetadataEdit(taken = source.dateTaken))
        return true
    }

    private fun writeWithExif(output: OutputStream, content: (OutputStream) -> Unit, edit: ExifInterface.() -> Unit) {
        val draft = File.createTempFile("copy", null, context.cacheDir)
        try {
            draft.outputStream().use(content)
            runCatching { ExifInterface(draft).edit() }
            draft.inputStream().use { it.copyTo(output) }
        } finally {
            draft.delete()
        }
    }

    private fun copyContent(source: Medium, output: OutputStream) {
        resolver.openInputStream(source.uri)?.use { it.copyTo(output) } ?: error("Unable to read ${source.uri}.")
    }

    private fun copyOriginal(source: Medium, output: OutputStream) {
        resolver.openFileDescriptor(source.uri, "rw")?.let(ParcelFileDescriptor::AutoCloseInputStream)?.use { it.copyTo(output) }
            ?: error("Unable to read ${source.uri}.")
    }

    private fun copyOf(source: Medium, place: Place, modified: Long? = null, content: (OutputStream) -> Unit): Uri? {
        val mime = resolver.getType(source.uri) ?: return null
        return insert(source.type, source.name, mime, place.path, modified, place.volume, content)
    }

    private fun placeOf(medium: Medium): Place? =
        resolver.query(medium.uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.VOLUME_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) Place(it.getString(0) ?: return null, it.getString(1) ?: PRIMARY_VOLUME) else null }

    private fun displayNameOf(uri: Uri): String? =
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    private suspend fun update(medium: Medium, column: String, value: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            resolver.update(medium.uri, ContentValues().apply { put(column, value) }, null, null) > 0
        }.getOrDefault(false)
    }

    private fun insert(
        type: MediaType,
        name: String,
        mime: String,
        folder: String,
        dateTaken: Long? = null,
        volume: String = PRIMARY_VOLUME,
        write: (OutputStream) -> Unit,
    ): Uri? {
        val collection = when {
            folder.startsWith(DOWNLOADS) -> MediaStore.Downloads.getContentUri(volume)
            type == MediaType.Video -> MediaStore.Video.Media.getContentUri(volume)
            else -> MediaStore.Images.Media.getContentUri(volume)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = runCatching { resolver.insert(collection, values) }.getOrNull() ?: return null
        runCatching {
            resolver.openOutputStream(uri)?.use(write) ?: error("Unable to open $uri.")
        }.onFailure {
            resolver.delete(uri, null, null)
            return null
        }
        if (dateTaken != null) backdate(uri, dateTaken)
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    private fun backdate(uri: Uri, time: Long) {
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.let { File(it).setLastModified(time) }
        }
    }
}

internal fun frameName(name: String, at: Long): String {
    val stem = name.substringBeforeLast('.', name)
    val seconds = at / 1000
    return "%s_%02d-%02d-%03d.jpg".format(Locale.ROOT, stem, seconds / 60, seconds % 60, at % 1000)
}

private fun editedName(name: String, extension: String): String {
    val stem = name.substringBeforeLast('.', name)
    return "${stem}_edited_${System.currentTimeMillis()}.$extension"
}
