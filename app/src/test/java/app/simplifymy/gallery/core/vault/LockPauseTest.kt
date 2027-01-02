package app.simplifymy.gallery.core.vault

import org.junit.Assert.assertEquals
import org.junit.Test

class LockPauseTest {

    @Test
    fun theFirstFourMistakesCostNothing() {
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L), (0..4).map(::pauseAfter))
    }

    @Test
    fun everyFurtherMistakeDoublesThePauseUpToAnHour() {
        assertEquals(listOf(30_000L, 60_000L, 120_000L), (5..7).map(::pauseAfter))
        assertEquals(3_600_000L, pauseAfter(12))
        assertEquals(3_600_000L, pauseAfter(Int.MAX_VALUE))
    }

    @Test
    fun thePauseRunsOutWithTime() {
        assertEquals(30_000L, pauseLeft(5, failedAt = 1_000, now = 1_000))
        assertEquals(10_000L, pauseLeft(5, failedAt = 1_000, now = 21_000))
        assertEquals(0L, pauseLeft(5, failedAt = 1_000, now = 900_000))
    }

    @Test
    fun aClockThatWentBackNeverStretchesThePause() {
        assertEquals(30_000L, pauseLeft(5, failedAt = 900_000, now = 1_000))
    }
}
