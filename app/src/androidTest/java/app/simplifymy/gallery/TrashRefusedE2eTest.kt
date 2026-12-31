package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.settings.SettingsRepository
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

private const val TIMEOUT = 20_000L
private const val FOLDER_PATH = "Pictures/${MediaSeed.FOLDER}/"
private const val CLIP = "e2e_short.mp4"
private val LONG_CLIP = "e2e_${"x".repeat(240)}.mp4"

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class TrashRefusedE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hilt = HiltAndroidRule(this)
    private val compose = createEmptyComposeRule()

    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var repository: MediaRepository

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                GrantPermissionRule.grant(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        )
        .around(hilt)
        .around(compose)

    @Before
    fun seed() {
        AppState.reset(context)
        hilt.inject()
        runBlocking { settings.setStartFolder(null) }
        MediaSeed.clear(context)
    }

    @After
    fun clear() {
        MediaSeed.clear(context)
        AppState.reset(context)
    }

    @Test
    fun onlyVideosThatAreReallyGoneCountAsGone() {
        listOf(CLIP, "e2e_other.mp4").forEach { MediaSeed.insertVideo(context, it, folder = FOLDER_PATH) }
        runBlocking { repository.sync() }
        val clips = listOf(CLIP, "e2e_other.mp4").map(::mediumOf)
        assertEquals(clips, runBlocking { repository.stillPresent(clips) })
        context.contentResolver.delete(clips.first().uri, null, null)
        assertEquals(clips.drop(1), runBlocking { repository.stillPresent(clips) })
    }

    @Test
    fun aVideoTheTrashRefusesStaysUntilItIsDeletedForGood() {
        assumeTrue("Newer Android shortens long names itself", Build.VERSION.SDK_INT == Build.VERSION_CODES.R)
        writeLongClip()
        ActivityScenario.launch(MainActivity::class.java).use {
            awaitText(MediaSeed.FOLDER)
            compose.onNodeWithText(MediaSeed.FOLDER).performClick()
            awaitDescription(LONG_CLIP)
            compose.onNodeWithContentDescription(LONG_CLIP).performTouchInput { longClick() }
            compose.onNodeWithContentDescription(str(R.string.action_delete)).performClick()
            SystemDialog.confirm()

            awaitText(str(R.string.trash_refused_message))
            assertEquals(1, compose.onAllNodesWithContentDescription(LONG_CLIP).fetchSemanticsNodes().size)
            compose.onNodeWithText(str(R.string.action_delete)).performClick()
            SystemDialog.confirm()
            compose.waitUntil(TIMEOUT) { MediaSeed.folderOf(context, LONG_CLIP) == null }
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(LONG_CLIP).fetchSemanticsNodes().isEmpty() }
        }
    }

    private fun writeLongClip() {
        val file = File(Environment.getExternalStorageDirectory(), FOLDER_PATH + LONG_CLIP)
        file.parentFile?.mkdirs()
        InstrumentationRegistry.getInstrumentation().context.assets.open("e2e_clip.mp4").use { asset -> file.outputStream().use(asset::copyTo) }
        val scanned = CountDownLatch(1)
        MediaScannerConnection.scanFile(context, arrayOf(file.path), null) { _, _ -> scanned.countDown() }
        assertTrue(scanned.await(TIMEOUT, TimeUnit.MILLISECONDS))
    }

    private fun mediumOf(name: String): Medium {
        val videos = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val id = context.contentResolver.query(videos, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME} = ?", arrayOf(name), null)!!
            .use { it.moveToFirst(); it.getLong(0) }
        return checkNotNull(runBlocking { repository.medium(id) })
    }

    private fun str(id: Int) = context.getString(id)

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitDescription(description: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
}
