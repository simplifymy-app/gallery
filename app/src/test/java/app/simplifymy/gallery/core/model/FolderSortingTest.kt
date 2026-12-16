package app.simplifymy.gallery.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderSortingTest {

    private fun folder(id: Long, name: String, taken: Long = 0, size: Long = 0, path: String = "") =
        Folder(id, name, itemCount = 1, size = size, dateTaken = taken, dateModified = 0, coverId = id, coverType = 0, path = path)

    private val alpha = folder(1, "Alpha", taken = 30, size = 5, path = "Pictures/Zoo/")
    private val bravo = folder(2, "bravo", taken = 10, size = 50, path = "DCIM/Bravo/")
    private val charlie = folder(3, "Charlie", taken = 20, size = 1, path = "Movies/")
    private val folders = listOf(alpha, bravo, charlie)

    private fun ids(sorting: FolderSorting, order: List<Long> = emptyList()) =
        folders.sortedBy(sorting, order).map(Folder::bucketId)

    @Test
    fun sortsByNameIgnoringCase() {
        assertEquals(listOf(1L, 2L, 3L), ids(FolderSorting(FolderSortKey.Name, descending = false)))
        assertEquals(listOf(3L, 2L, 1L), ids(FolderSorting(FolderSortKey.Name, descending = true)))
    }

    @Test
    fun sortsByDateTakenAndSize() {
        assertEquals(listOf(1L, 3L, 2L), ids(FolderSorting(FolderSortKey.DateTaken, descending = true)))
        assertEquals(listOf(3L, 1L, 2L), ids(FolderSorting(FolderSortKey.Size, descending = false)))
    }

    @Test
    fun sortsByPath() {
        assertEquals(listOf(2L, 3L, 1L), ids(FolderSorting(FolderSortKey.Path, descending = false)))
    }

    @Test
    fun customOrderPutsUnplacedFoldersLastNewestFirst() {
        assertEquals(listOf(2L, 1L, 3L), ids(FolderSorting(FolderSortKey.Custom), order = listOf(2L)))
    }

    @Test
    fun customOrderIgnoresDirection() {
        val order = listOf(3L, 1L, 2L)
        assertEquals(order, ids(FolderSorting(FolderSortKey.Custom, descending = true), order))
        assertEquals(order, ids(FolderSorting(FolderSortKey.Custom, descending = false), order))
    }

    @Test
    fun globalSortingCarriesOverWhenItHasAFolderEquivalent() {
        assertEquals(FolderSorting(FolderSortKey.Name, false), Sorting(SortKey.Name, false).asFolderSorting())
        assertEquals(FolderSorting(FolderSortKey.DateTaken, true), Sorting(SortKey.Type, true).asFolderSorting())
    }

    @Test
    fun arrangingShownFoldersKeepsHiddenOnesInTheirSlots() {
        assertEquals(listOf(3L, 9L, 1L, 2L), mergedOrder(stored = listOf(1L, 9L, 2L, 3L), shown = listOf(3L, 1L, 2L)))
    }

    @Test
    fun arrangingAddsFoldersThatWereNotStoredYet() {
        assertEquals(listOf(4L, 1L, 2L), mergedOrder(stored = listOf(1L, 2L), shown = listOf(4L, 1L, 2L)))
        assertEquals(listOf(2L, 1L), mergedOrder(stored = emptyList(), shown = listOf(2L, 1L)))
    }
}
