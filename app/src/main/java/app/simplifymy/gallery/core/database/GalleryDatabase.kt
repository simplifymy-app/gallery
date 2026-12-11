package app.simplifymy.gallery.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MediumEntity::class,
        FavoriteEntity::class,
        IgnoredFolderEntity::class,
        PinnedFolderEntity::class,
        FolderViewEntity::class,
        VaultFolderEntity::class,
        VaultMediumEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class GalleryDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun ignoredFolderDao(): IgnoredFolderDao
    abstract fun pinnedFolderDao(): PinnedFolderDao
    abstract fun folderViewDao(): FolderViewDao
    abstract fun vaultDao(): VaultDao
    abstract fun backupDao(): BackupDao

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
    }
}
