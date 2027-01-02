package app.simplifymy.gallery

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import app.simplifymy.gallery.core.data.CopyPlace
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.PRIMARY_VOLUME
import app.simplifymy.gallery.core.model.Place
import app.simplifymy.gallery.feature.files.destinationsFor
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import javax.inject.Inject

private const val PHOTO = "e2e_volume.png"
private const val SAME_PATH = "Pictures/${MediaSeed.FOLDER}/"

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class VolumeE2eTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val hilt = HiltAndroidRule(this)
    private val card by lazy { MediaStore.getExternalVolumeNames(context).firstOrNull { it != PRIMARY_VOLUME } }

    @Inject lateinit var repository: MediaRepository
    @Inject lateinit var writer: MediaWriter

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO))
        .around(hilt)

    @Before
    fun seed() {
        assumeTrue("Needs a second storage volume", card != null)
        AppState.reset(context)
        hilt.inject()
        MediaSeed.clear(context)
        MediaSeed.insert(context, listOf(PHOTO))
        MediaSeed.insert(context, listOf("e2e_card.png"), collection = MediaStore.Images.Media.getContentUri(card))
    }

    @After
    fun clear() = MediaSeed.clear(context)

    @Test
    fun foldersWithTheSamePathStayApart() = runBlocking {
        val (phone, onCard) = folders()
        assertNotEquals(phone.bucketId, onCard.bucketId)
        assertEquals(phone.path, onCard.path)
    }

    @Test
    fun accessToAPhoneFolderDoesNotOpenItsTwinOnTheCard() {
        val media = listOf(Medium(1, "a.png", 1, 0, 0, 0, MediaType.Image, 0, false))
        val phone = Folder(2, "Trips", 1, 0, 0, 0, 1, 0, path = "Trips/")
        val onCard = phone.copy(bucketId = 3, volume = card!!)
        val destinations = destinationsFor(media, listOf(onCard, phone)) { it == phone.place }
        assertEquals(listOf(onCard to true, phone to false), destinations.map { it.folder to it.needsAccess })
    }

    @Test
    fun aCopyLandsOnTheChosenVolume() = runBlocking {
        val (phone, onCard) = folders()
        assertEquals(1, repository.copy(repository.mediaForFolders(listOf(phone.bucketId)), onCard.place))
        assertEquals(setOf(PRIMARY_VOLUME, card), volumesOf(PHOTO))
    }

    @Test
    fun anEditedCopyStaysOnTheCard() = runBlocking {
        val (_, onCard) = folders()
        val source = repository.mediaForFolders(listOf(onCard.bucketId)).single()
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        assertEquals(CopyPlace.BesideOriginal, writer.saveCopy(source, bitmap))
        repository.sync()
        val copy = repository.mediaForFolders(listOf(onCard.bucketId)).single { "_edited_" in it.name }
        assertEquals(setOf(card), volumesOf(copy.name))
    }

    @Test
    fun aMoveLeavesTheOldVolumeAndComesBack() = runBlocking {
        val (phone, onCard) = folders()
        assertEquals(1, repository.move(repository.mediaForFolders(listOf(phone.bucketId)), onCard.place))
        assertEquals(setOf(card), volumesOf(PHOTO))

        repository.sync()
        val moved = repository.mediaForFolders(listOf(onCard.bucketId)).filter { it.name == PHOTO }
        assertEquals(1, repository.move(moved, Place(SAME_PATH)))
        assertEquals(setOf(PRIMARY_VOLUME), volumesOf(PHOTO))
    }

    @Test
    fun aFailedMoveKeepsTheOriginal() = runBlocking {
        val (phone, _) = folders()
        assertEquals(0, repository.move(repository.mediaForFolders(listOf(phone.bucketId)), Place(SAME_PATH, "dead-beef")))
        assertEquals(setOf(PRIMARY_VOLUME), volumesOf(PHOTO))
    }

    private suspend fun folders(): Pair<Folder, Folder> {
        repository.sync()
        val seeded = repository.folders(MediaFilter.All).first().filter { it.path == SAME_PATH }
        return seeded.single { it.volume == PRIMARY_VOLUME } to seeded.single { it.volume == card }
    }

    private fun volumesOf(name: String): Set<String?> =
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns.VOLUME_NAME),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(name),
            null,
        )!!.use { cursor -> List(cursor.count) { cursor.moveToPosition(it); cursor.getString(0) }.toSet() }
}
