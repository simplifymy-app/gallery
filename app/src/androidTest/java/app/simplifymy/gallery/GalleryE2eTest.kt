package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.util.Locale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.pinch
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import app.simplifymy.gallery.R
import app.simplifymy.gallery.feature.editor.EDITOR_PREVIEW
import app.simplifymy.gallery.ui.component.PULL_INDICATOR
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSorting
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.Language
import app.simplifymy.gallery.core.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.UiDevice
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

private const val TIMEOUT = 20_000L
private val SEEDED = listOf("e2e_one.png", "e2e_two.png", "e2e_three.png")

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class GalleryE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hilt = HiltAndroidRule(this)
    private val compose = createAndroidComposeRule<MainActivity>()

    private val media = object : ExternalResource() {
        override fun before() {
            AppState.reset(context)
            runBlocking {
                SettingsRepository(context).setLanguage(Language.System)
                SettingsRepository(context).setFolderSorting(FolderSorting())
                resetFolderLayout()
            }
            MediaSeed.clear(context)
            MediaSeed.insert(context, SEEDED)
        }

        override fun after() = MediaSeed.clear(context)
    }

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(
            GrantPermissionRule.grant(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
            )
        )
        .around(media)
        .around(hilt)
        .around(compose)

    @After
    fun leaveSettingsAtDefaults() {
        runBlocking { resetFolderLayout() }
        MediaSeed.clear(context)
    }

    private suspend fun resetFolderLayout() {
        val defaults = GallerySettings()
        SettingsRepository(context).setFolderLayout(defaults.folderLayout)
        SettingsRepository(context).setFolderColumns(FolderLayout.Grid, defaults.folderColumns)
        SettingsRepository(context).setFolderColumns(FolderLayout.List, defaults.folderListColumns)
    }

    @Test
    fun seededFolderAppearsOnTheFoldersScreen() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(str(R.string.app_name)).assertIsDisplayed()
        compose.onNodeWithText(MediaSeed.FOLDER).assertIsDisplayed()
    }

    @Test
    fun openingAFolderShowsEveryItemInIt() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitText("${SEEDED.size} items", substring = true)
        compose.onAllNodesWithText("${SEEDED.size} items", substring = true)
            .onFirst()
            .assertIsDisplayed()
    }

    @Test
    fun longPressOnAFolderStartsSelection() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
        awaitText(str(R.string.selection_count, 1))
        compose.onNodeWithText(str(R.string.selection_hint_long_press)).assertIsDisplayed()
    }

    @Test
    fun aSelectedFolderCanBeIgnoredThenRestored() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
        awaitText(str(R.string.selection_count, 1))
        compose.onNodeWithContentDescription(str(R.string.action_ignore)).performClick()
        awaitGone(MediaSeed.FOLDER)

        openSettings()
        openLibrarySettings()
        tapInSettings(str(R.string.setting_ignored))
        awaitText(str(R.string.ignored_hint, 1))
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        compose.onNodeWithText(str(R.string.action_save)).performClick()
        awaitText(str(R.string.ignored_hint, 0))
    }

    @Test
    fun newSubfoldersOfAnIgnoredFolderStayHidden() {
        ignoreFolderWithTwoSubfolders()

        MediaSeed.insert(context, listOf("e2e_third.png"), folder = "Pictures/${MediaSeed.FOLDER}/SubThree")
        syncUntilShown("${MediaSeed.FOLDER}Zed")
        compose.onNodeWithText("SubThree").assertDoesNotExist()
    }

    @Test
    fun renamedSubfoldersOfAnIgnoredFolderStayHidden() {
        ignoreFolderWithTwoSubfolders()

        MediaSeed.moveTo(context, "e2e_second.png", "Pictures/${MediaSeed.FOLDER}/SubFour")
        assertEquals("Pictures/${MediaSeed.FOLDER}/SubFour/", MediaSeed.folderOf(context, "e2e_second.png"))
        syncUntilShown("${MediaSeed.FOLDER}Zed")
        compose.onNodeWithText("SubFour").assertDoesNotExist()
    }

    private fun ignoreFolderWithTwoSubfolders() {
        MediaSeed.insert(context, listOf("e2e_first.png"), folder = "Pictures/${MediaSeed.FOLDER}/SubOne")
        MediaSeed.insert(context, listOf("e2e_second.png"), folder = "Pictures/${MediaSeed.FOLDER}/SubTwo")
        awaitText("SubOne")
        awaitText("SubTwo")
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.setting_ignored))
        compose.onNodeWithText(str(R.string.setting_ignored)).performClick()
        awaitText(str(R.string.ignored_hint, 0))
        awaitText("Pictures/${MediaSeed.FOLDER}/")
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitText(str(R.string.ignored_hint, 3))
        compose.onNodeWithText(str(R.string.action_save)).performClick()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        awaitText(str(R.string.app_name))
        awaitGone("SubTwo")
    }

    private fun syncUntilShown(folder: String) {
        MediaSeed.insert(context, listOf("e2e_zed.png"), folder = "Pictures/$folder")
        awaitText(folder)
    }

    @Test
    fun aTrashedItemIsListedInTrashAndCanBeSelected() {
        MediaSeed.trash(context, SEEDED.first())
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.trash_title))
        compose.onNodeWithText(str(R.string.trash_title)).performClick()
        awaitDescription(SEEDED.first())
        compose.onNodeWithContentDescription(SEEDED.first()).performClick()
        awaitText(str(R.string.selection_count, 1))
        compose.onNodeWithContentDescription(str(R.string.action_restore)).assertIsDisplayed()
        compose.onNodeWithContentDescription(str(R.string.action_delete_forever)).assertIsDisplayed()
    }

    @Test
    fun aSelectedFolderCanBePinned() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
        awaitText(str(R.string.selection_count, 1))
        compose.onNodeWithContentDescription(str(R.string.action_pin)).performClick()
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithContentDescription(str(R.string.pinned)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun aFolderCanBePinnedAndUnpinnedFromItsMenu() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitDescription(SEEDED.first())
        tapInMenu(R.string.menu_pin_folder)
        awaitGone(str(R.string.menu_pin_folder))
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_unpin_folder))
        pressBack()
        pressBack()
        awaitDescription(str(R.string.pinned))

        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitDescription(SEEDED.first())
        tapInMenu(R.string.menu_unpin_folder)
        awaitGone(str(R.string.menu_unpin_folder))
        pressBack()
        awaitText(str(R.string.app_name))
        awaitText(MediaSeed.FOLDER)
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithContentDescription(str(R.string.pinned)).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun sortAndLayoutSwitchesFoldersToAListAndBack() {
        awaitText(MediaSeed.FOLDER)
        assertTrue(folderWidth() < rootWidth() * 0.5f)

        tapInMenu(R.string.menu_sort_layout)
        awaitText(str(R.string.folder_layout_list))
        compose.onNodeWithText(str(R.string.folder_layout_list)).performClick()
        awaitGone("6")
        compose.onNodeWithText(str(R.string.action_done)).performClick()
        compose.waitUntil(TIMEOUT) { folderWidth() == rootWidth() }

        tapInMenu(R.string.menu_sort_layout)
        awaitText(str(R.string.section_grid))
        compose.onNodeWithText("2").performScrollTo().performClick()
        compose.waitUntil(TIMEOUT) { folderWidth() in 1..rootWidth() / 2 }
        compose.onNodeWithText(str(R.string.section_grid)).performScrollTo().performClick()
        awaitText("6")
        compose.onNodeWithText(str(R.string.action_done)).performClick()
        compose.waitUntil(TIMEOUT) { folderWidth() < rootWidth() * 0.5f }
    }

    @Test
    fun aFolderInTheListCanBeSelectedPinnedAndOpened() {
        runBlocking { SettingsRepository(context).setFolderLayout(FolderLayout.List) }
        compose.waitUntil(TIMEOUT) { folderWidth() == rootWidth() }
        compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
        awaitText(str(R.string.selection_count, 1))
        compose.onNodeWithText(MediaSeed.FOLDER).assertIsSelected()
        compose.onNodeWithContentDescription(str(R.string.action_pin)).performClick()
        awaitDescription(str(R.string.pinned))

        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        SEEDED.forEach { awaitDescription(it) }
    }

    @Test
    fun pinchingTheFolderListChangesOnlyItsOwnColumns() {
        val settings = SettingsRepository(context)
        runBlocking { settings.setFolderLayout(FolderLayout.List) }
        compose.waitUntil(TIMEOUT) { folderWidth() == rootWidth() }
        compose.onRoot().performTouchInput { pinchOneStep(closer = true) }
        compose.waitUntil(TIMEOUT) { runBlocking { settings.settings.first().folderListColumns } == 2 }
        assertEquals(GallerySettings().folderColumns, runBlocking { settings.settings.first().folderColumns })
    }

    @Test
    fun aSingleGridColumnShowsWideCovers() {
        runBlocking { SettingsRepository(context).setFolderColumns(FolderLayout.Grid, 1) }
        compose.waitUntil(TIMEOUT) { folderWidth() > rootWidth() * 0.9f }
        val card = compose.onNodeWithText(MediaSeed.FOLDER).fetchSemanticsNode().size
        assertTrue("$card", card.height in card.width / 2..card.width * 7 / 10)
    }

    @Test
    fun settingsOfferGridOptionsOnlyForTheGrid() {
        openSettings()
        openLibrarySettings()
        awaitText(str(R.string.setting_crop_covers))
        compose.onNodeWithText(str(R.string.folder_layout_list)).performClick()
        awaitGone(str(R.string.setting_crop_covers))
        compose.onNodeWithText(str(R.string.setting_columns)).assertExists()
        awaitGone(str(R.string.setting_folder_names))
        compose.onNodeWithText(str(R.string.setting_size_count)).assertExists()
        compose.onNodeWithText(str(R.string.section_grid)).performClick()
        awaitText(str(R.string.setting_crop_covers))
    }

    @Test
    fun pullingDownOnFoldersShowsTheIndicatorThenHidesIt() {
        awaitText(MediaSeed.FOLDER)
        pullDown()
        awaitIndicator()
        awaitIndicatorGone()
    }

    @Test
    fun pullingDownInsideAFolderShowsTheIndicatorThenHidesIt() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitText("${SEEDED.size} items", substring = true)
        pullDown()
        awaitIndicator()
        awaitIndicatorGone()
    }

    @Test
    fun foldersFollowTheirOwnSortOrder() {
        val second = "${MediaSeed.FOLDER}Zed"
        MediaSeed.insert(context, listOf("e2e_zed.png"), folder = "Pictures/$second")
        awaitText(second)

        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_sort_layout))
        compose.onNodeWithText(str(R.string.menu_sort_layout)).performClick()
        awaitText(str(R.string.sort_path))
        compose.onNodeWithText(str(R.string.sort_name)).performClick()
        awaitText(str(R.string.order_z_a))
        compose.onNodeWithText(str(R.string.order_a_z)).performClick()
        compose.onNodeWithText(str(R.string.action_done)).performClick()
        compose.waitUntil(TIMEOUT) { comesBefore(MediaSeed.FOLDER, second) }

        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_sort_layout))
        compose.onNodeWithText(str(R.string.menu_sort_layout)).performClick()
        awaitText(str(R.string.order_z_a))
        compose.onNodeWithText(str(R.string.order_z_a)).performClick()
        compose.onNodeWithText(str(R.string.action_done)).performClick()
        compose.waitUntil(TIMEOUT) { comesBefore(second, MediaSeed.FOLDER) }
    }

    @Test
    fun customFolderSortingOffersArranging() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_sort_layout))
        compose.onNodeWithText(str(R.string.menu_sort_layout)).performClick()
        awaitText(str(R.string.sort_custom))
        compose.onNodeWithText(str(R.string.sort_custom)).performClick()
        awaitText(str(R.string.menu_arrange_folders))
        compose.onNodeWithText(str(R.string.menu_arrange_folders)).performClick()
        awaitText(str(R.string.arrange_hint))
        compose.onNodeWithText(str(R.string.action_done)).performClick()
        awaitText(str(R.string.app_name))
    }

    @Test
    fun overflowMenuOffersSettings() {
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_settings))
        compose.onNodeWithText(str(R.string.menu_settings)).assertIsDisplayed()
        compose.onNodeWithText(str(R.string.setting_ignored)).assertIsDisplayed()
    }

    @Test
    fun settingsOfferGlobalSortingIncludingContentType() {
        openSettings()
        openLibrarySettings()
        compose.onNodeWithText(str(R.string.tab_photos)).performClick()
        awaitText(str(R.string.setting_group_by))
        compose.onAllNodesWithText(str(R.string.sort_date_taken)).onFirst().performScrollTo().performClick()
        awaitText(str(R.string.sort_type))
        compose.onNodeWithText(str(R.string.sort_type)).assertIsDisplayed()
    }

    @Test
    fun settingsShowALiveFolderPreview() {
        openSettings()
        openLibrarySettings()
        compose.onNodeWithText(str(R.string.preview_label)).assertIsDisplayed()
    }

    @Test
    fun searchScreenOpensFromTheToolbar() {
        compose.onNodeWithContentDescription(str(R.string.action_search)).performClick()
        awaitText(str(R.string.search_placeholder))
        compose.onNodeWithText(str(R.string.search_placeholder)).assertIsDisplayed()
    }

    @Test
    fun anAdjustedPhotoIsSavedAsACopyAfterUndoAndRedo() {
        openEditorOnFirstPhoto()
        raiseExposure()
        compose.onNodeWithContentDescription(str(R.string.action_undo)).performClick()
        compose.onNodeWithContentDescription(str(R.string.action_redo)).performClick()
        compose.onNodeWithText(str(R.string.action_save)).performClick()
        compose.waitUntil(TIMEOUT) { MediaSeed.count(context, "%_edited_%") == 1 }
    }

    @Test
    fun closingWithChangesAndDiscardingWritesNothing() {
        openEditorOnFirstPhoto()
        raiseExposure()
        compose.onNodeWithContentDescription(str(R.string.action_close)).performClick()
        awaitText(str(R.string.editor_discard_changes))
        compose.onNodeWithText(str(R.string.editor_discard_changes)).performClick()
        awaitGone(str(R.string.editor_presets))
        assertEquals(0, MediaSeed.count(context, "%_edited_%"))
    }

    @Test
    fun holdingThePreviewComparesWithTheOriginal() {
        openEditorOnFirstPhoto()
        raiseExposure()
        compose.onNodeWithTag(EDITOR_PREVIEW).performTouchInput { longClick(durationMillis = 1_500) }
        compose.onAllNodesWithText(str(R.string.editor_exposure)).onFirst().assertIsDisplayed()
    }

    @Test
    fun aPresetAndAPortraitCropAreSavedAtFourByFive() {
        openEditorOnFirstPhoto()
        compose.onNodeWithText(str(R.string.preset_golden)).performScrollTo().performClick()
        awaitDescription(str(R.string.editor_intensity))
        compose.onNodeWithText(str(R.string.editor_crop)).performClick()
        awaitText(str(R.string.crop_skew))
        compose.onNodeWithText("4:5").performClick()
        compose.onNodeWithText(str(R.string.action_save)).performClick()
        compose.waitUntil(TIMEOUT) { MediaSeed.count(context, "%_edited_%") == 1 }
        val (width, height) = MediaSeed.editedSize(context)
        assertEquals(4f / 5f, width.toFloat() / height, 0.03f)
    }

    @Test
    fun undoingTheCropStepsBackToTheOriginalFrame() {
        openEditorOnFirstPhoto()
        compose.onNodeWithText(str(R.string.editor_crop)).performClick()
        awaitText(str(R.string.crop_skew))
        compose.onNodeWithText("1:1").performClick()
        compose.onNodeWithText(str(R.string.crop_right)).performClick()
        compose.onNodeWithContentDescription(str(R.string.action_undo)).performClick()
        compose.onNodeWithContentDescription(str(R.string.action_undo)).performClick()
        compose.onNodeWithContentDescription(str(R.string.action_undo)).assertIsNotEnabled()
    }

    private fun openEditorOnFirstPhoto() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitDescription(SEEDED.first())
        compose.onNodeWithContentDescription(SEEDED.first()).performClick()
        awaitDescription(str(R.string.action_edit))
        compose.onNodeWithContentDescription(str(R.string.action_edit)).performClick()
        awaitText(str(R.string.editor_presets))
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithTag(EDITOR_PREVIEW).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun raiseExposure() {
        compose.onNodeWithText(str(R.string.editor_adjust)).performClick()
        awaitDescription(str(R.string.editor_exposure))
        compose.onAllNodesWithContentDescription(str(R.string.editor_exposure)).onFirst()
            .performTouchInput { click(percentOffset(0.8f, 0.5f)) }
        awaitText("+", substring = true)
    }

    @Test
    fun pinchingTheFoldersGridChangesFolderColumnsInSettings() {
        val settings = SettingsRepository(context)
        val before = runBlocking { settings.settings.first().folderColumns }
        runBlocking { settings.setFolderColumns(FolderLayout.Grid, 3) }
        try {
            awaitText(MediaSeed.FOLDER)
            compose.onRoot().performTouchInput { pinchOneStep(closer = true) }
            compose.waitUntil(TIMEOUT) { runBlocking { settings.settings.first().folderColumns } == 4 }
            compose.onRoot().performTouchInput { pinchOneStep(closer = false) }
            compose.waitUntil(TIMEOUT) { runBlocking { settings.settings.first().folderColumns } == 3 }
        } finally {
            runBlocking { settings.setFolderColumns(FolderLayout.Grid, before) }
        }
    }

    @Test
    fun pinchingAFolderChangesItsColumnsUntilReset() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitDescription(SEEDED.first())
        val before = thumbnailWidth()
        compose.onRoot().performTouchInput { pinchOneStep(closer = true) }
        compose.waitUntil(TIMEOUT) { thumbnailWidth() < before * 0.9f }
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_sort_layout))
        compose.onNodeWithText(str(R.string.menu_sort_layout)).performClick()
        awaitText(str(R.string.sort_reset))
        compose.onNodeWithText(str(R.string.sort_reset)).performClick()
        compose.waitUntil(TIMEOUT) { abs(thumbnailWidth() - before) < 2f }
    }

    private fun pressBack() {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).pressBack()
        compose.waitForIdle()
    }

    private fun folderWidth(): Int =
        compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().firstOrNull()?.size?.width ?: 0

    private fun rootWidth(): Int = compose.activity.window.decorView.width

    private fun tapInMenu(entry: Int) {
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(entry))
        compose.onNodeWithText(str(entry)).performClick()
    }

    private fun thumbnailWidth() =
        compose.onAllNodesWithContentDescription(SEEDED.first()).onFirst().fetchSemanticsNode().size.width.toFloat()

    private fun TouchInjectionScope.pinchOneStep(closer: Boolean) {
        val far = Offset(width * 0.35f, 0f)
        val near = Offset(width * 0.26f, 0f)
        val (from, to) = if (closer) far to near else near to far
        pinch(center - from, center - to, center + from, center + to, durationMillis = 400)
    }

    private fun awaitDescription(description: String) =
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }

    private fun openSettings() {
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.menu_settings))
        compose.onNodeWithText(str(R.string.menu_settings)).performClick()
        awaitText(str(R.string.settings_appearance))
    }

    private fun openLibrarySettings() {
        compose.onNodeWithText(str(R.string.settings_library)).performClick()
        awaitText(str(R.string.preview_label))
    }

    private fun tapInSettings(text: String) {
        awaitText(text)
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    private fun str(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun ukrainian(id: Int): String {
        val configuration = Configuration(context.resources.configuration).apply {
            setLocales(LocaleList(Locale.forLanguageTag("uk")))
        }
        return context.createConfigurationContext(configuration).getString(id)
    }

    private fun awaitText(text: String, substring: Boolean = false) =
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }

    private fun pullDown() =
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.9f, durationMillis = 600) }

    private fun awaitIndicator() =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithTag(PULL_INDICATOR).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitIndicatorGone() =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithTag(PULL_INDICATOR).fetchSemanticsNodes().isEmpty() }

    private fun comesBefore(first: String, second: String): Boolean {
        val a = compose.onAllNodesWithText(first).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: return false
        val b = compose.onAllNodesWithText(second).fetchSemanticsNodes().firstOrNull()?.boundsInRoot ?: return false
        return a.top < b.top || (a.top == b.top && a.left < b.left)
    }

    private fun awaitGone(text: String) =
        compose.waitUntil(TIMEOUT) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty()
        }
}
