package app.simplifymy.gallery.core.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPositionsTest {

    @Test
    fun resumesLongVideosStoppedInTheMiddle() {
        assertTrue(isResumable(position = 90_000, duration = 600_000))
    }

    @Test
    fun ignoresShortVideos() {
        assertFalse(isResumable(position = 20_000, duration = 59_000))
    }

    @Test
    fun ignoresTheFirstAndLastSeconds() {
        assertFalse(isResumable(position = 3_000, duration = 600_000))
        assertFalse(isResumable(position = 597_000, duration = 600_000))
    }
}
