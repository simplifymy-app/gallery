package app.simplifymy.gallery.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.simplifymy.gallery.core.model.FolderEntry
import app.simplifymy.gallery.core.model.PRIMARY_VOLUME
import app.simplifymy.gallery.core.model.folderTree
import app.simplifymy.gallery.core.model.fullyIgnoredNodes

@Database(
    entities = [
        MediumEntity::class,
        FavoriteEntity::class,
        IgnoredFolderEntity::class,
        IgnoredRootEntity::class,
        PinnedFolderEntity::class,
        FolderViewEntity::class,
        FolderOrderEntity::class,
        VaultFolderEntity::class,
        VaultMediumEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun ignoredFolderDao(): IgnoredFolderDao
    abstract fun pinnedFolderDao(): PinnedFolderDao
    abstract fun folderViewDao(): FolderViewDao
    abstract fun folderOrderDao(): FolderOrderDao
    abstract fun vaultDao(): VaultDao
    abstract fun backupDao(): BackupDao

    fun wipeDeleted() {
        val db = openHelper.writableDatabase
        runCatching {
            db.execSQL("VACUUM")
            db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        }
    }

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS ignored_folders " +
                        "(bucket_id INTEGER NOT NULL, name TEXT NOT NULL, PRIMARY KEY(bucket_id))"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS pinned_folders " +
                        "(bucket_id INTEGER NOT NULL, PRIMARY KEY(bucket_id))"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS folder_views (bucket_id INTEGER NOT NULL, sort_key TEXT, " +
                        "sort_descending INTEGER, grouping TEXT, columns INTEGER, PRIMARY KEY(bucket_id))"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS vault_folders " +
                        "(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS vault_media (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "folder_id INTEGER NOT NULL, file TEXT NOT NULL, name TEXT NOT NULL, original_path TEXT NOT NULL, " +
                        "mime TEXT NOT NULL, type INTEGER NOT NULL, size INTEGER NOT NULL, date_taken INTEGER NOT NULL, " +
                        "duration_ms INTEGER NOT NULL, " +
                        "FOREIGN KEY(folder_id) REFERENCES vault_folders(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_vault_media_folder_id ON vault_media (folder_id)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS folder_order " +
                        "(bucket_id INTEGER NOT NULL, position INTEGER NOT NULL, PRIMARY KEY(bucket_id))"
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN volume TEXT NOT NULL DEFAULT '$PRIMARY_VOLUME'")
                db.execSQL("CREATE TABLE IF NOT EXISTS ignored_roots (path TEXT NOT NULL, PRIMARY KEY(path))")
                val ignored = db.query("SELECT bucket_id FROM ignored_folders").use { cursor ->
                    buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) }
                }
                val folders = db.query(
                    "SELECT bucket_id, MIN(bucket_name), MIN(relative_path), COUNT(*) FROM media GROUP BY bucket_id"
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(FolderEntry(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getInt(3)))
                        }
                    }
                }
                fullyIgnoredNodes(folderTree(folders), ignored)
                    .filter { it.children.isNotEmpty() }
                    .forEach { db.execSQL("INSERT INTO ignored_roots(path) VALUES (?)", arrayOf(it.path)) }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vault_folders ADD COLUMN encrypted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vault_media ADD COLUMN encrypted INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATIONS: Array<Migration> =
            arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
    }
}
