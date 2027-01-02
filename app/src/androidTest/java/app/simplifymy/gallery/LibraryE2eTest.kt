package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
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
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.backup.BackupRepository
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.database.FavoriteDao
import app.simplifymy.gallery.core.database.FolderOrderDao
import app.simplifymy.gallery.core.database.IgnoredFolderDao
import app.simplifymy.gallery.core.database.PinnedFolderDao
import app.simplifymy.gallery.core.database.PinnedFolderEntity
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSortKey
import app.simplifymy.gallery.core.model.FolderSorting
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.feature.editor.CropRatio
import app.simplifymy.gallery.navigation.StartFolderViewModel
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import javax.inject.Inject

private const val TIMEOUT = 20_000L
private const val CAPTURE_PAUSE = 150L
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
    @Inject lateinit var ignored: IgnoredFolderDao
    @Inject lateinit var library: MediaRepository
    @Inject lateinit var order: FolderOrderDao
    @Inject lateinit var backup: BackupRepository

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.ACCESS_MEDIA_LOCATION))
        .around(hilt)
        .around(compose)

    @Before
    fun seed() {
        AppState.reset(context)
        MediaManagement.set(context, allowed = false)
        hilt.inject()
        runBlocking {
            settings.setStartFolder(null)
            settings.setFolderLayout(FolderLayout.Grid)
            settings.setCenterPlayButton(false)
            settings.setMediaFilter(MediaFilter.All)
            settings.setFolderSorting(FolderSorting())
        }
        MediaSeed.clear(context)
        MediaSeed.insert(context, PHOTOS)
    }

    @After
    fun clear() {
        MediaManagement.set(context, allowed = false)
        MediaSeed.clear(context)
        runBlocking {
            settings.setStartFolder(null)
            settings.setMediaFilter(MediaFilter.All)
            settings.setFolderLayout(FolderLayout.Grid)
            settings.setCenterPlayButton(false)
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
    fun aVideoIsPausedAndResumedFromTheControlsBelowThePicture() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH, asset = MediaSeed.EDITABLE_VIDEO_ASSET)
        launch {
            openFolder()
            awaitDescription(clip)
            compose.onNodeWithContentDescription(clip).performClick()
            awaitDescription(str(R.string.action_pause))
            val button = compose.onNodeWithContentDescription(str(R.string.action_pause)).fetchSemanticsNode().boundsInRoot
            val screen = compose.onRoot().fetchSemanticsNode().size
            assertTrue("$button", button.top > screen.height * 0.75f && button.right < screen.width * 0.25f)

            compose.onNodeWithContentDescription(str(R.string.action_pause)).performClick()
            awaitDescription(str(R.string.action_play))
            compose.onNodeWithContentDescription(str(R.string.action_play)).performClick()
            awaitDescription(str(R.string.action_pause))
        }
    }

    @Test
    fun theMiddlePlayButtonShowsOnlyOverAPausedVideoWhenTurnedOn() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH, asset = MediaSeed.EDITABLE_VIDEO_ASSET)
        launch {
            openFolder()
            awaitDescription(clip)
            compose.onNodeWithContentDescription(clip).performClick()
            awaitDescription(str(R.string.action_pause))
            compose.onNodeWithContentDescription(str(R.string.action_pause)).performClick()
            compose.waitUntil(TIMEOUT) { playButtons() == 1 }

            runBlocking { settings.setCenterPlayButton(true) }
            compose.waitUntil(TIMEOUT) { playButtons() == 2 }
            compose.onRoot().performTouchInput { click(Offset(width * 0.5f, height * 0.3f)) }
            compose.waitUntil(TIMEOUT) { playButtons() == 0 }
            compose.onRoot().performTouchInput { click(Offset(width * 0.5f, height * 0.3f)) }
            compose.waitUntil(TIMEOUT) { playButtons() == 2 }

            compose.onRoot().performTouchInput { click(center) }
            awaitDescription(str(R.string.action_pause))
            compose.waitUntil(TIMEOUT) { playButtons() == 0 }
        }
    }

    @Test
    fun draggingTheVideoBarShowsTheFrameBeforeTheFingerIsLifted() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH, asset = MediaSeed.BLUE_THEN_RED_VIDEO_ASSET)
        launch {
            openFolder()
            awaitDescription(clip)
            compose.onNodeWithContentDescription(clip).performClick()
            awaitDescription(str(R.string.action_pause))
            compose.onNodeWithContentDescription(str(R.string.action_pause)).performClick()
            awaitDescription(str(R.string.action_play))

            awaitText("0:06")
            val bar = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            bar.performTouchInput {
                down(Offset(width * 0.1f, centerY))
                repeat(8) { moveTo(Offset(width * (0.2f + it * 0.1f), centerY)) }
            }
            compose.waitUntil(TIMEOUT) { middleOfTheScreen().let { Color.red(it) > 200 && Color.blue(it) < 60 } }
            bar.performTouchInput { repeat(8) { moveTo(Offset(width * (0.8f - it * 0.1f), centerY)) } }
            compose.waitUntil(TIMEOUT) { middleOfTheScreen().let { Color.blue(it) > 200 && Color.red(it) < 60 } }
            bar.performTouchInput { up() }
            awaitDescription(str(R.string.action_play))

            compose.onNodeWithContentDescription(str(R.string.action_play)).performClick()
            awaitDescription(str(R.string.action_pause))
            bar.performTouchInput { swipe(Offset(width * 0.2f, centerY), Offset(width * 0.5f, centerY), durationMillis = 400) }
            awaitDescription(str(R.string.action_pause))
            compose.waitUntil(TIMEOUT) { middleOfTheScreen().let { Color.red(it) > 200 && Color.blue(it) < 60 } }
        }
    }

    private fun middleOfTheScreen(): Int {
        Thread.sleep(CAPTURE_PAUSE)
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return screen.getPixel(screen.width / 2, screen.height / 2)
    }

    @Test
    fun aVideoCroppedToASquareIsSavedAsASquareCopy() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH, asset = MediaSeed.EDITABLE_VIDEO_ASSET)
        launch {
            openFolder()
            awaitDescription(clip)
            compose.onNodeWithContentDescription(clip).performClick()
            awaitText(clip)
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription(str(R.string.action_edit)).performClick()
            awaitText(str(R.string.editor_crop))
            compose.onNodeWithText(str(R.string.editor_crop)).performClick()
            awaitText(CropRatio.Square.label)
            compose.onNodeWithText(CropRatio.Square.label).performClick()
            compose.onNodeWithText(str(R.string.action_save)).performClick()
            awaitText(str(R.string.video_save_copy))
            compose.onNodeWithText(str(R.string.action_save)).performClick()
            compose.waitUntil(TIMEOUT) { MediaSeed.editedVideoSize(context) != null }
        }
        val (width, height) = MediaSeed.editedVideoSize(context)!!
        assertEquals(width, height)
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
    fun mediaManagementTrashesAndRenamesWithoutAPrompt() {
        MediaManagement.set(context, allowed = true)
        launch {
            val first = openFirstPhoto()
            openViewerMenu(R.string.action_rename)
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement("e2e_lib_renamed")
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, "e2e_lib_renamed.png") == FOLDER_PATH }
            assertTrue(MediaSeed.foldersOf(context, first).isEmpty())

            awaitText("e2e_lib_renamed.png")
            compose.onNodeWithContentDescription(str(R.string.action_delete)).performClick()
            compose.waitUntil(TIMEOUT) { MediaSeed.isTrashed(context, "e2e_lib_renamed.png") }
        }
    }

    @Test
    fun deletingForeverStillAsksUnderMediaManagement() {
        MediaManagement.set(context, allowed = true)
        val trashed = PHOTOS.first()
        MediaSeed.trash(context, trashed)
        launch {
            openTrashAndSelect(trashed)
            compose.onNodeWithContentDescription(str(R.string.action_delete_forever)).performClick()
            awaitText(str(R.string.vault_delete_title))
            compose.onNodeWithText(str(R.string.action_cancel)).performClick()
            assertTrue(MediaSeed.isTrashed(context, trashed))

            compose.onNodeWithContentDescription(str(R.string.action_delete_forever)).performClick()
            awaitText(str(R.string.vault_delete_title))
            compose.onNodeWithText(str(R.string.action_delete)).performClick()
            compose.waitUntil(TIMEOUT) { !MediaSeed.isTrashed(context, trashed) }
        }
    }

    private fun openTrashAndSelect(name: String) {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(R.string.trash_title))
        compose.onNodeWithText(str(R.string.trash_title)).performClick()
        awaitDescription(name)
        compose.onNodeWithContentDescription(name).performClick()
        awaitDescription(str(R.string.action_delete_forever))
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
    fun aRenamedFolderStaysTheOneOpenedOnLaunch() {
        val renamed = "${MediaSeed.FOLDER}Renamed"
        launch {
            awaitText(MediaSeed.FOLDER)
            runBlocking { settings.setStartFolder(bucketOf(FOLDER_PATH)) }
            compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_rename)).performClick()
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement(renamed)
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()
            awaitText(renamed)
            compose.waitUntil(TIMEOUT) {
                runBlocking { settings.settings.first().startFolder } == bucketOf("Pictures/$renamed/")
            }
        }
        val opened = runBlocking { StartFolderViewModel(settings, library).route("") }
        assertEquals(renamed, opened?.title)
    }

    @Test
    fun deletingAFolderKeepsTheVideosHiddenByTheFilter() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH)
        runBlocking { settings.setMediaFilter(MediaFilter.Images) }
        launch {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_delete)).performClick()
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { PHOTOS.all { MediaSeed.isTrashed(context, it) } }
        }
        assertEquals(FOLDER_PATH, MediaSeed.folderOf(context, clip))
    }

    @Test
    fun searchLeavesOutIgnoredFoldersAndHiddenTypes() = runBlocking {
        MediaSeed.insertVideo(context, "e2e_lib_clip.mp4", folder = FOLDER_PATH)
        library.sync()
        assertEquals(4, library.search("e2e_lib", MediaFilter.All).first().size)
        assertEquals(PHOTOS.toSet(), library.search("e2e_lib", MediaFilter.Images).first().map { it.name }.toSet())
        library.ignoreFolder(bucketOf(FOLDER_PATH), MediaSeed.FOLDER)
        assertTrue(library.search("e2e_lib", MediaFilter.All).first().isEmpty())
    }

    @Test
    fun aSideSwipeOnAVideoReachedFromAPhotoKeepsTheViewerOpen() {
        val clip = "e2e_lib_clip.mp4"
        MediaSeed.insertVideo(context, clip, folder = FOLDER_PATH, asset = MediaSeed.EDITABLE_VIDEO_ASSET)
        launch {
            openFolder()
            awaitDescription(clip)
            val order = (PHOTOS + clip).sortedBy { item ->
                compose.onNodeWithContentDescription(item).fetchSemanticsNode().boundsInRoot.let { it.top * 10_000 + it.left }
            }
            val place = order.indexOf(clip)
            val neighbour = order[if (place > 0) place - 1 else 1]
            compose.onNodeWithContentDescription(neighbour).performClick()
            awaitText(neighbour)
            compose.onRoot().performTouchInput { if (place > 0) swipeLeft() else swipeRight() }
            awaitText(clip)
            compose.onRoot().performTouchInput {
                swipe(Offset(width * 0.1f, height * 0.3f), Offset(width * 0.1f, height * 0.7f), durationMillis = 400)
            }
            Thread.sleep(1_000)
            assertTrue(compose.onAllNodesWithText(clip).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test
    fun aRenamedFolderTakesItsSubfoldersAlong() {
        val renamed = "${MediaSeed.FOLDER}Renamed"
        val neighbour = "${MediaSeed.FOLDER}2"
        MediaSeed.insert(context, listOf("e2e_sub_a.png", "e2e_sub_b.png"), folder = "${FOLDER_PATH}IMG/")
        MediaSeed.insertVideo(context, "e2e_sub_clip.mp4", folder = "${FOLDER_PATH}VID/Deep/")
        MediaSeed.insert(context, listOf("e2e_neighbour.png"), folder = "Pictures/$neighbour/IMG/")
        runBlocking {
            library.sync()
            library.setPinned(listOf(bucketOf("${FOLDER_PATH}IMG/")), pin = true)
            library.ignoreFolder(bucketOf("${FOLDER_PATH}VID/Deep/"), "Deep")
            favorites.add("${FOLDER_PATH}IMG/e2e_sub_a.png")
            favorites.add(FOLDER_PATH + PHOTOS.first())
        }

        launch {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_rename)).performClick()
            awaitTextField()
            compose.onNode(hasSetTextAction()).performTextReplacement(renamed)
            compose.onNodeWithText(str(R.string.action_done)).performClick()
            SystemDialog.confirm()

            awaitText(renamed)
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, "e2e_sub_clip.mp4") == "Pictures/$renamed/VID/Deep/" }
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().isEmpty() }
            compose.waitUntil(TIMEOUT) { runBlocking { ignored.ids() == listOf(bucketOf("Pictures/$renamed/VID/Deep/")) } }
        }

        PHOTOS.forEach { assertEquals("Pictures/$renamed/", MediaSeed.folderOf(context, it)) }
        listOf("e2e_sub_a.png", "e2e_sub_b.png").forEach { assertEquals("Pictures/$renamed/IMG/", MediaSeed.folderOf(context, it)) }
        assertEquals("Pictures/$neighbour/IMG/", MediaSeed.folderOf(context, "e2e_neighbour.png"))
        assertEquals(listOf(bucketOf("Pictures/$renamed/IMG/")), runBlocking { pinned.ids().first() })
        assertEquals(
            setOf("Pictures/$renamed/IMG/e2e_sub_a.png", "Pictures/$renamed/${PHOTOS.first()}"),
            favoritePaths().toSet(),
        )
        listOf("IMG", "VID/Deep", "VID").forEach {
            assertFalse(File(Environment.getExternalStorageDirectory(), FOLDER_PATH + it).exists())
        }
    }

    @Test
    fun anArrangedFolderOrderSurvivesARestart() = checkArranging()

    @Test
    fun foldersCanBeArrangedInTheList() {
        runBlocking { settings.setFolderLayout(FolderLayout.List) }
        checkArranging()
    }

    private fun checkArranging() {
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
        settings.setFolderLayout(FolderLayout.List)

        assertTrue(backup.export(uri))

        favorites.remove("Pictures/Travel/beach.jpg")
        pinned.removeAll(listOf(42L))
        order.replaceAll(emptyList())
        settings.setFolderSorting(FolderSorting())
        settings.setFolderLayout(FolderLayout.Grid)

        assertTrue(backup.import(uri))
        assertEquals(listOf("Pictures/Travel/beach.jpg"), favorites.paths().first())
        assertEquals(listOf(42L), pinned.ids().first())
        assertEquals(listOf(9L, 4L, 42L), order.ids().first())
        assertEquals(FolderSorting(FolderSortKey.Path, descending = false), settings.settings.first().folderSorting)
        assertEquals(FolderLayout.List, settings.settings.first().folderLayout)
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

    private fun playButtons() =
        compose.onAllNodesWithContentDescription(str(R.string.action_play)).fetchSemanticsNodes().size

    private fun openViewerMenu(action: Int) {
        compose.onNodeWithContentDescription(str(R.string.action_more)).performClick()
        awaitText(str(action))
        compose.onNodeWithText(str(action)).performClick()
    }

    private fun shownTitle(): String? = PHOTOS.firstOrNull { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }

    private fun bucketOf(path: String): Long =
        runBlocking { library.folderEntries.first().first { it.path == path }.bucketId }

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
