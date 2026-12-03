package app.simplifymy.gallery.feature.media

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridHitTest {

    private val tile = 360
    private val gap = 30
    private val headerHeight = 80
    private val barHeight = 230
    private val tiles = (0 until 6).map { index ->
        index to IntOffset((index % 3) * (tile + gap), headerHeight + gap + (index / 3) * (tile + gap))
    }
    private val overlaid = IntOffset(gap, barHeight)

    private fun tileAt(point: Offset, contentOrigin: IntOffset) =
        tiles.firstOrNull { (_, offset) -> isUnder(point, contentOrigin, offset, IntSize(tile, tile)) }?.first

    private fun onScreen(index: Int, x: Float, y: Float, contentOrigin: IntOffset = overlaid) =
        tiles[index].second.let { Offset(contentOrigin.x + it.x + x, contentOrigin.y + it.y + y) }

    @Test
    fun everyCornerOfATileUnderAnOverlaidBarHitsThatTile() {
        listOf(2f to 2f, tile - 2f to 2f, 2f to tile - 2f, tile - 2f to tile - 2f).forEach { (x, y) ->
            assertEquals(1, tileAt(onScreen(1, x, y), overlaid))
        }
    }

    @Test
    fun ignoringTheTopPaddingHitsTheTileOneRowBelow() {
        val nearBottomOfFirst = onScreen(0, 10f, tile - 10f)
        assertEquals(3, tileAt(nearBottomOfFirst, IntOffset(gap, 0)))
        assertEquals(0, tileAt(nearBottomOfFirst, overlaid))
    }

    @Test
    fun ignoringTheStartPaddingMissesTheEndOfATile() {
        val nearEndOfFirst = onScreen(0, tile - 10f, 10f)
        assertNull(tileAt(nearEndOfFirst, IntOffset(0, barHeight)))
        assertEquals(0, tileAt(nearEndOfFirst, overlaid))
    }

    @Test
    fun theStartPaddingAndTheGapsBetweenTilesHitNothing() {
        assertNull(tileAt(Offset(gap - 1f, barHeight + headerHeight + gap + 10f), overlaid))
        assertNull(tileAt(onScreen(0, tile + 1f, 10f), overlaid))
        assertNull(tileAt(onScreen(0, 10f, tile + 1f), overlaid))
    }

    @Test
    fun withoutPaddingTheTouchMatchesTheLayout() {
        assertEquals(4, tileAt(onScreen(4, 5f, 5f, IntOffset.Zero), IntOffset.Zero))
    }
}
