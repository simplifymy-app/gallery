package app.simplifymy.gallery.core.codec

import android.content.Context
import android.os.Handler
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.VideoDecoderOutputBuffer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.DecoderVideoRenderer
import androidx.media3.exoplayer.video.VideoRendererEventListener

@OptIn(UnstableApi::class)
internal class FfmpegVideoRenderer(
    private val mimeTypes: Set<String>,
    eventHandler: Handler?,
    eventListener: VideoRendererEventListener?,
) : DecoderVideoRenderer(JOINING_TIME_MS, eventHandler, eventListener, MAX_DROPPED_FRAMES) {

    private var decoder: FfmpegVideoDecoder? = null

    override fun getName(): String = "FfmpegVideoRenderer"

    override fun supportsFormat(format: Format): Int = when {
        format.sampleMimeType !in mimeTypes || !FfmpegNative.canDecode(format.sampleMimeType) ->
            RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        format.cryptoType != C.CRYPTO_TYPE_NONE -> RendererCapabilities.create(C.FORMAT_UNSUPPORTED_DRM)
        else -> RendererCapabilities.create(
            C.FORMAT_HANDLED,
            RendererCapabilities.ADAPTIVE_SEAMLESS,
            RendererCapabilities.TUNNELING_NOT_SUPPORTED,
        )
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): FfmpegVideoDecoder {
        val threads = Runtime.getRuntime().availableProcessors().coerceAtMost(MAX_THREADS)
        return FfmpegVideoDecoder(format, threads).also { decoder = it }
    }

    override fun renderOutputBufferToSurface(outputBuffer: VideoDecoderOutputBuffer, surface: Surface) {
        checkNotNull(decoder).renderToSurface(outputBuffer, surface)
        outputBuffer.release()
    }

    override fun setDecoderOutputMode(outputMode: Int) {
        decoder?.outputMode = outputMode
    }

    override fun canReuseDecoder(decoderName: String, oldFormat: Format, newFormat: Format): DecoderReuseEvaluation {
        val same = oldFormat.sampleMimeType == newFormat.sampleMimeType && oldFormat.initializationDataEquals(newFormat)
        return DecoderReuseEvaluation(
            decoderName,
            oldFormat,
            newFormat,
            if (same) DecoderReuseEvaluation.REUSE_RESULT_YES_WITHOUT_RECONFIGURATION else DecoderReuseEvaluation.REUSE_RESULT_NO,
            if (same) 0 else DecoderReuseEvaluation.DISCARD_REASON_INITIALIZATION_DATA_CHANGED,
        )
    }
}

@OptIn(UnstableApi::class)
class GalleryRenderersFactory(context: Context, private val preferSoftware: Boolean = false) : DefaultRenderersFactory(context) {

    init {
        setEnableDecoderFallback(true)
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        out += FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        val first = if (preferSoftware) FfmpegNative.LEGACY + FfmpegNative.MODERN else FfmpegNative.LEGACY
        out += FfmpegVideoRenderer(first, eventHandler, eventListener)
        super.buildVideoRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out,
        )
        if (!preferSoftware) out += FfmpegVideoRenderer(FfmpegNative.MODERN, eventHandler, eventListener)
    }
}

@OptIn(UnstableApi::class)
fun PlaybackException.softwareDecoderCanRecover(): Boolean =
    this is ExoPlaybackException &&
        type == ExoPlaybackException.TYPE_RENDERER &&
        FfmpegNative.canDecode(rendererFormat?.sampleMimeType)

private const val JOINING_TIME_MS = 5_000L
private const val MAX_DROPPED_FRAMES = 50
private const val MAX_THREADS = 4
