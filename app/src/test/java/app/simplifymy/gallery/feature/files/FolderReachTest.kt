package app.simplifymy.gallery.feature.files

import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.PRIMARY_VOLUME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderReachTest {

    private val image = listOf(MediaType.Image)
    private val video = listOf(MediaType.Video)

    @Test
    fun mediaFoldersAreWrittenDirectly() {
        assertEquals(FolderReach.MediaStore, reachOf("DCIM/Camera/", image))
        assertEquals(FolderReach.MediaStore, reachOf("Pictures/Family/", image))
        assertEquals(FolderReach.MediaStore, reachOf("Movies/Clips/", video))
    }

    @Test
    fun otherFoldersNeedTheUserToGrantAccess() {
        assertEquals(FolderReach.UserGrant, reachOf("Pinterest/", image))
        assertEquals(FolderReach.UserGrant, reachOf("Download/Pinterest/", image))
        assertEquals(FolderReach.UserGrant, reachOf("Movies/Clips/", image + video))
    }

    @Test
    fun foldersAndroidRefusesToShareAreLeftOut() {
        assertNull(reachOf("/", image))
        assertNull(reachOf("Download/", image))
        assertNull(reachOf("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/", image))
    }

    @Test
    fun searchLooksAtNameAndPath() {
        val destination = Destination(folder(2, "Pictures/Trips/", PRIMARY_VOLUME), needsAccess = false)
        assertEquals(listOf(true, true, false), listOf(" trip", "PICTURES", "camera").map(destination::matches))
    }

    private fun folder(id: Long, path: String, volume: String) =
        Folder(id, path.trimEnd('/').substringAfterLast('/'), 1, 0, 0, 0, 1, 0, path = path, volume = volume)
}
