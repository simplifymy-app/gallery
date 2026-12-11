package app.simplifymy.gallery.feature.files

import app.simplifymy.gallery.core.model.MediaType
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
}
