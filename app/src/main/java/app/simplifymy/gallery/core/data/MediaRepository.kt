package app.simplifymy.gallery.core.data

import android.net.Uri

import app.simplifymy.gallery.core.database.FavoriteDao
import app.simplifymy.gallery.core.database.FolderOrderDao
import app.simplifymy.gallery.core.database.FolderOrderEntity
import app.simplifymy.gallery.core.database.FolderRow
import app.simplifymy.gallery.core.database.FolderViewDao
import app.simplifymy.gallery.core.database.FolderViewEntity
import app.simplifymy.gallery.core.database.IgnoredFolderDao
import app.simplifymy.gallery.core.database.IgnoredFolderEntity
import app.simplifymy.gallery.core.database.MediaDao
import app.simplifymy.gallery.core.database.MediumEntity
import app.simplifymy.gallery.core.database.PinnedFolderDao
import app.simplifymy.gallery.core.database.PinnedFolderEntity
import app.simplifymy.gallery.core.media.MediaPaths
import app.simplifymy.gallery.core.media.MediaStoreScanner
import app.simplifymy.gallery.core.media.MetadataEdit
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.FolderEntry
import app.simplifymy.gallery.core.model.FolderView
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.Place
import app.simplifymy.gallery.core.model.RECENT_BUCKET_ID
import app.simplifymy.gallery.core.model.SortKey
import app.simplifymy.gallery.core.model.TrashedMedium
import app.simplifymy.gallery.core.model.Sorting
import app.simplifymy.gallery.core.model.ignoredRoots
import app.simplifymy.gallery.core.model.mediaUri
import app.simplifymy.gallery.core.model.mergedOrder
import app.simplifymy.gallery.core.model.renamedFolderPath
import app.simplifymy.gallery.core.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepository @Inject constructor(
    private val media: MediaDao,
    private val favorites: FavoriteDao,
    private val ignored: IgnoredFolderDao,
    private val pinned: PinnedFolderDao,
    private val views: FolderViewDao,
    private val order: FolderOrderDao,
    private val scanner: MediaStoreScanner,
    private val paths: MediaPaths,
    private val writer: MediaWriter,
    private val access: FolderAccess,
    private val settings: SettingsRepository,
) {

    val changes: Flow<Unit> = scanner.changes

    val trash: Flow<List<TrashedMedium>> = changes.onStart { emit(Unit) }.map {
        scanner.scanTrash()
            .map { TrashedMedium(it.medium.toMedium(false), it.expiresAt) }
            .sortedByDescending(TrashedMedium::expiresAt)
    }

    fun folders(filter: MediaFilter): Flow<List<Folder>> =
        combine(media.folders(filter.types), pinned.ids()) { rows, pins ->
            val pinnedIds = pins.toHashSet()
            rows.map { it.toFolder(it.bucketId in pinnedIds) }
        }

    val folderOrder: Flow<List<Long>> = order.ids()

    suspend fun arrangeFolders(shown: List<Long>) = order.replaceAll(mergedOrder(order.ids().first(), shown))

    val folderEntries: Flow<List<FolderEntry>> =
        combine(media.allFolders(), ignored.all()) { rows, hidden ->
            val present = rows.map { FolderEntry(it.bucketId, it.bucketName, it.relativePath, it.itemCount) }
            val known = present.map(FolderEntry::bucketId).toHashSet()
            (present + hidden.filter { it.bucketId !in known }.map { FolderEntry(it.bucketId, it.name, "", 0) })
                .sortedBy { it.name.lowercase() }
        }

    suspend fun setIgnoredFolders(folders: List<FolderEntry>, ignoredIds: Set<Long>) =
        ignored.replaceAll(
            folders.filter { it.bucketId in ignoredIds }.map { IgnoredFolderEntity(it.bucketId, it.name) },
        ) { saved -> ignoredRoots(folders, ignoredIds, saved) }

    fun isPinned(bucketId: Long): Flow<Boolean> = pinned.ids().map { bucketId in it }

    suspend fun setPinned(bucketIds: List<Long>, pin: Boolean) =
        if (pin) pinned.addAll(bucketIds.map(::PinnedFolderEntity)) else pinned.removeAll(bucketIds)

    fun folderView(bucketId: Long): Flow<FolderView> = views.observe(bucketId).map { it?.toFolderView() ?: FolderView() }

    suspend fun setFolderSorting(bucketId: Long, sorting: Sorting) =
        views.update(bucketId) { it.copy(sortKey = sorting.key.name, sortDescending = sorting.descending) }

    suspend fun setFolderGrouping(bucketId: Long, grouping: Grouping) = views.update(bucketId) { it.copy(grouping = grouping.name) }

    suspend fun setFolderColumns(bucketId: Long, columns: Int) = views.update(bucketId) { it.copy(columns = columns) }

    suspend fun resetFolderView(bucketId: Long) = views.delete(bucketId)

    fun mediaIn(bucketId: Long, filter: MediaFilter): Flow<List<Medium>> =
        (if (bucketId == RECENT_BUCKET_ID) media.recent(filter.types) else media.mediaIn(bucketId, filter.types)).withFavorites()

    fun search(query: String, filter: MediaFilter): Flow<List<Medium>> = media.search(query, filter.types).withFavorites()

    private fun Flow<List<MediumEntity>>.withFavorites(): Flow<List<Medium>> =
        combine(this, favorites.paths()) { items, favPaths ->
            val favs = favPaths.toHashSet()
            items.map { it.toMedium(it.path in favs) }
        }

    val ignoredFolders: Flow<List<IgnoredFolderEntity>> = ignored.all()

    suspend fun ignoreFolder(bucketId: Long, name: String) =
        ignored.add(IgnoredFolderEntity(bucketId, name))

    suspend fun ignoreFolders(folders: List<Folder>) =
        folders.forEach { ignored.add(IgnoredFolderEntity(it.bucketId, it.name)) }

    suspend fun medium(id: Long): Medium? = media.medium(id)?.toMedium(false)

    suspend fun locate(uri: Uri): Medium? {
        val id = scanner.mediaIdOf(uri) ?: return null
        return medium(id) ?: run {
            sync()
            medium(id)
        }
    }

    suspend fun mediaForFolders(bucketIds: List<Long>, filter: MediaFilter = MediaFilter.All): List<Medium> =
        media.mediaForFolders(bucketIds, filter.types).map { it.toMedium(false) }

    suspend fun favorites(): List<Medium> = media.favorites().map { it.toMedium(true) }

    suspend fun sync() {
        val items = scanner.scan()
        ignored.ignoreInsideRoots(items)
        media.replaceAll(items)
    }

    suspend fun stillPresent(items: List<Medium>): List<Medium> = scanner.present(items)

    suspend fun forget(items: List<Medium>) = items.map(Medium::id).chunked(500).forEach { media.removeIds(it) }

    suspend fun rescan(bucketIds: Set<Long>) {
        withTimeoutOrNull(RESCAN_TIMEOUT) { scanner.rescan(paths.folders(bucketIds)) }
        sync()
    }

    suspend fun copy(items: List<Medium>, place: Place): Int {
        val tree = access.treeFor(place)
        return items.count { if (tree != null) writer.copyInto(it, tree) else writer.copy(it, place) }
    }

    suspend fun move(items: List<Medium>, place: Place): Int {
        val tree = access.treeFor(place)
        return items.count { medium ->
            relocate(medium, { _, name -> place.path + name }) {
                if (tree != null) writer.moveInto(medium, tree) else writer.move(medium, place)
            }
        }
    }

    suspend fun renamedFolderPath(bucketId: Long, name: String): String? =
        media.relativePathOf(bucketId)?.let { renamedFolderPath(it, name) }

    suspend fun mediaInside(bucketId: Long): List<Medium> {
        val path = media.relativePathOf(bucketId) ?: return emptyList()
        val volume = media.volumeOf(bucketId) ?: return emptyList()
        val favoritePaths = favorites.paths().first().toHashSet()
        return media.mediaInside(path, volume).map { it.toMedium(it.path in favoritePaths) }
    }

    suspend fun renameFolder(bucketId: Long, items: List<Medium>, target: String): Long? {
        val source = media.relativePathOf(bucketId) ?: return null
        val volume = media.volumeOf(bucketId) ?: return null
        val folders = items.groupBy(Medium::bucketId).mapNotNull { (id, content) ->
            media.relativePathOf(id)?.let { MovedFolder(id, content, target + it.removePrefix(source)) }
        }
        val emptied = paths.foldersInside(bucketId, folders.map(MovedFolder::bucketId))
        val moved = folders.filter { move(it.items, Place(it.target, volume)) == it.items.size }
        val complete = moved.size == folders.size
        if (complete) {
            ignored.moveRoots(source, target)
            paths.removeEmpty(emptied)
        }
        sync()
        folders.forEach { folder ->
            media.bucketIdOf(folder.target, volume)?.let { carryChoices(folder.bucketId, it, keepOld = folder !in moved) }
        }
        return media.bucketIdOf(target, volume).takeIf { complete }
    }

    private suspend fun carryChoices(from: Long, to: Long, keepOld: Boolean) {
        if (from == to) return
        val wasPinned = from in pinned.ids().first()
        val wasIgnored = ignored.get(from)
        val view = views.get(from)
        val position = order.positionOf(from)
        if (wasPinned) pinned.addAll(listOf(PinnedFolderEntity(to)))
        if (wasIgnored != null) ignored.add(wasIgnored.copy(bucketId = to))
        if (view != null) views.upsert(view.copy(bucketId = to))
        if (position != null) order.upsert(FolderOrderEntity(to, position))
        if (keepOld) return
        pinned.removeAll(listOf(from))
        ignored.remove(from)
        views.delete(from)
        order.remove(from)
        if (settings.settings.first().startFolder == from) settings.setStartFolder(to)
    }

    suspend fun rename(medium: Medium, name: String): Boolean =
        relocate(medium, { path, saved -> path.substringBeforeLast('/', "") + "/" + saved }) { writer.rename(medium, name) }

    suspend fun editMetadata(medium: Medium, edit: MetadataEdit): Boolean {
        if (!writer.writeMetadata(medium, edit)) return false
        scanner.rescan(paths.absolute(listOf(medium)))
        sync()
        return true
    }

    private suspend fun relocate(medium: Medium, target: (String, String) -> String, write: suspend () -> String?): Boolean {
        val path = media.pathOf(medium.id)
        val name = write() ?: return false
        if (medium.isFavorite && path != null) {
            favorites.remove(path)
            favorites.add(target(path, name))
        }
        return true
    }

    suspend fun setFavorite(medium: Medium, favorite: Boolean) {
        val path = media.pathOf(medium.id) ?: return
        if (favorite) favorites.add(path) else favorites.remove(path)
    }
}

private class MovedFolder(val bucketId: Long, val items: List<Medium>, val target: String)

private val RESCAN_TIMEOUT = 10.seconds

private val MediumEntity.path: String get() = relativePath + name

private fun MediumEntity.toMedium(isFavorite: Boolean) = Medium(
    id = id,
    name = name,
    bucketId = bucketId,
    dateTaken = dateTaken,
    dateModified = dateModified,
    size = size,
    type = MediaType.entries[type],
    durationMs = durationMs,
    isFavorite = isFavorite,
)

private fun FolderViewEntity.toFolderView() = FolderView(
    sorting = SortKey.entries.firstOrNull { it.name == sortKey }?.let { Sorting(it, sortDescending ?: true) },
    grouping = Grouping.entries.firstOrNull { it.name == grouping },
    columns = columns,
)

private fun FolderRow.toFolder(isPinned: Boolean) = Folder(
    bucketId = bucketId,
    name = bucketName,
    itemCount = itemCount,
    size = size,
    dateTaken = dateTaken,
    dateModified = dateModified,
    coverId = coverId,
    coverType = coverType,
    isPinned = isPinned,
    path = relativePath,
    volume = volume,
)
