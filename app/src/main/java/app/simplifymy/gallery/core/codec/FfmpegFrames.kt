package app.simplifymy.gallery.core.codec

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaFormat
import android.net.Uri
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.MediaExtractorCompat
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class VideoOutline(val durationMs: Long, val width: Int, val height: Int)

internal object FfmpegFrames {

    fun describe(context: Context, uri: Uri): VideoOutline? = withTrack(context, uri) { _, format ->
        VideoOutline(
            durationMs = format.durationUs() / 1_000,
            width = format.getInteger(MediaFormat.KEY_WIDTH, 0),
            height = format.getInteger(MediaFormat.KEY_HEIGHT, 0),
        )
    }

    @OptIn(UnstableApi::class)
    fun frame(context: Context, uri: Uri, target: Size, atMs: Long? = null, exact: Boolean = false): Bitmap? = withTrack(context, uri) { extractor, format ->
        val time = atMs?.times(1_000) ?: (format.durationUs() / 3)
        if (time > 0) extractor.seekTo(time, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
        val handle = FfmpegNative.open(
            checkNotNull(FfmpegNative.decoderFor(format.getString(MediaFormat.KEY_MIME))),
            extradata(format),
            format.getInteger(MediaFormat.KEY_WIDTH, 0),
            format.getInteger(MediaFormat.KEY_HEIGHT, 0),
            1,
        )
        if (handle == 0L) return@withTrack null
        try {
            decodeFirst(extractor, handle, target, until = if (exact) time else null)
        } finally {
            FfmpegNative.close(handle)
        }
    }

    @OptIn(UnstableApi::class)
    private fun <T> withTrack(context: Context, uri: Uri, read: (MediaExtractorCompat, MediaFormat) -> T?): T? {
        if (!FfmpegNative.isAvailable) return null
        val extractor = MediaExtractorCompat(NumericTrackIds(GalleryExtractorsFactory()), DefaultDataSource.Factory(context))
        try {
            extractor.setDataSource(uri, 0)
            val track = (0 until extractor.trackCount).firstOrNull {
                val mime = extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)
                MimeTypes.isVideo(mime) && FfmpegNative.canDecode(mime)
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            return read(extractor, format)
        } catch (_: IOException) {
            return null
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.durationUs(): Long = getLong(MediaFormat.KEY_DURATION, 0L)

    @OptIn(UnstableApi::class)
    private fun decodeFirst(extractor: MediaExtractorCompat, handle: Long, target: Size, until: Long?): Bitmap? {
        var buffer = ByteBuffer.allocateDirect(0)
        var decoded = false
        for (sample in 0 until if (until == null) MAX_SAMPLES else MAX_EXACT_SAMPLES) {
            val size = extractor.sampleSize.toInt()
            if (size < 0) return if (decoded) toBitmap(handle, target) else null
            if (buffer.capacity() < size) buffer = ByteBuffer.allocateDirect(size)
            buffer.clear()
            extractor.readSampleData(buffer, 0)
            val time = extractor.sampleTime
            if (FfmpegNative.decode(handle, buffer, size, time) == 1) decoded = true
            if (decoded && (until == null || time >= until)) return toBitmap(handle, target)
            extractor.advance()
        }
        return null
    }

    private fun toBitmap(handle: Long, target: Size): Bitmap? {
        val width = FfmpegNative.frameWidth(handle)
        val height = FfmpegNative.frameHeight(handle)
        val scale = min(1f, max(target.width.toFloat() / width, target.height.toFloat() / height))
        val bitmap = Bitmap.createBitmap(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
        return bitmap.takeIf { FfmpegNative.toBitmap(handle, it) }
    }

    private fun extradata(format: MediaFormat): ByteArray? {
        val parts = generateSequence(0) { it + 1 }
            .map { format.getByteBuffer("csd-$it") }
            .takeWhile { it != null }
            .filterNotNull()
            .map { buffer -> ByteArray(buffer.remaining()).also { buffer.duplicate().get(it) } }
            .toList()
        return parts.takeIf { it.isNotEmpty() }?.reduce(ByteArray::plus)
    }
}

private const val MAX_SAMPLES = 60
private const val MAX_EXACT_SAMPLES = 900
