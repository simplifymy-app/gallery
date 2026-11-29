package app.simplifymy.gallery.core.model

import app.simplifymy.gallery.core.settings.GallerySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderViewTest {

    private val defaults = GallerySettings(sorting = Sorting(SortKey.DateTaken, descending = true), mediaColumns = 3)

    @Test
    fun emptyViewKeepsDefaults() {
        assertEquals(defaults, defaults.with(FolderView()))
        assertFalse(FolderView().custom)
    }

    @Test
    fun folderValuesOverrideDefaults() {
        val view = FolderView(Sorting(SortKey.Name, descending = false), columns = 5)
        val applied = defaults.with(view)
        assertEquals(Sorting(SortKey.Name, descending = false), applied.sorting)
        assertEquals(5, applied.mediaColumns)
        assertTrue(view.custom)
    }

    @Test
    fun columnsAloneKeepDefaultSorting() {
        val applied = defaults.with(FolderView(columns = 2))
        assertEquals(defaults.sorting, applied.sorting)
        assertEquals(2, applied.mediaColumns)
    }

    @Test
    fun groupingAloneOverridesOnlyGrouping() {
        val view = FolderView(grouping = Grouping.Month)
        val applied = defaults.with(view)
        assertEquals(Grouping.Month, applied.grouping)
        assertEquals(defaults.sorting, applied.sorting)
        assertEquals(defaults.mediaColumns, applied.mediaColumns)
        assertTrue(view.custom)
    }
}
