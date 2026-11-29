package app.simplifymy.gallery.core.vault

import android.content.Context
import android.net.Uri
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.database.MediaDao
import app.simplifymy.gallery.core.database.VaultDao
import app.simplifymy.gallery.core.database.VaultFolderEntity
import app.simplifymy.gallery.core.database.VaultMediumEntity
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class VaultFolder(val id: Long, val name: String, val itemCount: Int, val cover: Uri?)

data class Hidden(val medium: Medium, val vaultId: Long)

@Singleton
class VaultStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vault: VaultDao,
    private val media: MediaDao,
    private val writer: MediaWriter,
) {
    private val dir get() = File(context.noBackupFilesDir, "vault").apply { mkdirs() }

    val folders: Flow<List<VaultFolder>> = vault.folders().map { rows ->
        rows.map { VaultFolder(it.id, it.name, it.itemCount, it.coverFile?.let(::uriOf)) }
    }

    fun media(folderId: Long): Flow<List<Medium>> = vault.media(folderId).map { rows -> rows.map { it.toMedium() } }

    suspend fun hide(items: List<Medium>, folderOf: (Medium) -> String): List<Hidden> = withContext(Dispatchers.IO) {
        val folders = HashMap<String, Long>()
        items.mapNotNull { medium ->
            val name = folderOf(medium)
            val folderId = folders.getOrPut(name) { vault.folderId(name) ?: vault.insert(VaultFolderEntity(name = name)) }
            copyIn(medium, folderId)?.let { Hidden(medium, it) }
        }
    }

    suspend fun discard(ids: List<Long>) = withContext(Dispatchers.IO) {
        vault.media(ids).forEach { File(dir, it.file).delete() }
        vault.delete(ids)
        vault.deleteEmptyFolders()
    }

    suspend fun restore(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        val restored = vault.media(ids).filter {
            writer.restore(File(dir, it.file), MediaType.entries[it.type], it.name, it.mime, it.originalPath, it.dateTaken)
        }
        discard(restored.map(VaultMediumEntity::id))
        restored.size
    }

    private suspend fun copyIn(medium: Medium, folderId: Long): Long? {
        val source = media.medium(medium.id) ?: return null
        val mime = context.contentResolver.getType(medium.uri) ?: return null
        val file = File(dir, UUID.randomUUID().toString() + medium.name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" })
        val copied = runCatching {
            context.contentResolver.openInputStream(medium.uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
        }.getOrNull()
        if (copied == null || copied <= 0L) {
            file.delete()
            return null
        }
        return vault.insert(
            VaultMediumEntity(
                folderId = folderId,
                file = file.name,
                name = medium.name,
                originalPath = source.relativePath,
                mime = mime,
                type = medium.type.ordinal,
                size = copied,
                dateTaken = medium.dateTaken,
                durationMs = medium.durationMs,
            )
        )
    }

    private fun uriOf(file: String): Uri = Uri.fromFile(File(dir, file))

    private fun VaultMediumEntity.toMedium() = Medium(
        id = id,
        name = name,
        bucketId = folderId,
        dateTaken = dateTaken,
        dateModified = dateTaken,
        size = size,
        type = MediaType.entries[type],
        durationMs = durationMs,
        isFavorite = false,
        uri = uriOf(file),
    )
}
