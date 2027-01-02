package app.simplifymy.gallery

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.simplifymy.gallery.core.database.GalleryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val DB = "migration-test.db"
private const val LATEST = 7

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), GalleryDatabase::class.java)

    @After
    fun removeDatabase() {
        context.deleteDatabase(DB)
    }

    @Test
    fun favoritesFromTheFirstVersionSurviveEveryMigration() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL("INSERT INTO favorites(path) VALUES ('DCIM/Camera/IMG_0001.jpg'), ('Pictures/Travel/beach.jpg')")
        }
        helper.runMigrationsAndValidate(DB, LATEST, true, *GalleryDatabase.MIGRATIONS).use { db ->
            assertEquals(listOf("DCIM/Camera/IMG_0001.jpg", "Pictures/Travel/beach.jpg"), db.strings("SELECT path FROM favorites ORDER BY path"))
        }
    }

    @Test
    fun ignoredAndPinnedFoldersSurviveEveryMigration() {
        helper.createDatabase(DB, 3).use { db ->
            db.execSQL("INSERT INTO ignored_folders(bucket_id, name) VALUES (11, 'Screenshots')")
            db.execSQL("INSERT INTO pinned_folders(bucket_id) VALUES (22), (33)")
        }
        helper.runMigrationsAndValidate(DB, LATEST, true, *GalleryDatabase.MIGRATIONS).use { db ->
            assertEquals(listOf("11:Screenshots"), db.strings("SELECT bucket_id || ':' || name FROM ignored_folders"))
            assertEquals(listOf("22", "33"), db.strings("SELECT bucket_id FROM pinned_folders ORDER BY bucket_id"))
        }
    }

    @Test
    fun privateFoldersAndFolderViewsSurviveEveryMigration() {
        helper.createDatabase(DB, 4).use { db ->
            db.execSQL("INSERT INTO vault_folders(id, name) VALUES (1, 'Secret')")
            db.execSQL(
                "INSERT INTO vault_media(folder_id, file, name, original_path, mime, type, size, date_taken, duration_ms) " +
                    "VALUES (1, 'a1b2.bin', 'IMG_9.jpg', 'DCIM/Camera/', 'image/jpeg', 0, 2048, 1700000000000, 0)"
            )
            db.execSQL("INSERT INTO folder_views(bucket_id, sort_key, sort_descending, grouping, columns) VALUES (7, 'Name', 0, 'Month', 4)")
        }
        helper.runMigrationsAndValidate(DB, LATEST, true, *GalleryDatabase.MIGRATIONS).use { db ->
            assertEquals(listOf("Secret:IMG_9.jpg:DCIM/Camera/"), db.strings(
                "SELECT f.name || ':' || m.name || ':' || m.original_path FROM vault_media m JOIN vault_folders f ON f.id = m.folder_id"
            ))
            assertEquals(listOf("0:0"), db.strings(
                "SELECT f.encrypted || ':' || m.encrypted FROM vault_media m JOIN vault_folders f ON f.id = m.folder_id"
            ))
            assertEquals(listOf("7:Name:0:Month:4"), db.strings(
                "SELECT bucket_id || ':' || sort_key || ':' || sort_descending || ':' || grouping || ':' || columns FROM folder_views"
            ))
        }
    }

    @Test
    fun onlyFullyIgnoredParentsBecomeRootsOnUpgrade() {
        helper.createDatabase(DB, 5).use { db ->
            listOf("Root/One/", "Root/Two/", "Mixed/One/", "Mixed/Two/", "Pictures/").forEachIndexed { index, path ->
                db.execSQL(
                    "INSERT INTO media(id, name, bucket_id, bucket_name, relative_path, date_taken, date_modified, size, type, duration_ms) " +
                        "VALUES ($index, 'a.jpg', $index, 'folder', '$path', 0, 0, 1, 0, 0)"
                )
            }
            db.execSQL("INSERT INTO ignored_folders(bucket_id, name) VALUES (0, 'One'), (1, 'Two'), (2, 'One'), (4, 'Pictures')")
        }
        helper.runMigrationsAndValidate(DB, LATEST, true, *GalleryDatabase.MIGRATIONS).use { db ->
            assertEquals(listOf("Root/"), db.strings("SELECT path FROM ignored_roots"))
        }
    }

    @Test
    fun theAppOpensADatabaseFromTheFirstVersion() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL("INSERT INTO favorites(path) VALUES ('DCIM/Camera/IMG_0001.jpg')")
        }
        val database = Room.databaseBuilder(context, GalleryDatabase::class.java, DB)
            .addMigrations(*GalleryDatabase.MIGRATIONS)
            .build()
        try {
            runBlocking {
                assertEquals(listOf("DCIM/Camera/IMG_0001.jpg"), database.favoriteDao().paths().first())
                assertEquals(emptyList<Long>(), database.folderOrderDao().ids().first())
                assertEquals(emptyList<Long>(), database.pinnedFolderDao().ids().first())
            }
        } finally {
            database.close()
        }
    }

    private fun SupportSQLiteDatabase.strings(sql: String): List<String> =
        query(sql).use { cursor -> List(cursor.count) { cursor.moveToPosition(it); cursor.getString(0) } }
}
