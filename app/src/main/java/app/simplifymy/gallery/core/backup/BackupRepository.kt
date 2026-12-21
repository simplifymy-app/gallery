package app.simplifymy.gallery.core.backup

import android.content.Context
import android.net.Uri
import app.simplifymy.gallery.core.database.BackupDao
import app.simplifymy.gallery.core.database.FavoriteEntity
import app.simplifymy.gallery.core.database.IgnoredRootEntity
import app.simplifymy.gallery.core.database.PinnedFolderEntity
import app.simplifymy.gallery.core.settings.AppIconManager
import app.simplifymy.gallery.core.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val dao: BackupDao,
    private val appIcons: AppIconManager,
) {

    suspend fun export(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val backup = Backup(
                app = BACKUP_APP,
                format = BACKUP_FORMAT,
                settings = settings.snapshot(),
                favorites = dao.favorites().map(FavoriteEntity::path),
                ignoredFolders = dao.ignoredFolders().map { it.toBackup() },
                ignoredRoots = dao.ignoredRoots(),
                pinnedFolders = dao.pinnedFolders().map(PinnedFolderEntity::bucketId),
                folderViews = dao.folderViews().map { it.toBackup() },
                folderOrder = dao.folderOrder(),
            )
            context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(encodeBackup(backup)) }
        }.isSuccess
    }

    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val backup = runCatching { readText(uri) }.getOrNull()?.let(::decodeBackup) ?: return@withContext false
        settings.restore(backup.settings)
        dao.replaceAll(
            favorites = backup.favorites.map(::FavoriteEntity),
            ignoredFolders = backup.ignoredFolders.map { it.toEntity() },
            ignoredRoots = backup.ignoredRoots.map(::IgnoredRootEntity),
            pinnedFolders = backup.pinnedFolders.map(::PinnedFolderEntity),
            folderViews = backup.folderViews.map { it.toEntity() },
            folderOrder = backup.folderOrder,
        )
        appIcons.request(settings.settings.first().appIcon)
        true
    }

    private fun readText(uri: Uri): String =
        context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
}
