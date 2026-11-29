package app.simplifymy.gallery.feature.editor

import androidx.annotation.StringRes
import app.simplifymy.gallery.R
import java.util.Locale
import kotlin.math.roundToInt

enum class VideoTab(@StringRes val labelRes: Int) {
    Presets(R.string.editor_presets),
    Adjust(R.string.editor_adjust),
    Trim(R.string.editor_trim),
    Rotate(R.string.editor_rotate),
}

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

    fun turned(clockwise: Boolean): VideoEdits = copy(turns = (turns + if (clockwise) 1 else 3) % 4)
    fun mirroredAcross(): VideoEdits = copy(turns = (4 - turns) % 4, mirrored = !mirrored)
    fun flippedVertically(): VideoEdits = copy(turns = (6 - turns) % 4, mirrored = !mirrored)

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

fun resolutionsFor(source: FrameSize): List<VideoResolution> =
    VideoResolution.entries.filter { it.edge == null || it.edge < source.shortEdge }

fun outputSize(source: FrameSize, turns: Int, resolution: VideoResolution): FrameSize {
    val frame = if (turns % 2 == 1) source.turned else source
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
