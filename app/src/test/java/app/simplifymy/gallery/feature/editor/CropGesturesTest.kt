package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class CropGesturesTest {

    private val bounds = Size(1000f, 2000f)
    private val box = Rect(100f, 200f, 900f, 1800f)
    private val reach = 40f
    private val minimum = 50f

    @Test
    fun cornersStillWinNearACorner() {
        assertEquals(CropGrip.TopLeft, gripAt(Offset(110f, 210f), box, reach))
        assertEquals(CropGrip.BottomRight, gripAt(Offset(890f, 1790f), box, reach))
    }

    @Test
    fun anywhereAlongASideGrabsThatSide() {
        assertEquals(CropGrip.Top, gripAt(Offset(300f, 190f), box, reach))
        assertEquals(CropGrip.Bottom, gripAt(Offset(700f, 1810f), box, reach))
        assertEquals(CropGrip.Left, gripAt(Offset(110f, 1000f), box, reach))
        assertEquals(CropGrip.Right, gripAt(Offset(880f, 600f), box, reach))
    }

    @Test
    fun theMiddleStillMovesAndFarAwayIgnores() {
        assertEquals(CropGrip.Move, gripAt(Offset(500f, 1000f), box, reach))
        assertEquals(CropGrip.None, gripAt(Offset(500f, 100f), box, reach))
    }

    @Test
    fun aSideOnlyMovesItsOwnEdgeEvenWhenTheFingerDrifts() {
        assertEquals(Rect(100f, 350f, 900f, 1800f), box.dragged(CropGrip.Top, Offset(37f, 150f), null, bounds, minimum))
        assertEquals(Rect(100f, 200f, 760f, 1800f), box.dragged(CropGrip.Right, Offset(-140f, -60f), null, bounds, minimum))
    }

    @Test
    fun aSideStopsAtTheImageAndAtTheMinimum() {
        assertEquals(0f, box.dragged(CropGrip.Top, Offset(0f, -500f), null, bounds, minimum).top)
        assertEquals(minimum, box.dragged(CropGrip.Left, Offset(2000f, 0f), null, bounds, minimum).width)
    }

    @Test
    fun aLockedRatioScalesTheOtherAxisAroundItsCentre() {
        val square = Rect(300f, 500f, 700f, 900f)
        val pulled = square.dragged(CropGrip.Bottom, Offset(0f, 100f), 1f, bounds, minimum)
        assertEquals(Rect(250f, 500f, 750f, 1000f), pulled)
    }

    @Test
    fun aLockedRatioNeverGrowsPastTheImage() {
        val square = Rect(300f, 500f, 700f, 900f)
        val pulled = square.dragged(CropGrip.Bottom, Offset(0f, 900f), 1f, bounds, minimum)
        assertEquals(1000f, pulled.width)
        assertEquals(1000f, pulled.height)
        assertEquals(500f, pulled.top)
    }
}
