package app.simplifymy.gallery.core.backup

import app.simplifymy.gallery.core.database.FolderViewEntity
import app.simplifymy.gallery.core.database.IgnoredFolderEntity
import app.simplifymy.gallery.core.settings.SettingsSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val BACKUP_APP = "app.simplifymy.gallery"
const val BACKUP_FORMAT = 1

@Serializable
data class Backup(
    val app: String,
    val format: Int,
    val settings: SettingsSnapshot = SettingsSnapshot(),
    val favorites: List<String> = emptyList(),
    val ignoredFolders: List<IgnoredFolder> = emptyList(),
    val ignoredRoots: List<String> = emptyList(),
    val pinnedFolders: List<Long> = emptyList(),
    val folderViews: List<FolderViewBackup> = emptyList(),
    val folderOrder: List<Long> = emptyList(),
)

@Serializable
data class IgnoredFolder(val bucketId: Long, val name: String)

@Serializable
data class FolderViewBackup(
    val bucketId: Long,
    val sortKey: String? = null,
    val sortDescending: Boolean? = null,
    val grouping: String? = null,
    val columns: Int? = null,
)

private val json = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

fun encodeBackup(backup: Backup): String = json.encodeToString(Backup.serializer(), backup)

fun decodeBackup(text: String): Backup? =
    runCatching { json.decodeFromString(Backup.serializer(), text) }
        .getOrNull()
        ?.takeIf { it.app == BACKUP_APP && it.format in 1..BACKUP_FORMAT }

fun IgnoredFolderEntity.toBackup() = IgnoredFolder(bucketId, name)
fun IgnoredFolder.toEntity() = IgnoredFolderEntity(bucketId, name)
fun FolderViewEntity.toBackup() = FolderViewBackup(bucketId, sortKey, sortDescending, grouping, columns)
fun FolderViewBackup.toEntity() = FolderViewEntity(bucketId, sortKey, sortDescending, grouping, columns)
