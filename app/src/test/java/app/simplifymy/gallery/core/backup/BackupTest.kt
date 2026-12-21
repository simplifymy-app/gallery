package app.simplifymy.gallery.core.backup

import app.simplifymy.gallery.core.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {

    private val backup = Backup(
        app = BACKUP_APP,
        format = BACKUP_FORMAT,
        settings = SettingsSnapshot(
            strings = mapOf("theme_mode" to "Dark"),
            ints = mapOf("accent_argb" to -16776961),
            longs = mapOf("start_folder" to -1739773001L),
            floats = mapOf("viewer_scrim" to 0.4f),
            booleans = mapOf("fast_scroll" to false),
        ),
        favorites = listOf("DCIM/Camera/IMG_0001.jpg"),
        ignoredFolders = listOf(IgnoredFolder(42L, "Screenshots")),
        ignoredRoots = listOf("Pictures/Root/"),
        pinnedFolders = listOf(7L),
        folderViews = listOf(FolderViewBackup(7L, sortKey = "Name", columns = 4)),
        folderOrder = listOf(7L, 3L),
    )

    @Test
    fun survivesARoundTrip() {
        assertEquals(backup, decodeBackup(encodeBackup(backup)))
    }

    @Test
    fun rejectsFilesFromOtherApps() {
        assertNull(decodeBackup(encodeBackup(backup.copy(app = "com.example"))))
        assertNull(decodeBackup("""{"theme":"dark"}"""))
        assertNull(decodeBackup("not json"))
    }

    @Test
    fun rejectsANewerFormat() {
        assertNull(decodeBackup(encodeBackup(backup.copy(format = BACKUP_FORMAT + 1))))
    }

    @Test
    fun acceptsMissingSectionsAndUnknownKeys() {
        val decoded = decodeBackup("""{"app":"$BACKUP_APP","format":1,"favorites":["a.jpg"],"later":true}""")
        assertEquals(listOf("a.jpg"), decoded?.favorites)
        assertEquals(SettingsSnapshot(), decoded?.settings)
    }
}
