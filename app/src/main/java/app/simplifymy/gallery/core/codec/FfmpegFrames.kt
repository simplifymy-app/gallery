package app.simplifymy.gallery.core.codec

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaFormat
import android.net.Uri
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.MediaExtractorCompat
import java.io.IOException
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object FfmpegFrames {

    @OptIn(UnstableApi::class)
    fun frame(context: Context, uri: Uri, target: Size): Bitmap? {
        if (!FfmpegNative.isAvailable) return null
        val extractor = MediaExtractorCompat(AviFirstExtractorsFactory(), DefaultDataSource.Factory(context))
        try {
            extractor.setDataSource(uri, 0)
            val track = (0 until extractor.trackCount).firstOrNull {
                FfmpegNative.canDecode(extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME))
            } ?: return null
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            if (format.containsKey(MediaFormat.KEY_DURATION)) {
                extractor.seekTo(format.getLong(MediaFormat.KEY_DURATION) / 3, MediaExtractorCompat.SEEK_TO_PREVIOUS_SYNC)
            }
            val handle = FfmpegNative.open(
                checkNotNull(FfmpegNative.decoderFor(format.getString(MediaFormat.KEY_MIME))),
                extradata(format),
                format.getInteger(MediaFormat.KEY_WIDTH, 0),
                format.getInteger(MediaFormat.KEY_HEIGHT, 0),
                1,
            )
            if (handle == 0L) return null
            try {
                return decodeFirst(extractor, handle, target)
            } finally {
                FfmpegNative.close(handle)
            }
        } catch (_: IOException) {
            return null
        } finally {
            extractor.release()
        }
    }

    @OptIn(UnstableApi::class)
    private fun decodeFirst(extractor: MediaExtractorCompat, handle: Long, target: Size): Bitmap? {
        var buffer = ByteBuffer.allocateDirect(0)
        for (sample in 0 until MAX_SAMPLES) {
            val size = extractor.sampleSize.toInt()
            if (size < 0) return null
            if (buffer.capacity() < size) buffer = ByteBuffer.allocateDirect(size)
            buffer.clear()
            extractor.readSampleData(buffer, 0)
            if (FfmpegNative.decode(handle, buffer, size, extractor.sampleTime) == 1) return toBitmap(handle, target)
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
