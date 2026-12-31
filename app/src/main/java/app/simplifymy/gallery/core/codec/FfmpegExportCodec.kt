package app.simplifymy.gallery.core.codec

import android.content.Context
import android.media.MediaCodec
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.transformer.Codec
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.ExportException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.PriorityQueue

@OptIn(UnstableApi::class)
class GalleryDecoderFactory private constructor(private val platform: Codec.DecoderFactory) : Codec.DecoderFactory by platform {

    constructor(context: Context) : this(DefaultDecoderFactory.Builder(context).build())

    override fun createForAudioDecoding(format: Format): Codec =
        if (format.sampleMimeType in FfmpegNative.AUDIO && FfmpegNative.canDecode(format.sampleMimeType)) {
            FfmpegExportAudioCodec(format)
        } else {
            platform.createForAudioDecoding(format)
        }

    override fun createForVideoDecoding(format: Format, outputSurface: Surface, requestSdrToneMapping: Boolean): Codec =
        if (format.sampleMimeType in FfmpegNative.LEGACY && FfmpegNative.canDecode(format.sampleMimeType)) {
            FfmpegExportVideoCodec(format, outputSurface)
        } else {
            platform.createForVideoDecoding(format, outputSurface, requestSdrToneMapping)
        }
}

@OptIn(UnstableApi::class)
private abstract class FfmpegExportCodec(protected val format: Format, inputSize: Int) : Codec {

    protected val handle = FfmpegNative.open(
        checkNotNull(FfmpegNative.decoderFor(format.sampleMimeType)),
        format.initializationData.takeIf { it.isNotEmpty() }?.reduce(ByteArray::plus),
        format.width.coerceAtLeast(0),
        format.height.coerceAtLeast(0),
        1,
    )
    protected val frame = MediaCodec.BufferInfo()
    private val input = ByteBuffer.allocateDirect(inputSize)
    private var frameReady = false
    private var decodedFormat: Format? = null
    private val waitingTimes = PriorityQueue<Long>()
    private var lastTimeUs = Long.MIN_VALUE
    private var inputEnded = false
    private var drained = false

    init {
        if (handle == 0L) throw failure("Couldn't open the decoder", ExportException.ERROR_CODE_DECODER_INIT_FAILED)
    }

    protected abstract fun describeFrame(): Format

    protected open fun frameSize(): Int = 0

    override fun getConfigurationFormat(): Format = format

    override fun getName(): String = "ffmpeg"

    override fun getInputSurface(): Surface = throw UnsupportedOperationException()

    override fun maybeDequeueInputBuffer(inputBuffer: DecoderInputBuffer): Boolean {
        if (frameReady || inputEnded) return false
        input.clear()
        inputBuffer.data = input
        return true
    }

    override fun queueInputBuffer(inputBuffer: DecoderInputBuffer) {
        val size = inputBuffer.data?.remaining() ?: 0
        inputBuffer.data = null
        if (size > 0) {
            waitingTimes += inputBuffer.timeUs
            val result = FfmpegNative.decode(handle, input, size, inputBuffer.timeUs)
            if (result < 0) throw failure("FFmpeg decode error $result")
            if (result == 1) onFrame()
        }
        if (inputBuffer.isEndOfStream) inputEnded = true
    }

    override fun signalEndOfInputStream() = throw UnsupportedOperationException()

    override fun getInputFormat(): Format = format

    override fun getOutputFormat(): Format? {
        advance()
        return decodedFormat
    }

    override fun getOutputBuffer(): ByteBuffer? = null

    override fun getOutputBufferInfo(): MediaCodec.BufferInfo? {
        advance()
        return frame.takeIf { frameReady }
    }

    override fun releaseOutputBuffer(render: Boolean) {
        if (render) releaseOutputBuffer(frame.presentationTimeUs) else frameReady = false
    }

    override fun isEnded(): Boolean {
        advance()
        return drained && !frameReady
    }

    override fun release() = FfmpegNative.close(handle)

    private fun advance() {
        if (frameReady || !inputEnded || drained) return
        if (FfmpegNative.drain(handle)) onFrame() else drained = true
    }

    private fun onFrame() {
        val timeUs = waitingTimes.poll() ?: lastTimeUs
        while (waitingTimes.size > REORDERED_FRAMES) waitingTimes.poll()
        lastTimeUs = if (timeUs > lastTimeUs) timeUs else lastTimeUs + MINIMUM_FRAME_US
        frame.set(0, frameSize(), lastTimeUs, 0)
        frameReady = true
        if (decodedFormat == null) decodedFormat = describeFrame()
    }

    protected fun failure(message: String, code: Int = ExportException.ERROR_CODE_DECODING_FAILED): ExportException =
        ExportException.createForCodec(
            FfmpegException(message),
            code,
            ExportException.CodecInfo(format.toString(), MimeTypes.isVideo(format.sampleMimeType), true, name),
        )
}

@OptIn(UnstableApi::class)
private class FfmpegExportVideoCodec(format: Format, private val surface: Surface) :
    FfmpegExportCodec(format, maxOf(format.width * format.height * 3 / 2, MINIMUM_VIDEO_INPUT)) {

    private var target: TimedSurface? = null

    override fun getMaxPendingFrameCount(): Int = 1

    override fun describeFrame(): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.VIDEO_RAW)
        .setWidth(FfmpegNative.frameWidth(handle))
        .setHeight(FfmpegNative.frameHeight(handle))
        .setColorInfo(ColorInfo.SDR_BT709_LIMITED)
        .build()

    override fun releaseOutputBuffer(renderPresentationTimeUs: Long) {
        val target = target ?: TimedSurface(surface, FfmpegNative.frameWidth(handle), FfmpegNative.frameHeight(handle)).also { target = it }
        if (!FfmpegNative.toRgba(handle, target.pixels, target.width, target.height, target.stride)) {
            throw failure("Unsupported FFmpeg frame layout")
        }
        target.show(renderPresentationTimeUs)
        releaseOutputBuffer(false)
    }

    override fun release() {
        target?.release()
        super.release()
    }
}

@OptIn(UnstableApi::class)
private class FfmpegExportAudioCodec(format: Format) : FfmpegExportCodec(format, AUDIO_INPUT) {

    private val samples = ByteBuffer.allocateDirect(AUDIO_OUTPUT).order(ByteOrder.nativeOrder())

    override fun describeFrame(): Format =
        Util.getPcmFormat(C.ENCODING_PCM_16BIT, FfmpegNative.channelCount(handle), FfmpegNative.sampleRate(handle))

    override fun frameSize(): Int {
        val size = FfmpegNative.pcmSize(handle)
        if (!FfmpegNative.copySamples(handle, samples)) throw failure("Unsupported FFmpeg sample layout")
        samples.position(0).limit(size)
        return size
    }

    override fun getOutputBuffer(): ByteBuffer? = if (outputBufferInfo == null) null else samples

    override fun releaseOutputBuffer(renderPresentationTimeUs: Long) = throw UnsupportedOperationException()
}

private const val REORDERED_FRAMES = 1
private const val MINIMUM_FRAME_US = 1_000L
private const val MINIMUM_VIDEO_INPUT = 1024 * 1024
private const val AUDIO_INPUT = 16 * 1024
private const val AUDIO_OUTPUT = 32 * 1024
