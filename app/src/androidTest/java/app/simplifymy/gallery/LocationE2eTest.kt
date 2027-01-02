package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.media.MetadataEdit
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.vault.LockType
import app.simplifymy.gallery.core.vault.VaultLock
import app.simplifymy.gallery.core.vault.VaultStore
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import javax.inject.Inject

private const val TIMEOUT = 20_000L
private const val PHOTO = "e2e_located.jpg"
private const val SHARED = "/storage/emulated/0"
private const val PHOTO_PATH = "$SHARED/Pictures/${MediaSeed.FOLDER}/$PHOTO"
private const val TAKEN = "2024:03:01 10:00:00"
private val KYIV = doubleArrayOf(50.45, 30.52)

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LocationE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hilt = HiltAndroidRule(this)
    private val compose = createEmptyComposeRule()

    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var repository: MediaRepository
    @Inject lateinit var writer: MediaWriter
    @Inject lateinit var vault: VaultStore
    @Inject lateinit var lock: VaultLock

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO))
        .around(hilt)
        .around(compose)

    @Before
    fun seed() {
        AppState.reset(context)
        hilt.inject()
        runBlocking { settings.setStartFolder(null) }
        removeFiles()
        seedPhotoOwnedByAnotherApp()
    }

    @After
    fun clear() {
        removeFiles()
        AppState.reset(context)
    }

    @Test
    fun editingTheAuthorKeepsTheLocation() {
        val photo = scannedPhoto()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            awaitText(MediaSeed.FOLDER)
            val request = writer.writeRequest(listOf(photo))
            scenario.onActivity { it.startIntentSenderForResult(request, 1, null, 0, 0, 0) }
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { runBlocking { writer.writeMetadata(photo, MetadataEdit(author = "E2E")) } }
        }
        val saved = exifOf(PHOTO_PATH)
        assertEquals("E2E", saved.getAttribute(ExifInterface.TAG_ARTIST))
        assertLocated(saved)
    }

    @Test
    fun aCopyKeepsTheLocation() {
        val target = "${MediaSeed.FOLDER}Located"
        ActivityScenario.launch(MainActivity::class.java).use {
            openPhotoMenu(R.string.action_copy_to)
            nameNewFolder(R.string.files_new_folder, target)
            compose.waitUntil(TIMEOUT) { MediaSeed.foldersOf(context, PHOTO).any { it == "Pictures/$target/" } }
        }
        assertLocated(exifOf("$SHARED/Pictures/$target/$PHOTO"))
    }

    @Test
    fun aPhotoRestoredFromPrivateKeepsTheLocation() {
        runBlocking {
            lock.set(LockType.Pin, "2468")
            lock.setEncrypts(false)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            openPhotoMenu(R.string.action_private)
            nameNewFolder(R.string.vault_new_folder, "E2E Located")
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, PHOTO) == null }
        }
        runBlocking {
            val hidden = vault.media(vault.folders.first().single().id).first()
            assertEquals(1, vault.restore(hidden.map(Medium::id)))
        }
        assertLocated(exifOf(PHOTO_PATH))
    }

    @Test
    fun anEditedCopyKeepsTheDateTaken() {
        val edited = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        runBlocking { writer.saveCopy(scannedPhoto(), edited) }
        val name = shell("ls $SHARED/Pictures/${MediaSeed.FOLDER}").decodeToString().lines().single { "_edited_" in it }
        val saved = exifOf("$SHARED/Pictures/${MediaSeed.FOLDER}/$name")
        assertEquals(TAKEN, saved.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL))
        assertEquals("E2E Camera", saved.getAttribute(ExifInterface.TAG_MODEL))
        assertEquals(32, saved.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0))
    }

    private fun seedPhotoOwnedByAnotherApp() {
        val draft = File(context.getExternalFilesDir(null), PHOTO)
        draft.outputStream().use { Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(draft).run {
            setLatLong(KYIV[0], KYIV[1])
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, TAKEN)
            setAttribute(ExifInterface.TAG_MODEL, "E2E Camera")
            saveAttributes()
        }
        shell("mkdir -p ${File(PHOTO_PATH).parent}")
        shell("cp ${draft.path} $PHOTO_PATH")
        shell("content call --method scan_file --uri content://media --arg $PHOTO_PATH")
        draft.delete()
    }

    private fun removeFiles() {
        MediaSeed.clear(context)
        listOf(MediaSeed.FOLDER, "${MediaSeed.FOLDER}Located").forEach { folder ->
            shell("rm -rf $SHARED/Pictures/$folder")
            shell("content call --method scan_file --uri content://media --arg $SHARED/Pictures/$folder/$PHOTO")
        }
    }

    private fun scannedPhoto(): Medium = runBlocking {
        repository.sync()
        val id = checkNotNull(MediaSeed.uriOf(context, PHOTO)?.lastPathSegment).toLong()
        checkNotNull(repository.medium(id))
    }

    private fun openPhotoMenu(action: Int) {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(PHOTO).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(PHOTO).performClick()
        awaitText(PHOTO)
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(action))
        compose.onNodeWithText(str(action)).performClick()
    }

    private fun nameNewFolder(entry: Int, name: String) {
        awaitText(str(entry))
        compose.onNodeWithText(str(entry)).performClick()
        compose.waitUntil(TIMEOUT) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextReplacement(name)
        compose.onNodeWithText(str(R.string.action_done)).performClick()
    }

    private fun assertLocated(exif: ExifInterface) {
        assertTrue("The location is gone", exif.latLong != null)
        assertArrayEquals(KYIV, exif.latLong, 0.0001)
    }

    private fun exifOf(path: String) = ExifInterface(shell("cat $path").inputStream())

    private fun shell(command: String): ByteArray =
        ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ).use { it.readBytes() }

    private fun str(id: Int) = context.getString(id)

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
}
