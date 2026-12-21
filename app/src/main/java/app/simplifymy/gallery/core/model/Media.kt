package app.simplifymy.gallery.core.model

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

enum class MediaType { Image, Video, Gif }

data class Medium(
    val id: Long,
    override val name: String,
    val bucketId: Long,
    override val dateTaken: Long,
    override val dateModified: Long,
    override val size: Long,
    val type: MediaType,
    val durationMs: Long,
    val isFavorite: Boolean,
    val uri: Uri = mediaUri(id, type),
) : Sortable {
    override val typeRank: Int get() = type.ordinal
}

data class TrashedMedium(val medium: Medium, val expiresAt: Long) {
    fun daysLeft(now: Long): Int = ((expiresAt - now + DAY_MS - 1) / DAY_MS).toInt().coerceAtLeast(0)
}

private const val DAY_MS = 24 * 60 * 60 * 1000L

data class Folder(
    val bucketId: Long,
    val name: String,
    val itemCount: Int,
    val size: Long,
    val dateTaken: Long,
    val dateModified: Long,
    val coverId: Long,
    val coverType: Int,
    val isPinned: Boolean = false,
    val path: String = "",
    val volume: String = PRIMARY_VOLUME,
) {
    val place: Place get() = Place(path, volume)
    val isRecent: Boolean get() = bucketId == RECENT_BUCKET_ID
    val coverUri: Uri get() = mediaUri(coverId, MediaType.entries[coverType])
}

const val PRIMARY_VOLUME = MediaStore.VOLUME_EXTERNAL_PRIMARY

data class Place(val path: String, val volume: String = PRIMARY_VOLUME)

const val RECENT_BUCKET_ID = Long.MIN_VALUE

fun List<Folder>.recent(): Folder? = maxByOrNull(Folder::dateTaken)?.copy(
    bucketId = RECENT_BUCKET_ID,
    name = "",
    itemCount = sumOf(Folder::itemCount),
    size = sumOf(Folder::size),
    dateModified = maxOf(Folder::dateModified),
    isPinned = false,
)

data class FolderEntry(
    val bucketId: Long,
    val name: String,
    val path: String,
    val itemCount: Int,
)

fun renamedFolderPath(relativePath: String, name: String): String? {
    val parent = relativePath.trimEnd('/').substringBeforeLast('/', "")
    return if (parent.isEmpty()) null else "$parent/${name.trim()}/"
}

fun mediaUri(id: Long, type: MediaType): Uri = ContentUris.withAppendedId(
    if (type == MediaType.Video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    else MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
    id,
)
