package app.simplifymy.gallery.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {

    @Query(
        """
        SELECT m.bucket_id, MIN(m.bucket_name) AS bucket_name, COUNT(*) AS item_count, SUM(m.size) AS size,
               MAX(m.date_taken) AS date_taken, MAX(m.date_modified) AS date_modified,
               (SELECT c.id FROM media c WHERE c.bucket_id = m.bucket_id AND c.type IN (:types)
                ORDER BY c.date_taken DESC LIMIT 1) AS cover_id,
               (SELECT c.type FROM media c WHERE c.bucket_id = m.bucket_id AND c.type IN (:types)
                ORDER BY c.date_taken DESC LIMIT 1) AS cover_type,
               MIN(m.relative_path) AS relative_path, MIN(m.volume) AS volume
        FROM media m
        WHERE m.type IN (:types)
          AND m.bucket_id NOT IN (SELECT bucket_id FROM ignored_folders)
        GROUP BY m.bucket_id
        """
    )
    fun folders(types: List<Int>): Flow<List<FolderRow>>

    @Query(
        """
        SELECT bucket_id, MIN(bucket_name) AS bucket_name, MIN(relative_path) AS relative_path, COUNT(*) AS item_count
        FROM media GROUP BY bucket_id ORDER BY bucket_name COLLATE NOCASE
        """
    )
    fun allFolders(): Flow<List<FolderNameRow>>

    @Query("SELECT * FROM media WHERE bucket_id = :bucketId AND type IN (:types)")
    fun mediaIn(bucketId: Long, types: List<Int>): Flow<List<MediumEntity>>

    @Query("SELECT * FROM media WHERE type IN (:types) AND bucket_id NOT IN (SELECT bucket_id FROM ignored_folders)")
    fun recent(types: List<Int>): Flow<List<MediumEntity>>

    @Query(
        """
        SELECT * FROM media
        WHERE name LIKE '%' || :query || '%' AND type IN (:types)
          AND bucket_id NOT IN (SELECT bucket_id FROM ignored_folders)
        ORDER BY date_taken DESC LIMIT 300
        """
    )
    fun search(query: String, types: List<Int>): Flow<List<MediumEntity>>

    @Query("SELECT * FROM media WHERE bucket_id IN (:bucketIds) AND type IN (:types)")
    suspend fun mediaForFolders(bucketIds: List<Long>, types: List<Int>): List<MediumEntity>

    @Query("SELECT * FROM media WHERE volume = :volume AND substr(relative_path, 1, length(:path)) = :path")
    suspend fun mediaInside(path: String, volume: String): List<MediumEntity>

    @Query("SELECT m.* FROM media m JOIN favorites f ON f.path = m.relative_path || m.name")
    suspend fun favorites(): List<MediumEntity>

    @Query("SELECT * FROM media WHERE id = :id")
    suspend fun medium(id: Long): MediumEntity?

    @Query("SELECT relative_path || name FROM media WHERE id = :id")
    suspend fun pathOf(id: Long): String?

    @Query("SELECT relative_path FROM media WHERE bucket_id = :bucketId LIMIT 1")
    suspend fun relativePathOf(bucketId: Long): String?

    @Query("SELECT volume FROM media WHERE bucket_id = :bucketId LIMIT 1")
    suspend fun volumeOf(bucketId: Long): String?

    @Query("SELECT bucket_id FROM media WHERE relative_path = :relativePath AND volume = :volume LIMIT 1")
    suspend fun bucketIdOf(relativePath: String, volume: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<MediumEntity>)

    @Query("DELETE FROM media")
    suspend fun clear()

    @Transaction
    suspend fun replaceAll(items: List<MediumEntity>) {
        clear()
        insertAll(items)
    }

    @Query("DELETE FROM media WHERE id IN (:ids)")
    suspend fun removeIds(ids: List<Long>)
}

@Dao
interface IgnoredFolderDao {
    @Query("SELECT * FROM ignored_folders ORDER BY name COLLATE NOCASE")
    fun all(): Flow<List<IgnoredFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(folder: IgnoredFolderEntity)

    @Query("DELETE FROM ignored_folders")
    suspend fun clear()

    @Query("SELECT * FROM ignored_folders WHERE bucket_id = :bucketId")
    suspend fun get(bucketId: Long): IgnoredFolderEntity?

    @Query("DELETE FROM ignored_folders WHERE bucket_id = :bucketId")
    suspend fun remove(bucketId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addAll(folders: List<IgnoredFolderEntity>)

    @Query("SELECT bucket_id FROM ignored_folders")
    suspend fun ids(): List<Long>

    @Query("SELECT path FROM ignored_roots")
    suspend fun roots(): List<String>

    @Query("DELETE FROM ignored_roots")
    suspend fun clearRoots()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addRoots(roots: List<IgnoredRootEntity>)

    @Transaction
    suspend fun replaceAll(folders: List<IgnoredFolderEntity>, rootsFrom: (List<String>) -> List<String>) {
        val roots = rootsFrom(roots())
        clear()
        addAll(folders)
        clearRoots()
        addRoots(roots.map(::IgnoredRootEntity))
    }

    @Transaction
    suspend fun moveRoots(source: String, target: String) {
        val moved = roots().map { if (it.startsWith(source)) target + it.removePrefix(source) else it }
        clearRoots()
        addRoots(moved.distinct().map(::IgnoredRootEntity))
    }

    @Transaction
    suspend fun ignoreInsideRoots(items: List<MediumEntity>) {
        val roots = roots()
        if (roots.isEmpty()) return
        val known = ids().toHashSet()
        val inherited = items.distinctBy(MediumEntity::bucketId)
            .filter { item -> item.bucketId !in known && roots.any(item.relativePath::startsWith) }
        if (inherited.isNotEmpty()) addAll(inherited.map { IgnoredFolderEntity(it.bucketId, it.bucketName) })
    }
}

@Dao
interface PinnedFolderDao {
    @Query("SELECT bucket_id FROM pinned_folders")
    fun ids(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addAll(folders: List<PinnedFolderEntity>)

    @Query("DELETE FROM pinned_folders WHERE bucket_id IN (:bucketIds)")
    suspend fun removeAll(bucketIds: List<Long>)
}

@Dao
interface FavoriteDao {
    @Query("SELECT path FROM favorites")
    fun paths(): Flow<List<String>>

    @Query("INSERT OR REPLACE INTO favorites(path) VALUES(:path)")
    suspend fun add(path: String)

    @Query("DELETE FROM favorites WHERE path = :path")
    suspend fun remove(path: String)
}

@Dao
interface FolderOrderDao {
    @Query("SELECT bucket_id FROM folder_order ORDER BY position")
    fun ids(): Flow<List<Long>>

    @Query("SELECT position FROM folder_order WHERE bucket_id = :bucketId")
    suspend fun positionOf(bucketId: Long): Int?

    @Upsert
    suspend fun upsert(entry: FolderOrderEntity)

    @Query("DELETE FROM folder_order WHERE bucket_id = :bucketId")
    suspend fun remove(bucketId: Long)

    @Query("DELETE FROM folder_order")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<FolderOrderEntity>)

    @Transaction
    suspend fun replaceAll(bucketIds: List<Long>) {
        clear()
        insertAll(bucketIds.mapIndexed { position, id -> FolderOrderEntity(id, position) })
    }
}

@Dao
interface FolderViewDao {
    @Query("SELECT * FROM folder_views WHERE bucket_id = :bucketId")
    fun observe(bucketId: Long): Flow<FolderViewEntity?>

    @Query("SELECT * FROM folder_views WHERE bucket_id = :bucketId")
    suspend fun get(bucketId: Long): FolderViewEntity?

    @Upsert
    suspend fun upsert(view: FolderViewEntity)

    @Query("DELETE FROM folder_views WHERE bucket_id = :bucketId")
    suspend fun delete(bucketId: Long)

    @Transaction
    suspend fun update(bucketId: Long, change: (FolderViewEntity) -> FolderViewEntity) =
        upsert(change(get(bucketId) ?: FolderViewEntity(bucketId)))
}

@Dao
interface VaultDao {
    @Query(
        """
        SELECT f.id, f.name, f.encrypted, COUNT(m.id) AS item_count,
               (SELECT c.file FROM vault_media c WHERE c.folder_id = f.id ORDER BY c.date_taken DESC LIMIT 1) AS cover_file,
               (SELECT c.mime FROM vault_media c WHERE c.folder_id = f.id ORDER BY c.date_taken DESC LIMIT 1) AS cover_mime
        FROM vault_folders f LEFT JOIN vault_media m ON m.folder_id = f.id
        GROUP BY f.id ORDER BY f.name COLLATE NOCASE
        """
    )
    fun folders(): Flow<List<VaultFolderRow>>

    @Query("SELECT * FROM vault_media WHERE folder_id = :folderId ORDER BY date_taken DESC")
    fun media(folderId: Long): Flow<List<VaultMediumEntity>>

    @Query("SELECT * FROM vault_media WHERE id IN (:ids)")
    suspend fun media(ids: List<Long>): List<VaultMediumEntity>

    @Query("SELECT * FROM vault_media ORDER BY id")
    suspend fun allMedia(): List<VaultMediumEntity>

    @Query("SELECT * FROM vault_folders")
    suspend fun allFolders(): List<VaultFolderEntity>

    @Query("SELECT file FROM vault_media WHERE id = :id")
    fun fileOf(id: Long): String?

    @Query("SELECT COUNT(*) FROM vault_media WHERE id > :id")
    fun countAfter(id: Long): Flow<Int>

    @Update
    suspend fun update(folder: VaultFolderEntity)

    @Update
    suspend fun update(medium: VaultMediumEntity)

    @Insert
    suspend fun insert(folder: VaultFolderEntity): Long

    @Insert
    suspend fun insert(medium: VaultMediumEntity): Long

    @Query("DELETE FROM vault_media WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("DELETE FROM vault_folders WHERE id NOT IN (SELECT folder_id FROM vault_media)")
    suspend fun deleteEmptyFolders()
}

@Dao
interface BackupDao {
    @Query("SELECT * FROM favorites")
    suspend fun favorites(): List<FavoriteEntity>

    @Query("SELECT * FROM ignored_folders")
    suspend fun ignoredFolders(): List<IgnoredFolderEntity>

    @Query("SELECT path FROM ignored_roots")
    suspend fun ignoredRoots(): List<String>

    @Query("SELECT * FROM pinned_folders")
    suspend fun pinnedFolders(): List<PinnedFolderEntity>

    @Query("SELECT * FROM folder_views")
    suspend fun folderViews(): List<FolderViewEntity>

    @Query("SELECT bucket_id FROM folder_order ORDER BY position")
    suspend fun folderOrder(): List<Long>

    @Query("DELETE FROM folder_order")
    suspend fun clearFolderOrder()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolderOrder(items: List<FolderOrderEntity>)

    @Query("DELETE FROM favorites")
    suspend fun clearFavorites()

    @Query("DELETE FROM ignored_folders")
    suspend fun clearIgnoredFolders()

    @Query("DELETE FROM ignored_roots")
    suspend fun clearIgnoredRoots()

    @Query("DELETE FROM pinned_folders")
    suspend fun clearPinnedFolders()

    @Query("DELETE FROM folder_views")
    suspend fun clearFolderViews()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorites(items: List<FavoriteEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIgnoredFolders(items: List<IgnoredFolderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIgnoredRoots(items: List<IgnoredRootEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPinnedFolders(items: List<PinnedFolderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolderViews(items: List<FolderViewEntity>)

    @Transaction
    suspend fun replaceAll(
        favorites: List<FavoriteEntity>,
        ignoredFolders: List<IgnoredFolderEntity>,
        ignoredRoots: List<IgnoredRootEntity>,
        pinnedFolders: List<PinnedFolderEntity>,
        folderViews: List<FolderViewEntity>,
        folderOrder: List<Long>,
    ) {
        clearFavorites()
        clearIgnoredFolders()
        clearIgnoredRoots()
        clearPinnedFolders()
        clearFolderViews()
        clearFolderOrder()
        insertFavorites(favorites)
        insertIgnoredFolders(ignoredFolders)
        insertIgnoredRoots(ignoredRoots)
        insertPinnedFolders(pinnedFolders)
        insertFolderViews(folderViews)
        insertFolderOrder(folderOrder.mapIndexed { position, id -> FolderOrderEntity(id, position) })
    }
}
