package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.backup.BackupRepository
import app.simplifymy.gallery.core.database.FavoriteDao
import app.simplifymy.gallery.core.database.FolderOrderDao
import app.simplifymy.gallery.core.database.PinnedFolderDao
import app.simplifymy.gallery.core.database.PinnedFolderEntity
import app.simplifymy.gallery.core.model.FolderSortKey
import app.simplifymy.gallery.core.model.FolderSorting
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.settings.SettingsRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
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
private const val FOLDER_PATH = "Pictures/${MediaSeed.FOLDER}/"
private val PHOTOS = listOf("e2e_lib_a.png", "e2e_lib_b.png", "e2e_lib_c.png")

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LibraryE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hilt = HiltAndroidRule(this)
    private val compose = createEmptyComposeRule()

    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var favorites: FavoriteDao
    @Inject lateinit var pinned: PinnedFolderDao
    @Inject lateinit var order: FolderOrderDao
    @Inject lateinit var backup: BackupRepository

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO))
        .around(hilt)
        .around(compose)

    @Before
    fun seed() {
        AppState.reset(context)
        hilt.inject()
        runBlocking {
            settings.setStartFolder(null)
            settings.setMediaFilter(MediaFilter.All)
            settings.setFolderSorting(FolderSorting())
        }
        MediaSeed.clear(context)
        MediaSeed.insert(context, PHOTOS)
    }

    @After
    fun clear() {
        MediaSeed.clear(context)
        runBlocking {
            settings.setMediaFilter(MediaFilter.All)
            settings.setFolderSorting(FolderSorting())
        }
    }

    @Test
    fun aVideoShowsInItsFolderAndUnderTheVideosFilter() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH)

        launch {
            openFolder()
            awaitDescription(clip)
            awaitDescription(PHOTOS.first())
            compose.onNodeWithContentDescription(clip).performClick()
            awaitText(clip)
        }

        runBlocking { settings.setMediaFilter(MediaFilter.Videos) }
        launch {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performClick()
            awaitDescription(clip)
            assertTrue(compose.onAllNodesWithContentDescription(PHOTOS.first()).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun swipingInTheViewerMovesToTheNextPhoto() {
        launch {
            val first = openFirstPhoto()
            compose.onRoot().performTouchInput { swipeLeft() }
            compose.waitUntil(TIMEOUT) { shownTitle() != null && shownTitle() != first }
        }
    }

    @Test
    fun deletingFromTheViewerTrashesThePhotoAndKeepsTheViewerOpen() {
        launch {
            val first = openFirstPhoto()
            compose.onNodeWithContentDescription(str(R.string.action_delete)).performClick()
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { MediaSeed.isTrashed(context, first) }
            compose.waitUntil(TIMEOUT) { shownTitle().let { it != null && it != first } }
        }
    }

    @Test
    fun aFavoriteFollowsThePhotoWhenItIsRenamed() {
        launch {
            val first = openFirstPhoto()
            compose.onNodeWithContentDescription(str(R.string.action_favorite)).performClick()
            compose.waitUntil(TIMEOUT) { favoritePaths() == listOf(FOLDER_PATH + first) }

            openViewerMenu(R.string.action_rename)
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement("e2e_lib_renamed")
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()

            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, "e2e_lib_renamed.png") == FOLDER_PATH }
            compose.waitUntil(TIMEOUT) { favoritePaths() == listOf(FOLDER_PATH + "e2e_lib_renamed.png") }
        }
    }

    @Test
    fun aFavoriteFollowsThePhotoWhenItIsMovedToAnotherFolder() {
        val target = "${MediaSeed.FOLDER}Moved"
        launch {
            val first = openFirstPhoto()
            compose.onNodeWithContentDescription(str(R.string.action_favorite)).performClick()
            compose.waitUntil(TIMEOUT) { favoritePaths() == listOf(FOLDER_PATH + first) }

            openViewerMenu(R.string.action_move_to)
            awaitText(str(R.string.files_new_folder))
            compose.onNodeWithText(str(R.string.files_new_folder)).performClick()
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement(target)
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()

            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, first) == "Pictures/$target/" }
            compose.waitUntil(TIMEOUT) { favoritePaths() == listOf("Pictures/$target/$first") }
        }
    }

    @Test
    fun copyingToANewFolderKeepsTheOriginal() {
        val target = "${MediaSeed.FOLDER}Copies"
        launch {
            val first = openFirstPhoto()
            openViewerMenu(R.string.action_copy_to)
            awaitText(str(R.string.files_new_folder))
            compose.onNodeWithText(str(R.string.files_new_folder)).performClick()
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement(target)
            compose.onNodeWithText(str(R.string.action_done)).performClick()

            compose.waitUntil(TIMEOUT) { MediaSeed.foldersOf(context, first).toSet() == setOf(FOLDER_PATH, "Pictures/$target/") }
        }
    }

    @Test
    fun aRenamedFolderStaysPinned() {
        val renamed = "${MediaSeed.FOLDER}Renamed"
        launch {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_pin)).performClick()
            compose.waitUntil(TIMEOUT) { runBlocking { pinned.ids().first() }.size == 1 }

            compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_rename)).performClick()
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement(renamed)
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()

            awaitText(renamed)
            compose.waitUntil(TIMEOUT) { PHOTOS.all { MediaSeed.folderOf(context, it) == "Pictures/$renamed/" } }
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().isEmpty() }
            compose.waitUntil(TIMEOUT) { runBlocking { pinned.ids().first() }.size == 1 }
            assertTrue(compose.onAllNodesWithContentDescription(str(R.string.pinned)).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun anArrangedFolderOrderSurvivesARestart() {
        val second = "${MediaSeed.FOLDER}Zed"
        MediaSeed.insert(context, listOf("e2e_lib_zed.png"), folder = "Pictures/$second")
        runBlocking { settings.setFolderSorting(FolderSorting(FolderSortKey.Custom)) }
        var upper = ""
        var lower = ""

        launch {
            awaitText(second)
            awaitText(MediaSeed.FOLDER)
            val (first, last) = listOf(MediaSeed.FOLDER, second).sortedBy { position(it) }
            upper = first
            lower = last
            compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
            awaitText(str(R.string.menu_arrange_folders))
            compose.onNodeWithText(str(R.string.menu_arrange_folders)).performClick()
            awaitText(str(R.string.arrange_hint))

            val from = center(lower)
            val to = center(upper)
            compose.onRoot().performTouchInput {
                down(from)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
                repeat(12) { moveTo(from + (to - from) * ((it + 1) / 12f)) }
                up()
            }
            compose.waitUntil(TIMEOUT) { position(lower) < position(upper) }
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            compose.waitUntil(TIMEOUT) { runBlocking { order.ids().first() }.isNotEmpty() }
        }

        launch {
            awaitText(upper)
            awaitText(lower)
            compose.waitUntil(TIMEOUT) { position(lower) < position(upper) }
        }
    }

    @Test
    fun aBackupRestoresFavoritesPinsFolderOrderAndSorting() = runBlocking {
        val file = File(context.cacheDir, "e2e_backup.json").apply { delete() }
        val uri = Uri.fromFile(file)
        favorites.add("Pictures/Travel/beach.jpg")
        pinned.addAll(listOf(PinnedFolderEntity(42L)))
        order.replaceAll(listOf(9L, 4L, 42L))
        settings.setFolderSorting(FolderSorting(FolderSortKey.Path, descending = false))

        assertTrue(backup.export(uri))

        favorites.remove("Pictures/Travel/beach.jpg")
        pinned.removeAll(listOf(42L))
        order.replaceAll(emptyList())
        settings.setFolderSorting(FolderSorting())

        assertTrue(backup.import(uri))
        assertEquals(listOf("Pictures/Travel/beach.jpg"), favorites.paths().first())
        assertEquals(listOf(42L), pinned.ids().first())
        assertEquals(listOf(9L, 4L, 42L), order.ids().first())
        assertEquals(FolderSorting(FolderSortKey.Path, descending = false), settings.settings.first().folderSorting)
        file.delete()
        Unit
    }

    private fun launch(block: () -> Unit) = ActivityScenario.launch(MainActivity::class.java).use { block() }

    private fun openFolder() {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        PHOTOS.forEach { awaitDescription(it) }
    }

    private fun openFirstPhoto(): String {
        openFolder()
        val first = PHOTOS.minBy { photo ->
            compose.onNodeWithContentDescription(photo).fetchSemanticsNode().boundsInRoot.let { it.top * 10_000 + it.left }
        }
        compose.onNodeWithContentDescription(first).performClick()
        awaitText(first)
        return first
    }

    private fun openViewerMenu(action: Int) {
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(action))
        compose.onNodeWithText(str(action)).performClick()
    }

    private fun shownTitle(): String? = PHOTOS.firstOrNull { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }

    private fun favoritePaths() = runBlocking { favorites.paths().first() }

    private fun position(text: String): Float =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().first().boundsInRoot.let { it.top * 10_000 + it.left }

    private fun center(text: String): Offset =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().first().boundsInRoot.center

    private fun awaitTextField() =
        compose.waitUntil(TIMEOUT) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }

    private fun str(id: Int) = context.getString(id)

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitDescription(description: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
}
