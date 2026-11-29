package app.simplifymy.gallery.core.codec

import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.VideoDecoderOutputBuffer

class FfmpegVideoException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

@OptIn(UnstableApi::class)
internal class FfmpegVideoDecoder(format: Format, threads: Int) :
    SimpleDecoder<DecoderInputBuffer, VideoDecoderOutputBuffer, FfmpegVideoException>(
        arrayOfNulls(BUFFERS),
        arrayOfNulls(BUFFERS),
    ) {

    private val handle = FfmpegNative.open(
        checkNotNull(FfmpegNative.decoderFor(format.sampleMimeType)),
        format.initializationData.takeIf { it.isNotEmpty() }?.reduce(ByteArray::plus),
        format.width.coerceAtLeast(0),
        format.height.coerceAtLeast(0),
        threads,
    )

    @Volatile var outputMode: Int = C.VIDEO_OUTPUT_MODE_NONE

    init {
        if (handle == 0L) throw FfmpegVideoException("Couldn't open the FFmpeg decoder for ${format.sampleMimeType}")
        setInitialInputBufferSize(format.maxInputSize.takeIf { it != Format.NO_VALUE } ?: INPUT_BUFFER_SIZE)
    }

    override fun getName(): String = "ffmpeg"

    override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer() = VideoDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable) = FfmpegVideoException("Unexpected decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: VideoDecoderOutputBuffer,
        reset: Boolean,
    ): FfmpegVideoException? {
        if (reset) FfmpegNative.flush(handle)
        val data = checkNotNull(inputBuffer.data)
        val result = FfmpegNative.decode(handle, data, data.limit(), inputBuffer.timeUs)
        if (result < 0) return FfmpegVideoException("FFmpeg decode error $result")
        val timeUs = if (result == 1) FfmpegNative.frameTimeUs(handle) else inputBuffer.timeUs
        outputBuffer.init(if (timeUs == FfmpegNative.NO_TIMESTAMP) inputBuffer.timeUs else timeUs, outputMode, null)
        if (result == 0 || !isAtLeastOutputStartTimeUs(outputBuffer.timeUs)) {
            outputBuffer.shouldBeSkipped = true
            return null
        }
        val width = FfmpegNative.frameWidth(handle)
        val height = FfmpegNative.frameHeight(handle)
        val uvStride = (width + 1) / 2
        val copied = outputBuffer.initForYuvFrame(width, height, width, uvStride, VideoDecoderOutputBuffer.COLORSPACE_UNKNOWN) &&
            FfmpegNative.copyFrame(handle, checkNotNull(outputBuffer.data), width, uvStride)
        if (!copied) return FfmpegVideoException("Unsupported FFmpeg frame layout")
        outputBuffer.format = inputBuffer.format
        return null
    }

    fun renderToSurface(outputBuffer: VideoDecoderOutputBuffer, surface: Surface) {
        val strides = checkNotNull(outputBuffer.yuvStrides)
        val rendered = FfmpegNative.render(
            surface,
            checkNotNull(outputBuffer.data),
            outputBuffer.width,
            outputBuffer.height,
            strides[0],
            strides[1],
        )
        if (!rendered) throw FfmpegVideoException("Couldn't render the frame to the surface")
    }

    override fun release() {
        super.release()
        FfmpegNative.close(handle)
    }
}

private const val BUFFERS = 4
private const val INPUT_BUFFER_SIZE = 768 * 1024
