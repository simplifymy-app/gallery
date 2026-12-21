package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEditsTest {

    private val clip = VideoEdits(endMs = 20_000L)

    @Test
    fun trimKeepsAtLeastASecond() {
        assertEquals(19_000L, clip.startingAt(19_800L).startMs)
        assertEquals(0L, clip.startingAt(-500L).startMs)
        assertEquals(6_000L, clip.startingAt(5_000L).endingAt(2_000L, 20_000L).endMs)
        assertEquals(20_000L, clip.endingAt(90_000L, 20_000L).endMs)
    }

    @Test
    fun aClipShorterThanASecondStaysWhole() {
        val short = VideoEdits(endMs = 600L)
        assertEquals(0L, short.startingAt(300L).startMs)
        assertEquals(600L, short.endingAt(100L, 600L).endMs)
    }

    @Test
    fun fourQuarterTurnsComeBackAround() {
        var edits = clip
        repeat(4) { edits = edits.turned(clockwise = true) }
        assertEquals(clip, edits)
        assertEquals(3, clip.turned(clockwise = false).turns)
    }

    @Test
    fun mirroringAndFlippingMatchWhatTheFrameDoes() {
        val corners = intArrayOf(0, 1, 2, 3)
        val turned = clip.turned(clockwise = true)
        assertArrayEquals(mirror(corners.shown(turned)), corners.shown(turned.mirroredAcross()))
        assertArrayEquals(flip(corners.shown(turned)), corners.shown(turned.flippedVertically()))
        assertEquals(clip, clip.mirroredAcross().mirroredAcross())
        assertEquals(clip.turned(true).turned(true), clip.mirroredAcross().flippedVertically())
    }

    @Test
    fun aResolutionNeverEnlargesAndStaysEven() {
        val phone = FrameSize(1080, 1920)
        assertEquals(FrameSize(720, 1280), outputSize(phone, VideoResolution.P720))
        assertEquals(FrameSize(1280, 720), outputSize(phone.turned, VideoResolution.P720))
        assertEquals(phone, outputSize(phone, VideoResolution.P1080))
        assertEquals(FrameSize(850, 480), outputSize(FrameSize(1279, 721), VideoResolution.P480))
        assertEquals(listOf(VideoResolution.Original, VideoResolution.P720, VideoResolution.P480), resolutionsFor(phone))
    }

    @Test
    fun aCropFollowsTheFrameThroughTurnsAndMirrors() {
        val corner = clip.copy(crop = Rect(0f, 0f, 0.5f, 0.25f))
        assertEquals(Rect(0.75f, 0f, 1f, 0.5f), corner.turned(clockwise = true).crop)
        assertEquals(Rect(0.5f, 0f, 1f, 0.25f), corner.mirroredAcross().crop)
        assertEquals(Rect(0f, 0.75f, 0.5f, 1f), corner.flippedVertically().crop)
        assertEquals(corner, corner.turned(clockwise = true).turned(clockwise = false))
        assertEquals(corner, corner.mirroredAcross().turned(clockwise = true).upright())
        assertEquals(corner, corner.turned(clockwise = true).flippedVertically().upright())
    }

    @Test
    fun aCroppedFrameIsEvenAndStaysInsideTheSource() {
        val source = FrameSize(1921, 1081)
        val box = cropPixels(Rect(0.5f, 0.5f, 1f, 1f), source)
        assertEquals(0, box.width % 2 + box.height % 2)
        assertTrue(box.left + box.width <= source.width && box.top + box.height <= source.height)
        assertEquals(source, clip.croppedFrame(source))
    }

    @Test
    fun aRatioCropsTheTurnedFrame() {
        val wide = FrameSize(1920, 1080)
        assertEquals(FrameSize(1080, 1080), clip.croppedTo(CropRatio.Square, wide).croppedFrame(wide))
        assertEquals(FrameSize(1080, 1350), clip.turned(clockwise = true).croppedTo(CropRatio.Portrait, wide).croppedFrame(wide))
        val square = clip.croppedTo(CropRatio.Square, wide).croppedFrame(wide)
        assertEquals(FrameSize(720, 720), outputSize(square, VideoResolution.P720))
    }

    @Test
    fun lowerQualityAndSilenceMakeSmallerFiles() {
        val size = FrameSize(1920, 1080)
        val high = videoBitrate(size, VideoQuality.High)
        val low = videoBitrate(size, VideoQuality.Low)
        assertTrue(low < videoBitrate(size, VideoQuality.Medium) && videoBitrate(size, VideoQuality.Medium) < high)
        assertTrue(estimatedBytes(high, 10_000L, sound = false) < estimatedBytes(high, 10_000L, sound = true))
        assertEquals(high * 10L / 8L, estimatedBytes(high, 10_000L, sound = false))
    }

    @Test
    fun clockShowsTenths() {
        assertEquals("00:04.0", formatClock(4_000L))
        assertEquals("01:05.3", formatClock(65_349L))
        assertEquals("00:01.0", formatClock(960L))
    }

    @Test
    fun aLookGoesIntoTheCubeUnchanged() {
        val grading = clip.copy(preset = Preset.Golden).with(Adjustment.Contrast, 20).grading
        val cube = lutCube(PhotoGrade(grading), size = 5)
        val pixels = intArrayOf(opaque(0, 0, 0), opaque(255, 0, 127), opaque(63, 191, 255))
        PhotoGrade(grading).apply(pixels)
        assertEquals(pixels[0], cube[0][0][0])
        assertEquals(pixels[1], cube[4][0][2])
        assertEquals(pixels[2], cube[1][3][4])
    }

    private fun IntArray.shown(edits: VideoEdits): IntArray {
        var corners = if (edits.mirrored) mirror(this) else this
        repeat(edits.turns) { corners = intArrayOf(corners[3], corners[0], corners[1], corners[2]) }
        return corners
    }

    private fun mirror(corners: IntArray) = intArrayOf(corners[1], corners[0], corners[3], corners[2])
    private fun flip(corners: IntArray) = intArrayOf(corners[3], corners[2], corners[1], corners[0])
    private fun opaque(red: Int, green: Int, blue: Int) = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
}
