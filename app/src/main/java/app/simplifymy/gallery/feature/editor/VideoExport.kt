package app.simplifymy.gallery.feature.editor

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SingleColorLut
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExoPlayerAssetLoader
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import app.simplifymy.gallery.core.codec.GalleryDecoderFactory
import app.simplifymy.gallery.core.codec.GalleryExtractorsFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class VideoSource(val uri: Uri, val durationMs: Long, val frame: FrameSize)

@OptIn(UnstableApi::class)
fun gradeEffect(grading: PhotoEdits): Effect? {
    val grade = PhotoGrade(grading)
    return if (grade.isIdentity) null else SingleColorLut.createFromCube(lutCube(grade))
}

@OptIn(UnstableApi::class)
private fun exportEffects(edits: VideoEdits, source: FrameSize, resolution: VideoResolution): List<Effect> = buildList {
    gradeEffect(edits.grading)?.let(::add)
    if (edits.mirrored) add(ScaleAndRotateTransformation.Builder().setScale(-1f, 1f).build())
    if (edits.turns != 0) add(ScaleAndRotateTransformation.Builder().setRotationDegrees(-90f * edits.turns).build())
    if (edits.crop != FULL_FRAME) add(cropEffect(cropPixels(edits.crop, edits.orientedFrame(source)), edits.orientedFrame(source)))
    val frame = edits.croppedFrame(source)
    val output = outputSize(frame, resolution)
    if (output.shortEdge < frame.shortEdge) {
        add(Presentation.createForWidthAndHeight(output.width, output.height, Presentation.LAYOUT_STRETCH_TO_FIT))
    }
}

@OptIn(UnstableApi::class)
private fun cropEffect(box: PixelBox, frame: FrameSize): Effect = Crop(
    2f * box.left / frame.width - 1f,
    2f * (box.left + box.width) / frame.width - 1f,
    1f - 2f * (box.top + box.height) / frame.height,
    1f - 2f * box.top / frame.height,
)

@OptIn(UnstableApi::class)
suspend fun exportVideo(
    context: Context,
    source: VideoSource,
    edits: VideoEdits,
    options: SaveOptions,
    target: File,
    onProgress: (Float) -> Unit,
) = withContext(Dispatchers.Main.immediate) {
    val output = outputSize(edits.croppedFrame(source.frame), options.resolution)
    val effects = withContext(Dispatchers.Default) { exportEffects(edits, source.frame, options.resolution) }
    val clip = MediaItem.ClippingConfiguration.Builder()
        .setStartPositionMs(edits.startMs)
        .setEndPositionMs(if (edits.endMs >= source.durationMs) C.TIME_END_OF_SOURCE else edits.endMs)
        .build()
    val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(source.uri).setClippingConfiguration(clip).build())
        .setRemoveAudio(edits.muted)
        .setEffects(Effects(emptyList(), effects))
        .build()
    val settings = VideoEncoderSettings.Builder().setBitrate(videoBitrate(output, options.quality)).build()
    val transformer = Transformer.Builder(context)
        .setVideoMimeType(MimeTypes.VIDEO_H264)
        .setAudioMimeType(MimeTypes.AUDIO_AAC)
        .setAssetLoaderFactory(
            ExoPlayerAssetLoader.Factory(
                context,
                GalleryDecoderFactory(context),
                Clock.DEFAULT,
                DefaultMediaSourceFactory(context, GalleryExtractorsFactory()),
            )
        )
        .setEncoderFactory(DefaultEncoderFactory.Builder(context).setRequestedVideoEncoderSettings(settings).build())
        .build()

    coroutineScope {
        val ticker = launch {
            val holder = ProgressHolder()
            while (true) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                delay(PROGRESS_TICK_MS)
            }
        }
        try {
            suspendCancellableCoroutine { continuation ->
                transformer.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) = continuation.resume(Unit)

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) =
                        continuation.resumeWithException(exportException)
                })
                transformer.start(item, target.absolutePath)
                continuation.invokeOnCancellation { transformer.cancel() }
            }
        } finally {
            ticker.cancel()
        }
    }
}

private const val PROGRESS_TICK_MS = 200L
