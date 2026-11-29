package app.simplifymy.gallery.core.codec

import android.graphics.Bitmap
import android.view.Surface
import androidx.media3.common.MimeTypes
import java.nio.ByteBuffer

internal object FfmpegNative {

    val isAvailable: Boolean = runCatching { System.loadLibrary("galleryffmpeg") }.isSuccess

    const val NO_TIMESTAMP = Long.MIN_VALUE

    val LEGACY = setOf(
        MimeTypes.VIDEO_MP4V,
        MimeTypes.VIDEO_DIVX,
        MimeTypes.VIDEO_MP42,
        MimeTypes.VIDEO_MP43,
        MimeTypes.VIDEO_MPEG2,
        MimeTypes.VIDEO_VC1,
        MimeTypes.VIDEO_MJPEG,
    )

    val MODERN = setOf(MimeTypes.VIDEO_H264, MimeTypes.VIDEO_H265)

    fun decoderFor(mimeType: String?): String? = when (mimeType) {
        MimeTypes.VIDEO_H264 -> "h264"
        MimeTypes.VIDEO_H265 -> "hevc"
        MimeTypes.VIDEO_MP4V, MimeTypes.VIDEO_DIVX -> "mpeg4"
        MimeTypes.VIDEO_MP42 -> "msmpeg4v2"
        MimeTypes.VIDEO_MP43 -> "msmpeg4"
        MimeTypes.VIDEO_MPEG2 -> "mpeg2video"
        MimeTypes.VIDEO_VC1 -> "vc1"
        MimeTypes.VIDEO_MJPEG -> "mjpeg"
        else -> null
    }

    fun canDecode(mimeType: String?): Boolean {
        val name = decoderFor(mimeType) ?: return false
        return isAvailable && hasDecoder(name)
    }

    @JvmStatic external fun hasDecoder(name: String): Boolean

    @JvmStatic external fun open(name: String, extradata: ByteArray?, width: Int, height: Int, threads: Int): Long

    @JvmStatic external fun close(handle: Long)

    @JvmStatic external fun flush(handle: Long)

    @JvmStatic external fun decode(handle: Long, data: ByteBuffer, size: Int, timeUs: Long): Int

    @JvmStatic external fun frameWidth(handle: Long): Int

    @JvmStatic external fun frameHeight(handle: Long): Int

    @JvmStatic external fun frameTimeUs(handle: Long): Long

    @JvmStatic external fun copyFrame(handle: Long, dst: ByteBuffer, yStride: Int, uvStride: Int): Boolean

    @JvmStatic external fun render(surface: Surface, src: ByteBuffer, width: Int, height: Int, yStride: Int, uvStride: Int): Boolean

    @JvmStatic external fun toBitmap(handle: Long, bitmap: Bitmap): Boolean
}
