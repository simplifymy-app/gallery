package app.simplifymy.gallery

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry

object MediaSeed {

    const val FOLDER = "SimplifyE2E"

    private val COLLECTION = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val VIDEOS = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    private const val VIDEO_ASSET = "e2e_clip.mp4"
    const val EDITABLE_VIDEO_ASSET = "e2e_clip_long.mp4"
    const val BLUE_THEN_RED_VIDEO_ASSET = "e2e_clip_scrub.mp4"

    fun insert(
        context: Context,
        names: List<String>,
        tint: Int = Color.rgb(110, 139, 255),
        folder: String = "Pictures/$FOLDER",
        collection: Uri = COLLECTION,
        width: Int = 64,
        height: Int = 64,
    ) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(tint) }
        names.forEach { name ->
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(collection, values) ?: return@forEach
            context.contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
        }
        bitmap.recycle()
    }

    fun count(context: Context, nameLike: String, folderLike: String = "%$FOLDER%"): Int =
        context.contentResolver.query(
            COLLECTION,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf(folderLike, nameLike),
            null,
        )?.use { it.count } ?: 0

    fun editedSize(context: Context): Pair<Int, Int> {
        val uri = context.contentResolver.query(
            COLLECTION,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf("%$FOLDER%", "%_edited_%"),
            null,
        )?.use { if (it.moveToFirst()) android.content.ContentUris.withAppendedId(COLLECTION, it.getLong(0)) else null }
            ?: return 0 to 0
        val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
        return options.outWidth to options.outHeight
    }

    fun uriOf(context: Context, name: String): Uri? =
        context.contentResolver.query(
            COLLECTION,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf("%$FOLDER%", name),
            null,
        )?.use { if (it.moveToFirst()) ContentUris.withAppendedId(COLLECTION, it.getLong(0)) else null }

    fun bytesOf(context: Context, name: String): ByteArray =
        context.contentResolver.openInputStream(checkNotNull(uriOf(context, name)))!!.use { it.readBytes() }

    fun moveTo(context: Context, name: String, folder: String) {
        val uri = uriOf(context, name) ?: return
        context.contentResolver.update(
            uri,
            ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, folder) },
            null,
            null,
        )
    }

    fun trash(context: Context, name: String) {
        val uri = uriOf(context, name) ?: return
        context.contentResolver.update(
            uri,
            ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) },
            null,
            null,
        )
    }

    fun insertVideo(context: Context, name: String, folder: String = "Movies/$FOLDER", asset: String = VIDEO_ASSET) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(VIDEOS, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { output ->
            InstrumentationRegistry.getInstrumentation().context.assets.open(asset).use { it.copyTo(output) }
        }
        context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    fun editedVideoSize(context: Context): Pair<Int, Int>? {
        val uri = context.contentResolver.query(
            VIDEOS,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
            arrayOf("e2e_%_edited_%"),
            null,
        )?.use { if (it.moveToFirst()) ContentUris.withAppendedId(VIDEOS, it.getLong(0)) else null } ?: return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            width to height
        } finally {
            retriever.release()
        }
    }

    fun folderOf(context: Context, name: String): String? = foldersOf(context, name).firstOrNull()

    fun foldersOf(context: Context, name: String): List<String> =
        listOf(COLLECTION, VIDEOS).flatMap { collection ->
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                arrayOf(name),
                null,
            )?.use { cursor -> List(cursor.count) { cursor.moveToPosition(it); cursor.getString(0) } }.orEmpty()
        }

    fun isTrashed(context: Context, name: String): Boolean =
        context.contentResolver.query(
            COLLECTION,
            arrayOf(MediaStore.MediaColumns._ID),
            Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "${MediaStore.MediaColumns.DISPLAY_NAME} = ?")
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(name))
                putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
            },
            null,
        )?.use { it.count > 0 } ?: false

    fun clear(context: Context) {
        listOf(COLLECTION, VIDEOS).forEach { collection ->
            context.contentResolver.delete(
                collection,
                Bundle().apply {
                    putString(
                        ContentResolver.QUERY_ARG_SQL_SELECTION,
                        "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? OR ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ?",
                    )
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf("%$FOLDER%", "e2e_%"))
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                },
            )
        }
    }
}
