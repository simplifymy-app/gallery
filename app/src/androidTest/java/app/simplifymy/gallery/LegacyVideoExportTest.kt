package app.simplifymy.gallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.simplifymy.gallery.core.codec.FfmpegFrames
import app.simplifymy.gallery.feature.editor.FrameSize
import app.simplifymy.gallery.feature.editor.SaveOptions
import app.simplifymy.gallery.feature.editor.VideoEdits
import app.simplifymy.gallery.feature.editor.VideoSource
import app.simplifymy.gallery.feature.editor.exportVideo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import java.nio.ByteOrder

private const val EXPORT_TIMEOUT_MS = 30_000L
private const val TONE_HZ = 440.0
private const val TOLERANCE_MS = 200.0

@RunWith(Parameterized::class)
class LegacyVideoExportTest(private val asset: String, private val durationMs: Long, private val hasSound: Boolean) {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clip = File(context.cacheDir, asset)
    private val exported = File(context.cacheDir, "$asset.mp4")

    @Before
    fun unpack() {
        InstrumentationRegistry.getInstrumentation().context.assets.open(asset).use { source -> clip.outputStream().use(source::copyTo) }
    }

    @After
    fun remove() {
        clip.delete()
        exported.delete()
    }

    @Test
    fun theEditorKnowsItsLengthAndSize() {
        val outline = checkNotNull(FfmpegFrames.describe(context, Uri.fromFile(clip)))
        assertEquals(durationMs.toDouble(), outline.durationMs.toDouble(), TOLERANCE_MS)
        assertEquals(160 to 120, outline.width to outline.height)
    }

    @Test
    fun theWholeVideoIsSaved() {
        export(VideoEdits(endMs = durationMs))
        read { retriever ->
            assertEquals(durationMs.toDouble(), retriever.durationMs(), TOLERANCE_MS)
            assertBlue(retriever.frameAt(durationMs / 4))
            assertRed(retriever.frameAt(durationMs * 3 / 4))
            assertWhiteCorner(retriever.frameAt(durationMs * 3 / 4), x = 10, y = 10)
            assertEquals(if (hasSound) "yes" else null, retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
        }
        if (hasSound) assertEquals("The tone changed its pitch", TONE_HZ, toneOf(exported), 10.0)
    }

    @Test
    fun aTrimmedAndTurnedVideoIsSavedThatWay() {
        export(VideoEdits(startMs = durationMs * 5 / 8, endMs = durationMs, turns = 1))
        read { retriever ->
            assertEquals(durationMs * 3 / 8.0, retriever.durationMs(), TOLERANCE_MS)
            val frame = retriever.frameAt(100)
            assertRed(frame)
            assertEquals(120 to 160, frame.width to frame.height)
            assertWhiteCorner(frame, x = 110, y = 10)
        }
    }

    private fun export(edits: VideoEdits) = runBlocking {
        withTimeout(EXPORT_TIMEOUT_MS) {
            exportVideo(context, VideoSource(Uri.fromFile(clip), durationMs, FrameSize(160, 120)), edits, SaveOptions(), exported) {}
        }
    }

    private fun read(check: (MediaMetadataRetriever) -> Unit) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(exported.path)
            check(retriever)
        } finally {
            retriever.release()
        }
    }

    private fun toneOf(file: File): Double {
        val extractor = MediaExtractor().apply { setDataSource(file.path) }
        val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
        val format = extractor.getTrackFormat(track)
        extractor.selectTrack(track)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        val samples = ArrayList<Short>()
        val info = MediaCodec.BufferInfo()
        var ended = false
        while (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM == 0) {
            val input = if (ended) -1 else codec.dequeueInputBuffer(10_000)
            if (input >= 0) {
                val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                ended = size < 0
                codec.queueInputBuffer(input, 0, size.coerceAtLeast(0), extractor.sampleTime.coerceAtLeast(0), if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                extractor.advance()
            }
            val output = codec.dequeueOutputBuffer(info, 10_000)
            if (output >= 0) {
                val pcm = codec.getOutputBuffer(output)!!.order(ByteOrder.nativeOrder()).asShortBuffer()
                while (pcm.hasRemaining()) samples += pcm.get()
                codec.releaseOutputBuffer(output, false)
            }
        }
        codec.release()
        extractor.release()
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE) * format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val second = samples.subList(rate, rate * 2)
        return second.zipWithNext().count { (before, after) -> before < 0 && after >= 0 }.toDouble()
    }

    private fun MediaMetadataRetriever.durationMs() = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toDouble()

    private fun MediaMetadataRetriever.frameAt(ms: Long): Bitmap =
        checkNotNull(getFrameAtTime(ms * 1_000, MediaMetadataRetriever.OPTION_CLOSEST))

    private fun assertBlue(frame: Bitmap) = frame.middle().let {
        assertTrue("Expected blue, got ${Integer.toHexString(it)}", Color.blue(it) > 180 && Color.red(it) < 80)
    }

    private fun assertRed(frame: Bitmap) = frame.middle().let {
        assertTrue("Expected red, got ${Integer.toHexString(it)}", Color.red(it) > 180 && Color.blue(it) < 80)
    }

    private fun assertWhiteCorner(frame: Bitmap, x: Int, y: Int) = frame.getPixel(x, y).let {
        assertTrue("Expected white, got ${Integer.toHexString(it)}", Color.red(it) > 180 && Color.green(it) > 180 && Color.blue(it) > 180)
    }

    private fun Bitmap.middle() = getPixel(width / 2, height / 2)

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun clips(): List<Array<Any>> = listOf(
            arrayOf("e2e_div3.avi", 2_000L, false),
            arrayOf("e2e_mpeg1.mpg", 4_000L, true),
            arrayOf("e2e_mpeg2.mpg", 4_000L, true),
            arrayOf("e2e_mpeg2.ts", 4_000L, true),
        )
    }
}
