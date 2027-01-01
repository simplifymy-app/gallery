package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.model.PhotoPaging
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import coil3.SingletonImageLoader
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

private const val TIMEOUT = 20_000L
private const val CAPTURE_PAUSE = 250L
private const val WIDE = "e2e_wide.png"
private val SQUARES = listOf("e2e_one.png", "e2e_two.png", "e2e_three.png")

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ViewerE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hilt = HiltAndroidRule(this)
    private val compose = createAndroidComposeRule<MainActivity>()

    private val media = object : ExternalResource() {
        override fun before() {
            AppState.reset(context)
            SingletonImageLoader.setUnsafe(GalleryApp().newImageLoader(context))
            resetSettings()
            MediaSeed.clear(context)
        }

        override fun after() {
            resetSettings()
            MediaSeed.clear(context)
        }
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

    @Test
    fun systemBarsComeBackAfterLeavingAPhotoWithHiddenBars() {
        MediaSeed.insert(context, SQUARES)
        openFolder(SQUARES.first())
        compose.onNodeWithContentDescription(SQUARES.first()).performClick()
        awaitText(SQUARES.first())
        tapAt(0.5f)
        compose.waitUntil(TIMEOUT) { !systemBarsVisible() }
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        awaitDescription(SQUARES.first())
        compose.waitUntil(TIMEOUT) { systemBarsVisible() }
    }

    @Test
    fun quickTapsOnTheEdgesTurnAPhotoEach() {
        runBlocking { SettingsRepository(context).setPhotoPaging(PhotoPaging.Both) }
        MediaSeed.insert(context, SQUARES)
        openFolder(SQUARES.first())
        val (first, second, third) = SQUARES.sortedBy {
            compose.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot.left
        }
        compose.onNodeWithContentDescription(first).performClick()
        awaitText(first)
        tapAt(0.9f)
        awaitText(second)
        tapAt(0.1f)
        awaitText(first)
        compose.onRoot().performTouchInput {
            click(Offset(width * 0.9f, height * 0.5f))
            advanceEventTime(100)
            click(Offset(width * 0.9f, height * 0.5f))
        }
        awaitText(third)
        tapAt(0.9f)
        awaitTextGone(third)
    }

    @Test
    fun uncroppedPhotosKeepTheirShapeInsideAFolder() {
        MediaSeed.insert(context, listOf(WIDE), tint = Color.RED, width = 1600, height = 400)
        openFolder(WIDE)
        awaitTile { middle, top -> middle.isRed() && top.isRed() }
        runBlocking { SettingsRepository(context).setCropThumbnails(false) }
        awaitTile { middle, top -> middle.isRed() && !top.isRed() }
    }

    private fun resetSettings() = runBlocking {
        val defaults = GallerySettings()
        SettingsRepository(context).setPhotoPaging(defaults.photoPaging)
        SettingsRepository(context).setCropThumbnails(defaults.cropThumbnails)
    }

    private fun openFolder(item: String) {
        awaitText(MediaSeed.FOLDER)
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        awaitDescription(item)
    }

    private fun awaitTile(matches: (middle: Int, top: Int) -> Boolean) =
        compose.waitUntil(TIMEOUT) {
            Thread.sleep(CAPTURE_PAUSE)
            val tile = compose.onNodeWithContentDescription(WIDE).captureToImage().asAndroidBitmap()
            matches(tile.getPixel(tile.width / 2, tile.height / 2), tile.getPixel(tile.width / 2, tile.height / 10))
        }

    private fun Int.isRed() = Color.red(this) > 240 && Color.green(this) < 15 && Color.blue(this) < 15

    private fun tapAt(x: Float) = compose.onRoot().performTouchInput { click(Offset(width * x, height * 0.5f)) }

    private fun systemBarsVisible(): Boolean {
        var visible = false
        compose.activityRule.scenario.onActivity {
            visible = ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.statusBars()) == true
        }
        return visible
    }

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun awaitTextGone(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    private fun awaitDescription(description: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
}
