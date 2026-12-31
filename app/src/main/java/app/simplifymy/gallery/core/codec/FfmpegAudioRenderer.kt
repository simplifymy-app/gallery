package app.simplifymy.gallery.core.codec

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer

@OptIn(UnstableApi::class)
internal class FfmpegAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
) : DecoderAudioRenderer<FfmpegAudioDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "FfmpegAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int = when {
        format.sampleMimeType !in FfmpegNative.AUDIO || !FfmpegNative.canDecode(format.sampleMimeType) -> C.FORMAT_UNSUPPORTED_TYPE
        !sinkSupportsFormat(format.decodedAudio()) -> C.FORMAT_UNSUPPORTED_SUBTYPE
        format.cryptoType != C.CRYPTO_TYPE_NONE -> C.FORMAT_UNSUPPORTED_DRM
        else -> C.FORMAT_HANDLED
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?) = FfmpegAudioDecoder(format)

    override fun getOutputFormat(decoder: FfmpegAudioDecoder): Format = decoder.outputFormat
}

@OptIn(UnstableApi::class)
internal class FfmpegAudioDecoder(format: Format) :
    SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, FfmpegException>(
        arrayOfNulls(BUFFERS),
        arrayOfNulls(BUFFERS),
    ) {

    val outputFormat: Format = format.decodedAudio()

    private val handle = FfmpegNative.open(checkNotNull(FfmpegNative.decoderFor(format.sampleMimeType)), null, 0, 0, 1)

    init {
        if (handle == 0L) throw FfmpegException("Couldn't open the FFmpeg decoder for ${format.sampleMimeType}")
        setInitialInputBufferSize(INPUT_BUFFER_SIZE)
    }

    override fun getName(): String = "ffmpeg"

    override fun createInputBuffer() = DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer() = SimpleDecoderOutputBuffer { releaseOutputBuffer(it) }

    override fun createUnexpectedDecodeException(error: Throwable) = FfmpegException("Unexpected decode error", error)

    override fun decode(inputBuffer: DecoderInputBuffer, outputBuffer: SimpleDecoderOutputBuffer, reset: Boolean): FfmpegException? {
        if (reset) FfmpegNative.flush(handle)
        val data = checkNotNull(inputBuffer.data)
        val result = FfmpegNative.decode(handle, data, data.limit(), inputBuffer.timeUs)
        if (result < 0) return FfmpegException("FFmpeg decode error $result")
        if (result == 0) {
            outputBuffer.shouldBeSkipped = true
            return null
        }
        val size = FfmpegNative.pcmSize(handle)
        val samples = outputBuffer.init(inputBuffer.timeUs, size)
        if (!FfmpegNative.copySamples(handle, samples)) return FfmpegException("Unsupported FFmpeg sample layout")
        samples.position(0).limit(size)
        return null
    }

    override fun release() {
        super.release()
        FfmpegNative.close(handle)
    }
}

@OptIn(UnstableApi::class)
internal fun Format.decodedAudio(): Format = Util.getPcmFormat(C.ENCODING_PCM_16BIT, channelCount, sampleRate)

internal fun FfmpegNative.pcmSize(handle: Long): Int = sampleCount(handle) * channelCount(handle) * Short.SIZE_BYTES

private const val BUFFERS = 16
private const val INPUT_BUFFER_SIZE = 4 * 1024
