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
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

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
    fun aPhotoMovedToAPrivateFolderLeavesTheGalleryAndComesBackOnRestore() {
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performClick()
            awaitDescription(PHOTO)
            compose.onNodeWithContentDescription(PHOTO).performClick()
            awaitText(PHOTO)

            compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
            awaitText(str(R.string.action_private))
            compose.onNodeWithText(str(R.string.action_private)).performClick()
            awaitText(str(R.string.vault_new_folder))
            compose.onNodeWithText(str(R.string.vault_new_folder)).performClick()
            compose.waitUntil(TIMEOUT) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(hasSetTextAction()).performTextReplacement(VAULT_FOLDER)
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, PHOTO) == null }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            awaitDescription(str(R.string.action_more))
            compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
            awaitText(str(R.string.vault_title))
            compose.onNodeWithText(str(R.string.vault_title)).performClick()

            awaitText(str(R.string.lock_choose))
            compose.onNode(hasSetTextAction()).performTextInput(PIN)
            compose.onNodeWithText(str(R.string.action_next)).performClick()
            awaitText(str(R.string.lock_confirm))
            compose.onNode(hasSetTextAction()).performTextInput(PIN)
            compose.onNodeWithText(str(R.string.action_save)).performClick()

            awaitText(VAULT_FOLDER)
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
    }

    private fun folderWidth(): Int =
        compose.onAllNodesWithText(VAULT_FOLDER).fetchSemanticsNodes().firstOrNull()?.size?.width ?: 0

    private fun str(id: Int) = context.getString(id)

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitDescription(description: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
}
