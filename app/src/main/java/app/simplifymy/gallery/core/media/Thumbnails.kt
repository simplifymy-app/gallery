package app.simplifymy.gallery.core.media

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.CancellationSignal
import android.util.Size
import android.webkit.MimeTypeMap
import app.simplifymy.gallery.core.codec.FfmpegFrames
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.ContentMetadata
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.size.Scale
import coil3.size.pxOrElse
import coil3.toCoilUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class Thumbnail(val uri: Uri)

class ThumbnailFetcher(
    private val context: Context,
    private val data: Thumbnail,
    private val options: Options,
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val signal = CancellationSignal()
        coroutineContext[Job]?.invokeOnCompletion { signal.cancel() }
        val size = Size(
            options.size.width.pxOrElse { FALLBACK_PX },
            options.size.height.pxOrElse { FALLBACK_PX },
        )
        val bitmap = try {
            thumbnail(size, signal)
        } catch (_: IOException) {
            null
        } ?: videoFrame(size)
        val sharp = bitmap?.takeIf { needsSharperCrop(it, size) }?.let { centerCrop(size) }
        (sharp ?: bitmap)?.let { ImageFetchResult(it.asImage(), isSampled = true, dataSource = DataSource.DISK) }
            ?: original()
    }

    private val mime: String? by lazy {
        context.contentResolver.getType(data.uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(data.uri.lastPathSegment?.substringAfterLast('.')?.lowercase())
    }

    private val isPrivate get() = data.uri.authority == "${context.packageName}.private"

    private fun thumbnail(size: Size, signal: CancellationSignal): Bitmap {
        if (isPrivate && mime?.startsWith("video/") == true) return privateFrame(size)
        if (data.uri.scheme != ContentResolver.SCHEME_FILE) return context.contentResolver.loadThumbnail(data.uri, size, signal)
        val file = File(checkNotNull(data.uri.path))
        return if (mime?.startsWith("video/") == true) ThumbnailUtils.createVideoThumbnail(file, size, signal)
        else ThumbnailUtils.createImageThumbnail(file, size, signal)
    }

    private fun privateFrame(size: Size): Bitmap = try {
        MediaMetadataRetriever().use { video ->
            video.setDataSource(context, data.uri)
            val duration = video.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            video.getScaledFrameAtTime(duration * 1000 / 3, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size.width, size.height)
        }
    } catch (error: RuntimeException) {
        throw IOException(error)
    } ?: throw IOException("No frame in ${data.uri}.")

    private fun videoFrame(size: Size): Bitmap? =
        if (mime?.startsWith("video/") == true) FfmpegFrames.frame(context, data.uri, size) else null

    private fun needsSharperCrop(thumbnail: Bitmap, target: Size): Boolean =
        options.scale == Scale.FILL &&
            max(target.width.toFloat() / thumbnail.width, target.height.toFloat() / thumbnail.height) > MAX_THUMBNAIL_UPSCALE &&
            mime?.startsWith("image/") == true

    private fun centerCrop(target: Size): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, data.uri)) { decoder, info, _ ->
            val scale = min(1f, max(target.width.toFloat() / info.size.width, target.height.toFloat() / info.size.height))
            val width = (info.size.width * scale).roundToInt()
            val height = (info.size.height * scale).roundToInt()
            val cropWidth = min(target.width, width)
            val cropHeight = min(target.height, height)
            val left = (width - cropWidth) / 2
            val top = (height - cropHeight) / 2
            decoder.setTargetSize(width, height)
            decoder.crop = Rect(left, top, left + cropWidth, top + cropHeight)
        }
    } catch (_: IOException) {
        null
    }

    private fun original(): FetchResult {
        val resolver = context.contentResolver
        val descriptor = checkNotNull(resolver.openAssetFileDescriptor(data.uri, "r")) {
            "Unable to open ${data.uri}."
        }
        return SourceFetchResult(
            source = ImageSource(
                source = descriptor.createInputStream().source().buffer(),
                fileSystem = options.fileSystem,
                metadata = ContentMetadata(data.uri.toCoilUri(), descriptor),
            ),
            mimeType = mime,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<Thumbnail> {
        override fun create(data: Thumbnail, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbnailFetcher(context, data, options)
    }
}

class ThumbnailKeyer : Keyer<Thumbnail> {
    override fun key(data: Thumbnail, options: Options): String = "${data.uri}#${options.scale}"
}

private const val FALLBACK_PX = 512
private const val MAX_THUMBNAIL_UPSCALE = 1.5f
