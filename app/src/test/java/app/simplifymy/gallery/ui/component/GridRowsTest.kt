package app.simplifymy.gallery.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GridRowsTest {

    private val header = true
    private val tile = false
    private val layout = listOf(header, tile, tile, tile, tile, header, tile, header, tile, tile)
    private val rows = GridRows(layout, columns = 3)

    @Test
    fun headersTakeAWholeRowAndTilesWrapAtTheColumnCount() {
        assertEquals(listOf(0, 1, 1, 1, 2, 3, 4, 5, 6, 6), layout.indices.map(rows::rowOf))
        assertEquals(7, rows.count)
    }

    @Test
    fun aRowMapsBackToItsFirstItem() {
        assertEquals(1, rows.firstIndexIn(1))
        assertEquals(4, rows.firstIndexIn(2))
        assertEquals(7, rows.firstIndexIn(5))
        assertEquals(9, rows.firstIndexIn(99))
    }

    @Test
    fun ungroupedTilesFillRowsEvenly() {
        val plain = GridRows(List(7) { tile }, columns = 3)
        assertEquals(3, plain.count)
        assertEquals(6, plain.firstIndexIn(2))
    }

    @Test
    fun anItemBelongsToTheNearestHeaderAboveIt() {
        val sections = listOf(0, 5, 7)
        assertEquals(0, sections.sectionContaining(3))
        assertEquals(5, sections.sectionContaining(5))
        assertEquals(7, sections.sectionContaining(9))
        assertNull(listOf(4).sectionContaining(2))
        assertNull(emptyList<Int>().sectionContaining(2))
    }
}
