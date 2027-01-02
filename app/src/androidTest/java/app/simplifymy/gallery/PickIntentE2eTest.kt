package app.simplifymy.gallery

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.ui.formatCount
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

private const val TIMEOUT = 20_000L
private val SEEDED = listOf("e2e_pick_one.png", "e2e_pick_two.png")

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PickIntentE2eTest {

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
        runBlocking { SettingsRepository(context).setStartFolder(null) }
        MediaSeed.clear(context)
        MediaSeed.insert(context, SEEDED)
    }

    @After
    fun clear() = MediaSeed.clear(context)

    @Test
    fun tappingAPhotoHandsItBackToTheCallingApp() {
        ActivityScenario.launchActivityForResult<MainActivity>(pickIntent(multiple = false)).use { scenario ->
            openSeededFolder()
            compose.onNodeWithContentDescription(SEEDED.first()).performClick()
            val result = scenario.result
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(MediaSeed.uriOf(context, SEEDED.first()), result.resultData.data)
        }
    }

    @Test
    fun choosingSeveralPhotosHandsThemAllBack() {
        ActivityScenario.launchActivityForResult<MainActivity>(pickIntent(multiple = true)).use { scenario ->
            openSeededFolder()
            SEEDED.forEach { compose.onNodeWithContentDescription(it).performClick() }
            compose.onNodeWithText(context.getString(R.string.action_done)).performClick()
            val clip = scenario.result.resultData.clipData!!
            val returned = (0 until clip.itemCount).map { clip.getItemAt(it).uri }.toSet()
            assertEquals(SEEDED.map { MediaSeed.uriOf(context, it) }.toSet(), returned)
        }
    }

    @Test
    fun searchOffersOnlyWhatTheCallingAppAskedFor() {
        MediaSeed.insertVideo(context, "e2e_pick_clip.mp4")
        ActivityScenario.launchActivityForResult<MainActivity>(pickIntent(multiple = false)).use {
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription(context.getString(R.string.action_search)).performClick()
            compose.onNode(hasSetTextAction()).performTextInput("e2e_pick")
            val found = context.getString(R.string.search_results, formatCount(SEEDED.size))
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(found).fetchSemanticsNodes().isNotEmpty() }
        }
    }

    private fun openSeededFolder() {
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(MediaSeed.FOLDER).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(MediaSeed.FOLDER).performClick()
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithContentDescription(SEEDED.last()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun pickIntent(multiple: Boolean) = Intent(Intent.ACTION_GET_CONTENT)
        .setClass(context, MainActivity::class.java)
        .setType("image/*")
        .addCategory(Intent.CATEGORY_OPENABLE)
        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
}
