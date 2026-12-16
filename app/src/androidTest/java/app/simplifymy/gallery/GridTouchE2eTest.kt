package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.ui.theme.ThumbnailSpacing
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

private const val TIMEOUT = 20_000L
private val SEEDED = (10..21).map { "e2e_grid_$it.png" }

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class GridTouchE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = SettingsRepository(context)
    private val compose = createEmptyComposeRule()
    private lateinit var before: GallerySettings

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO))
        .around(HiltAndroidRule(this))
        .around(compose)

    @Before
    fun seed() {
        AppState.reset(context)
        before = runBlocking { settings.settings.first() }
        runBlocking {
            settings.setStartFolder(null)
            settings.setMediaColumns(3)
            settings.setGrouping(Grouping.Day)
        }
        MediaSeed.clear(context)
        MediaSeed.insert(context, SEEDED)
    }

    @After
    fun restore() {
        MediaSeed.clear(context)
        runBlocking {
            settings.setOverlayUi(before.overlayUi)
            settings.setThumbnailSpacing(before.thumbnailSpacing)
            settings.setMediaColumns(before.mediaColumns)
            settings.setGrouping(before.grouping)
        }
    }

    @Test
    fun overlaidBarWithoutSpacing() = checkTouches(overlay = true, spacing = ThumbnailSpacing.None)

    @Test
    fun overlaidBarWithLargeSpacing() = checkTouches(overlay = true, spacing = ThumbnailSpacing.Large)

    @Test
    fun separateBarWithLargeSpacing() = checkTouches(overlay = false, spacing = ThumbnailSpacing.Large)

    @Test
    fun holdingADragJustBelowAnOverlaidBarScrollsUp() {
        val more = (22..56).map { "e2e_grid_$it.png" }
        MediaSeed.insert(context, more)
        runBlocking { settings.setOverlayUi(true) }
        launchFolder {
            val barBottom = compose.onNodeWithText(context.getString(R.string.group_today)).fetchSemanticsNode().boundsInRoot.top
            val newest = tiles(SEEDED + more).first()
            repeat(6) { compose.onRoot().performTouchInput { swipeUp() } }
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(newest).fetchSemanticsNodes().isEmpty() }
            val start = compose.onRoot().fetchSemanticsNode().boundsInRoot.center
            compose.onRoot().performTouchInput {
                down(start)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
                repeat(10) { moveTo(Offset(start.x, start.y + (barBottom + 40f - start.y) * ((it + 1) / 10f))) }
            }
            compose.mainClock.advanceTimeBy(8_000)
            compose.onRoot().performTouchInput { up() }
            compose.onNodeWithContentDescription(newest).assertExists()
        }
    }

    private fun checkTouches(overlay: Boolean, spacing: ThumbnailSpacing) {
        runBlocking {
            settings.setOverlayUi(overlay)
            settings.setThumbnailSpacing(spacing)
        }

        launchFolder {
            val second = firstRow()[1]
            compose.onNodeWithContentDescription(second).performTouchInput { click(nearBottomEnd()) }
            awaitText(second)
        }

        launchFolder {
            val first = firstRow().first()
            compose.onNodeWithContentDescription(first).performTouchInput { longClick(nearBottomEnd()) }
            compose.onNodeWithContentDescription(first).assertIsSelected()
            compose.onNodeWithContentDescription(belowOf(first)).assertIsNotSelected()
        }

        launchFolder {
            val (first, second, third) = firstRow()
            val from = bounds(first).let { Offset(it.left + it.width * 0.95f, it.top + it.height * 0.95f) }
            val to = bounds(third).let { Offset(it.left + it.width * 0.95f, it.top + it.height * 0.95f) }
            compose.onRoot().performTouchInput {
                down(from)
                advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
                repeat(10) { moveTo(from + (to - from) * ((it + 1) / 10f)) }
                up()
            }
            listOf(first, second, third).forEach { compose.onNodeWithContentDescription(it).assertIsSelected() }
            compose.onNodeWithContentDescription(belowOf(first)).assertIsNotSelected()
        }
    }

    private fun launchFolder(block: () -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText(MediaSeed.FOLDER).performClick()
            compose.waitUntil(TIMEOUT) {
                compose.onAllNodesWithText(context.getString(R.string.group_today)).fetchSemanticsNodes().isNotEmpty()
            }
            block()
        }

    private fun TouchInjectionScope.nearBottomEnd() = Offset(width * 0.95f, height * 0.95f)

    private fun bounds(name: String): Rect =
        compose.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot

    private fun tiles(names: List<String> = SEEDED) = names
        .filter { compose.onAllNodesWithContentDescription(it).fetchSemanticsNodes().isNotEmpty() }
        .sortedWith(compareBy({ bounds(it).top }, { bounds(it).left }))

    private fun firstRow() = tiles().take(3)

    private fun belowOf(name: String) = tiles()[tiles().indexOf(name) + 3]

    private fun awaitText(text: String) =
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
}
