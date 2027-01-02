package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.vault.LockType
import app.simplifymy.gallery.core.vault.VaultLock
import app.simplifymy.gallery.core.vault.Verdict
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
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

private const val TIMEOUT = 20_000L
private const val PHOTO = "e2e_vault.png"
private const val VAULT_FOLDER = "E2E Hidden"
private const val PIN = "2468"

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class VaultE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val compose = createEmptyComposeRule()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO))
        .around(HiltAndroidRule(this))
        .around(compose)

    @Before
    fun seed() {
        AppState.reset(context)
        runBlocking {
            SettingsRepository(context).setStartFolder(null)
            SettingsRepository(context).setFolderLayout(FolderLayout.Grid)
        }
        MediaSeed.clear(context)
        MediaSeed.insert(context, listOf(PHOTO))
    }

    @After
    fun clear() {
        runBlocking { SettingsRepository(context).setFolderLayout(FolderLayout.Grid) }
        MediaSeed.clear(context)
        AppState.reset(context)
    }

    @Test
    fun anEncryptedPhotoLeavesTheGalleryAndComesBackTheSame() = movesAndRestores(R.string.encrypt_yes, encrypted = true)

    @Test
    fun aPhotoCanBeMovedWithoutEncryption() = movesAndRestores(R.string.encrypt_no, encrypted = false)

    @Test
    fun fiveWrongPinsPauseTheLockEvenAfterARestart() {
        runBlocking {
            val lock = VaultLock(context)
            lock.set(LockType.Pin, PIN)
            lock.lock()
            repeat(5) { assertEquals(Verdict.Wrong, lock.verify("1111")) }
            assertEquals(Verdict.TooSoon, lock.verify(PIN))
            assertEquals(Verdict.TooSoon, VaultLock(context).verify(PIN))
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitDescription(str(R.string.action_more))
            compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
            awaitText(str(R.string.vault_title))
            compose.onNodeWithText(str(R.string.vault_title)).performClick()
            val paused = context.getString(R.string.lock_paused, "")
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(paused, substring = true).fetchSemanticsNodes().isNotEmpty() }
            assertTrue(compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
            compose.waitUntil(40_000L) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).performTextInput(PIN)
            compose.onNodeWithText(str(R.string.action_unlock)).performClick()
            awaitText(str(R.string.vault_empty))
        }
        assertEquals(0L, VaultLock(context).pauseLeft())
    }

    private fun movesAndRestores(answer: Int, encrypted: Boolean) {
        val original = MediaSeed.bytesOf(context, PHOTO)
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performClick()
            awaitDescription(PHOTO)
            compose.onNodeWithContentDescription(PHOTO).performClick()
            awaitText(PHOTO)

            compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
            awaitText(str(R.string.action_private))
            compose.onNodeWithText(str(R.string.action_private)).performClick()

            awaitText(str(R.string.lock_choose))
            compose.onNode(hasSetTextAction()).performTextInput(PIN)
            compose.onNodeWithText(str(R.string.action_next)).performClick()
            awaitText(str(R.string.lock_confirm))
            compose.onNode(hasSetTextAction()).performTextInput(PIN)
            compose.onNodeWithText(str(R.string.action_save)).performClick()
            awaitText(str(R.string.encrypt_title))
            compose.onNodeWithText(str(answer)).performClick()

            awaitText(str(R.string.vault_new_folder))
            compose.onNodeWithText(str(R.string.vault_new_folder)).performClick()
            compose.waitUntil(TIMEOUT) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).performTextReplacement(VAULT_FOLDER)
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, PHOTO) == null }
        }
        val kept = File(context.noBackupFilesDir, "vault").listFiles().orEmpty().single()
        assertEquals(encrypted, !kept.readBytes().contentEquals(original))

        ActivityScenario.launch(MainActivity::class.java).use {
            awaitDescription(str(R.string.action_more))
            compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
            awaitText(str(R.string.vault_title))
            compose.onNodeWithText(str(R.string.vault_title)).performClick()

            awaitText(str(R.string.action_unlock))
            compose.onNode(hasSetTextAction()).performTextInput(PIN)
            compose.onNodeWithText(str(R.string.action_unlock)).performClick()

            awaitText(VAULT_FOLDER)
            awaitText(context.resources.getQuantityString(R.plurals.copy_missing, 1, 1))
            val screen = context.resources.displayMetrics.widthPixels
            assertTrue(folderWidth() < screen / 2)
            runBlocking { SettingsRepository(context).setFolderLayout(FolderLayout.List) }
            compose.waitUntil(TIMEOUT) { folderWidth() == screen }
            compose.onNodeWithText(VAULT_FOLDER).performClick()
            awaitDescription(PHOTO)
            compose.onNodeWithContentDescription(PHOTO).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_restore)).performClick()
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, PHOTO) == "Pictures/${MediaSeed.FOLDER}/" }
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(PHOTO).fetchSemanticsNodes().isEmpty() }
        }
        assertArrayEquals(original, MediaSeed.bytesOf(context, PHOTO))
    }

    private fun folderWidth(): Int =
        compose.onAllNodesWithText(VAULT_FOLDER).fetchSemanticsNodes().firstOrNull()?.size?.width ?: 0

    private fun str(id: Int) = context.getString(id)

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitDescription(description: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
}
