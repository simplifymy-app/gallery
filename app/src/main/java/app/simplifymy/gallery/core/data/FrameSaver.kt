package app.simplifymy.gallery.core.data

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Size
import app.simplifymy.gallery.core.codec.FfmpegFrames
import app.simplifymy.gallery.core.model.Medium
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FrameSaver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val writer: MediaWriter,
) {
    suspend fun save(video: Medium, at: Long): CopyPlace? = withContext(Dispatchers.IO) {
        val frame = systemFrame(video, at)
            ?: FfmpegFrames.frame(context, video.uri, FULL_SIZE, at, exact = true)
            ?: return@withContext null
        writer.saveFrame(video, frame, at).also { frame.recycle() }
    }

    private fun systemFrame(video: Medium, at: Long): Bitmap? = runCatching {
        MediaMetadataRetriever().use {
            it.setDataSource(context, video.uri)
            it.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
        }
    }.getOrNull()

    private companion object {
        val FULL_SIZE = Size(Int.MAX_VALUE, Int.MAX_VALUE)
    }
}
