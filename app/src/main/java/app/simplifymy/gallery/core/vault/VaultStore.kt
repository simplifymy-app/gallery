package app.simplifymy.gallery.core.vault

import android.content.Context
import android.net.Uri
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.database.GalleryDatabase
import app.simplifymy.gallery.core.database.MediaDao
import app.simplifymy.gallery.core.database.VaultDao
import app.simplifymy.gallery.core.database.VaultFolderEntity
import app.simplifymy.gallery.core.database.VaultMediumEntity
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

data class VaultFolder(val id: Long, val name: String, val itemCount: Int, val cover: Uri?)

data class Hidden(val medium: Medium, val vaultId: Long)

data class Conversion(val done: Int, val total: Int, val encrypting: Boolean, val failed: Boolean = false)

class VaultItem(
    val folder: String,
    val name: String,
    val originalPath: String,
    val mime: String,
    val type: Int,
    val size: Long,
    val dateTaken: Long,
    val durationMs: Long,
)

private const val FOLDER = "folder"
private const val NAME = "name"
private const val PATH = "path"

@Singleton
class VaultStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: GalleryDatabase,
    private val vault: VaultDao,
    private val media: MediaDao,
    private val writer: MediaWriter,
    private val files: VaultFiles,
    private val lock: VaultLock,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val changes = Mutex()
    private val _conversion = MutableStateFlow<Conversion?>(null)
    private var converting: Job? = null

    val conversion: StateFlow<Conversion?> = _conversion.asStateFlow()

    val folders: Flow<List<VaultFolder>> = combine(vault.folders(), lock.cipher) { rows, cipher ->
        if (cipher == null && rows.any { it.encrypted }) return@combine null
        rows.mapNotNull { row ->
            val name = readable(row.name, row.encrypted, FOLDER, cipher) ?: return@mapNotNull null
            VaultFolder(row.id, name, row.itemCount, row.coverFile?.let { files.uriOf(it, row.coverMime) })
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, VaultFolder::name))
    }.filterNotNull()

    fun media(folderId: Long): Flow<List<Medium>> = combine(vault.media(folderId), lock.cipher) { rows, cipher ->
        if (cipher == null && rows.any { it.encrypted }) return@combine null
        rows.mapNotNull { row -> readable(row.name, row.encrypted, NAME, cipher)?.let { row.toMedium(it) } }
    }.filterNotNull()

    fun countAfter(id: Long): Flow<Int> = vault.countAfter(id)

    suspend fun hide(items: List<Medium>, folderOf: (Medium) -> String): List<Hidden> = withContext(Dispatchers.IO) {
        val encrypts = lock.config.value?.encrypts == true
        val cipher = lock.cipher.value
        if (encrypts && cipher == null) return@withContext emptyList()
        items.mapNotNull { medium ->
            val source = media.medium(medium.id) ?: return@mapNotNull null
            val mime = context.contentResolver.getType(medium.uri) ?: return@mapNotNull null
            val item = VaultItem(
                folderOf(medium), medium.name, source.relativePath, mime, medium.type.ordinal, medium.size, medium.dateTaken, medium.durationMs,
            )
            add(item, cipher.takeIf { encrypts }) { context.contentResolver.openInputStream(medium.uri) }?.let { Hidden(medium, it) }
        }
    }

    suspend fun forgetOriginals() = withContext(Dispatchers.IO) {
        if (lock.config.value?.encrypts == true) database.wipeDeleted()
    }

    suspend fun add(item: VaultItem, cipher: VaultCipher?, open: () -> InputStream?): Long? = changes.withLock {
        val written = files.write(item.name.substringAfterLast('.', ""), cipher, open = open) ?: return null
        vault.insert(
            VaultMediumEntity(
                folderId = folderFor(item.folder, cipher),
                file = written.name,
                name = item.name,
                originalPath = item.originalPath,
                mime = item.mime,
                type = item.type,
                size = written.size,
                dateTaken = item.dateTaken,
                durationMs = item.durationMs,
            ).sealed(cipher)
        )
    }

    private suspend fun folderFor(name: String, cipher: VaultCipher?): Long {
        val known = vault.allFolders().firstOrNull { readable(it.name, it.encrypted, FOLDER, lock.cipher.value ?: cipher) == name }
        return known?.id ?: vault.insert(VaultFolderEntity(name = cipher?.seal(name, FOLDER) ?: name, encrypted = cipher != null))
    }

    suspend fun discard(ids: List<Long>) = withContext(Dispatchers.IO) {
        changes.withLock {
            vault.media(ids).forEach { files.file(it.file).delete() }
            vault.delete(ids)
            vault.deleteEmptyFolders()
        }
    }

    suspend fun restore(ids: List<Long>): Int = withContext(Dispatchers.IO) {
        val cipher = lock.cipher.value
        val restored = ids.filter { id ->
            val row = vault.media(listOf(id)).firstOrNull() ?: return@filter false
            val name = readable(row.name, row.encrypted, NAME, cipher) ?: return@filter false
            val path = readable(row.originalPath, row.encrypted, PATH, cipher) ?: return@filter false
            writer.restore({ files.open(row.file, cipher) }, MediaType.entries[row.type], name, row.mime, path, row.dateTaken)
        }
        discard(restored)
        restored.size
    }

    suspend fun items(): List<Triple<Long, VaultItem, () -> InputStream>> = withContext(Dispatchers.IO) {
        val cipher = lock.cipher.value
        val names = vault.allFolders().associate { it.id to readable(it.name, it.encrypted, FOLDER, cipher) }
        vault.allMedia().map { row ->
            val item = VaultItem(
                folder = checkNotNull(names[row.folderId]),
                name = checkNotNull(readable(row.name, row.encrypted, NAME, cipher)),
                originalPath = checkNotNull(readable(row.originalPath, row.encrypted, PATH, cipher)),
                mime = row.mime, type = row.type, size = row.size, dateTaken = row.dateTaken, durationMs = row.durationMs,
            )
            Triple(row.id, item) {
                val current = vault.fileOf(row.id) ?: error("Gone.")
                files.open(current, cipher)
            }
        }
    }

    fun convert() {
        if (converting?.isActive == true) return
        val config = lock.config.value ?: return
        val cipher = lock.cipher.value ?: return
        converting = scope.launch {
            val encrypt = config.encrypts == true
            val target = cipher.takeIf { encrypt }
            changes.withLock { files.clearLeftovers(vault.allMedia()) }
            vault.allFolders().filter { it.encrypted != encrypt }.forEach { folder ->
                val name = readable(folder.name, folder.encrypted, FOLDER, cipher) ?: return@forEach
                vault.update(folder.copy(name = target?.seal(name, FOLDER) ?: name, encrypted = encrypt))
            }
            val pending = vault.allMedia().filter { it.encrypted != encrypt }.map(VaultMediumEntity::id)
            var failed = false
            pending.forEachIndexed { index, id ->
                _conversion.value = Conversion(index, pending.size, encrypt)
                if (!changes.withLock { convert(id, cipher, target) }) failed = true
            }
            if (encrypt && pending.isNotEmpty()) database.wipeDeleted()
            _conversion.value = if (failed) Conversion(0, pending.size, encrypt, failed = true) else null
            if (!encrypt && !failed) changes.withLock {
                val left = vault.allMedia().any { it.encrypted } || vault.allFolders().any { it.encrypted }
                if (!left && lock.config.value?.encrypts == false) lock.dropKey()
            }
        }
        converting?.invokeOnCompletion { if (lock.config.value?.encrypts != config.encrypts) scope.launch { convert() } }
    }

    private suspend fun convert(id: Long, cipher: VaultCipher, target: VaultCipher?): Boolean {
        val row = vault.media(listOf(id)).firstOrNull() ?: return true
        val plain = row.copy(
            name = readable(row.name, row.encrypted, NAME, cipher) ?: return false,
            originalPath = readable(row.originalPath, row.encrypted, PATH, cipher) ?: return false,
            encrypted = false,
        )
        val written = files.write(plain.name.substringAfterLast('.', ""), target, row.file.id) { files.open(row.file, cipher) } ?: return false
        vault.update(plain.copy(file = written.name).sealed(target))
        files.file(row.file).delete()
        return true
    }

    private fun VaultMediumEntity.sealed(cipher: VaultCipher?) =
        if (cipher == null) this else copy(name = cipher.seal(name, NAME), originalPath = cipher.seal(originalPath, PATH), encrypted = true)

    private fun readable(text: String, encrypted: Boolean, label: String, cipher: VaultCipher?): String? =
        if (!encrypted) text else cipher?.let { runCatching { it.open(text, label) }.getOrNull() }

    private fun VaultMediumEntity.toMedium(realName: String) = Medium(
        id = id,
        name = realName,
        bucketId = folderId,
        dateTaken = dateTaken,
        dateModified = dateTaken,
        size = size,
        type = MediaType.entries[type],
        durationMs = durationMs,
        isFavorite = false,
        uri = files.uriOf(file, mime),
    )
}
