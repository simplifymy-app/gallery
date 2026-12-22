package app.simplifymy.gallery.feature.editor

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import app.simplifymy.gallery.R
import java.util.Locale
import kotlin.math.roundToInt

enum class VideoTab(@StringRes val labelRes: Int) {
    Presets(R.string.editor_presets),
    Adjust(R.string.editor_adjust),
    Trim(R.string.editor_trim),
    Crop(R.string.editor_crop),
}

val VIDEO_GROUPS = listOf(AdjustGroup.Light, AdjustGroup.Color)

val Adjustment.videoGroup: AdjustGroup get() = if (group == AdjustGroup.Light) AdjustGroup.Light else AdjustGroup.Color

val VIDEO_ADJUSTMENTS = listOf(
    Adjustment.Exposure,
    Adjustment.Brightness,
    Adjustment.Contrast,
    Adjustment.Highlights,
    Adjustment.Shadows,
    Adjustment.Whites,
    Adjustment.Blacks,
    Adjustment.Saturation,
    Adjustment.Vibrance,
    Adjustment.Temperature,
    Adjustment.Tint,
    Adjustment.Fade,
)

val VIDEO_PACKS = PresetPack.entries - PresetPack.Cameras

const val MIN_CLIP_MS = 1_000L

data class VideoEdits(
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val preset: Preset? = null,
    val presetAmount: Int = 100,
    val adjustments: Map<Adjustment, Int> = emptyMap(),
    val turns: Int = 0,
    val mirrored: Boolean = false,
    val muted: Boolean = false,
    val crop: Rect = FULL_FRAME,
    val ratio: CropRatio = CropRatio.Free,
) {
    val lengthMs: Long get() = endMs - startMs
    val sideways: Boolean get() = turns % 2 == 1

    val grading: PhotoEdits
        get() = PhotoEdits(preset = preset, presetAmount = presetAmount, adjustments = adjustments)

    operator fun get(adjustment: Adjustment): Int = adjustments[adjustment] ?: 0

    fun with(adjustment: Adjustment, value: Int): VideoEdits {
        val clamped = value.coerceIn(adjustment.range)
        return copy(adjustments = if (clamped == 0) adjustments - adjustment else adjustments + (adjustment to clamped))
    }

    fun startingAt(ms: Long): VideoEdits = copy(startMs = ms.coerceIn(0L, (endMs - shortest(endMs)).coerceAtLeast(0L)))

    fun endingAt(ms: Long, durationMs: Long): VideoEdits =
        copy(endMs = ms.coerceIn((startMs + shortest(durationMs)).coerceAtMost(durationMs), durationMs))

    fun turned(clockwise: Boolean): VideoEdits =
        copy(turns = (turns + if (clockwise) 1 else 3) % 4, crop = crop.turned(clockwise))

    fun mirroredAcross(): VideoEdits =
        copy(turns = (4 - turns) % 4, mirrored = !mirrored, crop = crop.mirroredAcross())

    fun flippedVertically(): VideoEdits =
        copy(turns = (6 - turns) % 4, mirrored = !mirrored, crop = Rect(crop.left, 1f - crop.bottom, crop.right, 1f - crop.top))

    fun upright(): VideoEdits {
        val unturned = (0 until turns).fold(this) { edits, _ -> edits.turned(clockwise = false) }
        return if (mirrored) unturned.mirroredAcross() else unturned
    }

    fun croppedTo(ratio: CropRatio, source: FrameSize): VideoEdits {
        val frame = orientedFrame(source)
        return copy(ratio = ratio, crop = centredCrop(frame.width, frame.height, ratio.aspect(frame.width, frame.height)))
    }

    fun orientedFrame(source: FrameSize): FrameSize = if (sideways) source.turned else source

    fun croppedFrame(source: FrameSize): FrameSize = orientedFrame(source).let { frame ->
        if (crop == FULL_FRAME) frame else cropPixels(crop, frame).let { FrameSize(it.width, it.height) }
    }

    private fun shortest(durationMs: Long) = MIN_CLIP_MS.coerceAtMost(durationMs)
}

enum class VideoResolution(val edge: Int?, val label: String = "") {
    Original(null),
    P1080(1080, "1080p"),
    P720(720, "720p"),
    P480(480, "480p"),
}

enum class VideoQuality(@StringRes val labelRes: Int, val factor: Float) {
    High(R.string.quality_high, 1.6f),
    Medium(R.string.quality_medium, 1f),
    Low(R.string.quality_low, 0.5f),
}

data class SaveOptions(
    val resolution: VideoResolution = VideoResolution.Original,
    val quality: VideoQuality = VideoQuality.High,
)

data class FrameSize(val width: Int, val height: Int) {
    val shortEdge: Int get() = minOf(width, height)
    val turned: FrameSize get() = FrameSize(height, width)
}

data class PixelBox(val left: Int, val top: Int, val width: Int, val height: Int)

fun cropPixels(crop: Rect, frame: FrameSize): PixelBox {
    val width = evenSpan(crop.width, frame.width)
    val height = evenSpan(crop.height, frame.height)
    return PixelBox(
        left = (crop.left * frame.width).roundToInt().coerceIn(0, frame.width - width),
        top = (crop.top * frame.height).roundToInt().coerceIn(0, frame.height - height),
        width = width,
        height = height,
    )
}

private fun evenSpan(fraction: Float, length: Int): Int {
    val span = (fraction * length).roundToInt().coerceIn(2, length)
    return span - span % 2
}

fun resolutionsFor(source: FrameSize): List<VideoResolution> =
    VideoResolution.entries.filter { it.edge == null || it.edge < source.shortEdge }

fun outputSize(frame: FrameSize, resolution: VideoResolution): FrameSize {
    val edge = resolution.edge?.takeIf { it < frame.shortEdge } ?: return frame.even()
    val scale = edge.toFloat() / frame.shortEdge
    return FrameSize((frame.width * scale).roundToInt(), (frame.height * scale).roundToInt()).even()
}

private fun FrameSize.even() = FrameSize(width - width % 2, height - height % 2)

fun videoBitrate(size: FrameSize, quality: VideoQuality): Int =
    (size.width.toLong() * size.height * BITS_PER_PIXEL_SECOND * quality.factor).toLong()
        .coerceIn(MIN_BITRATE, MAX_BITRATE).toInt()

fun estimatedBytes(videoBitrate: Int, lengthMs: Long, sound: Boolean): Long =
    (videoBitrate + if (sound) AUDIO_BITRATE else 0) * lengthMs / 8_000L

fun formatClock(ms: Long): String {
    val tenths = (ms.coerceAtLeast(0L) + 50L) / 100L
    return String.format(Locale.US, "%02d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10)
}

private const val BITS_PER_PIXEL_SECOND = 3f
private const val MIN_BITRATE = 500_000L
private const val MAX_BITRATE = 40_000_000L
private const val AUDIO_BITRATE = 128_000L
