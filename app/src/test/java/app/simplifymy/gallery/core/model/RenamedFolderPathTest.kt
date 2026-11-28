package app.simplifymy.gallery.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RenamedFolderPathTest {

    @Test
    fun replacesOnlyTheLastSegment() {
        assertEquals("DCIM/Trips/", renamedFolderPath("DCIM/Camera/", "Trips"))
        assertEquals("Pictures/Family/2024/", renamedFolderPath("Pictures/Family/Old/", " 2024 "))
    }

    @Test
    fun refusesTopLevelFolders() {
        assertNull(renamedFolderPath("Pictures/", "Other"))
    }
}
