package app.simplifymy.gallery.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val STORAGE = "com.android.externalstorage.documents"

@Singleton
class FolderAccess @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    fun treeFor(folder: String): Uri? =
        resolver.persistedUriPermissions.firstOrNull { it.isWritePermission && it.uri.opens(folder) }?.uri

    fun pickerStart(folder: String): Uri =
        DocumentsContract.buildDocumentUri(STORAGE, "primary:${folder.trimEnd('/')}")

    fun keep(tree: Uri, folder: String): Boolean {
        if (!tree.opens(folder)) return false
        resolver.takePersistableUriPermission(
            tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        return true
    }
}

private fun Uri.opens(folder: String): Boolean =
    authority == STORAGE &&
        runCatching { DocumentsContract.getTreeDocumentId(this) }.getOrNull()?.substringAfter(':') == folder.trimEnd('/')
