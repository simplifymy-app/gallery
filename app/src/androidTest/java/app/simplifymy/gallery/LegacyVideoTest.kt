package app.simplifymy.gallery

import android.content.Context
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.net.Uri
import android.util.Size
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.simplifymy.gallery.core.codec.FfmpegFrames
import app.simplifymy.gallery.core.codec.GalleryExtractorsFactory
import app.simplifymy.gallery.core.codec.GalleryRenderersFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val TIMEOUT_SECONDS = 20L
private const val DURATION_TOLERANCE_MS = 150.0
private val FRAME = Size(160, 120)

@RunWith(Parameterized::class)
class LegacyVideoTest(private val asset: String, private val durationMs: Long, private val hasSound: Boolean) {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clip = File(context.cacheDir, asset)
    private val texture = SurfaceTexture(false).apply { setDefaultBufferSize(FRAME.width, FRAME.height) }

    @Before
    fun unpack() {
        instrumentation.context.assets.open(asset).use { source -> clip.outputStream().use(source::copyTo) }
    }

    @After
    fun remove() {
        clip.delete()
        texture.release()
    }

    @Test
    fun theThumbnailShowsThePicture() {
        val frame = FfmpegFrames.frame(context, Uri.fromFile(clip), FRAME)
        assertNotNull(frame)
        val pixel = frame!!.getPixel(frame.width / 2, frame.height / 2)
        assertTrue("Expected blue, got ${Integer.toHexString(pixel)}", Color.blue(pixel) > 200 && Color.red(pixel) < 60)
    }

    @Test
    fun framesAreRenderedFromTheStart() = play(from = 0)

    @Test
    fun framesAreRenderedAfterASeek() = play(from = durationMs / 2)

    private fun play(from: Long) {
        val rendered = CountDownLatch(1)
        val ended = CountDownLatch(1)
        var size = VideoSize.UNKNOWN
        var error: PlaybackException? = null
        val surface = Surface(texture)
        lateinit var player: ExoPlayer
        instrumentation.runOnMainSync {
            player = ExoPlayer.Builder(
                context,
                GalleryRenderersFactory(context),
                DefaultMediaSourceFactory(context, GalleryExtractorsFactory()),
            ).build()
            player.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: VideoSize) { size = videoSize }
                override fun onRenderedFirstFrame() = rendered.countDown()
                override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) ended.countDown() }
                override fun onPlayerError(failure: PlaybackException) {
                    error = failure
                    rendered.countDown()
                    ended.countDown()
                }
            })
            player.setVideoSurface(surface)
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(clip)), from)
            player.prepare()
            player.play()
        }
        val shown = rendered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        val finished = ended.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        var duration = 0L
        var seekable = false
        var sounds = false
        instrumentation.runOnMainSync {
            duration = player.duration
            seekable = player.isCurrentMediaItemSeekable
            sounds = player.currentTracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
            player.release()
        }
        surface.release()
        assertNull(error)
        assertTrue("No frame was rendered", shown)
        assertTrue("Playback never reached the end", finished)
        assertTrue("The video can't be seeked", seekable)
        assertEquals("Sound", hasSound, sounds)
        assertEquals(FRAME, Size(size.width, size.height))
        assertEquals(durationMs.toDouble(), duration.toDouble(), DURATION_TOLERANCE_MS)
    }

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
