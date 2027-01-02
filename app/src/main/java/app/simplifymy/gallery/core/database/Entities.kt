package app.simplifymy.gallery.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.simplifymy.gallery.core.model.PRIMARY_VOLUME

@Entity(tableName = "media", indices = [Index("bucket_id"), Index("date_taken")])
data class MediumEntity(
    @PrimaryKey val id: Long,
    val name: String,
    @ColumnInfo(name = "bucket_id") val bucketId: Long,
    @ColumnInfo(name = "bucket_name") val bucketName: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "date_taken") val dateTaken: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    val size: Long,
    val type: Int,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(defaultValue = PRIMARY_VOLUME) val volume: String,
)

@Entity(tableName = "ignored_folders")
data class IgnoredFolderEntity(
    @PrimaryKey @ColumnInfo(name = "bucket_id") val bucketId: Long,
    val name: String,
)

@Entity(tableName = "ignored_roots")
data class IgnoredRootEntity(@PrimaryKey val path: String)

@Entity(tableName = "pinned_folders")
data class PinnedFolderEntity(@PrimaryKey @ColumnInfo(name = "bucket_id") val bucketId: Long)

@Entity(tableName = "folder_order")
data class FolderOrderEntity(
    @PrimaryKey @ColumnInfo(name = "bucket_id") val bucketId: Long,
    val position: Int,
)

@Entity(tableName = "folder_views")
data class FolderViewEntity(
    @PrimaryKey @ColumnInfo(name = "bucket_id") val bucketId: Long,
    @ColumnInfo(name = "sort_key") val sortKey: String? = null,
    @ColumnInfo(name = "sort_descending") val sortDescending: Boolean? = null,
    val grouping: String? = null,
    val columns: Int? = null,
)

@Entity(tableName = "vault_folders")
data class VaultFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "0") val encrypted: Boolean = false,
)

@Entity(
    tableName = "vault_media",
    foreignKeys = [ForeignKey(VaultFolderEntity::class, ["id"], ["folder_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("folder_id")],
)
data class VaultMediumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "folder_id") val folderId: Long,
    val file: String,
    val name: String,
    @ColumnInfo(name = "original_path") val originalPath: String,
    val mime: String,
    val type: Int,
    val size: Long,
    @ColumnInfo(name = "date_taken") val dateTaken: Long,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(defaultValue = "0") val encrypted: Boolean = false,
)

data class VaultFolderRow(
    val id: Long,
    val name: String,
    val encrypted: Boolean,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "cover_file") val coverFile: String?,
    @ColumnInfo(name = "cover_mime") val coverMime: String?,
)

@Entity(tableName = "favorites")
data class FavoriteEntity(@PrimaryKey val path: String)

data class FolderRow(
    @ColumnInfo(name = "bucket_id") val bucketId: Long,
    @ColumnInfo(name = "bucket_name") val bucketName: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    val size: Long,
    @ColumnInfo(name = "date_taken") val dateTaken: Long,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "cover_id") val coverId: Long,
    @ColumnInfo(name = "cover_type") val coverType: Int,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    val volume: String,
)

data class FolderNameRow(
    @ColumnInfo(name = "bucket_id") val bucketId: Long,
    @ColumnInfo(name = "bucket_name") val bucketName: String,
    @ColumnInfo(name = "relative_path") val relativePath: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
)
