package app.simplifymy.gallery.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import app.simplifymy.gallery.core.model.PRIMARY_VOLUME
import app.simplifymy.gallery.core.model.Place
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

private const val STORAGE = "com.android.externalstorage.documents"

@Singleton
class FolderAccess @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver

    fun treeFor(place: Place): Uri? =
        resolver.persistedUriPermissions.firstOrNull { it.isWritePermission && it.uri.opens(place) }?.uri

    fun pickerStart(place: Place): Uri = DocumentsContract.buildDocumentUri(STORAGE, place.documentId)

    fun volumeLabel(volume: String): String? =
        if (volume == PRIMARY_VOLUME) null
        else context.getSystemService(StorageManager::class.java).storageVolumes
            .firstOrNull { it.mediaStoreVolumeName == volume }?.getDescription(context) ?: volume

    fun keep(tree: Uri, place: Place): Boolean {
        if (!tree.opens(place)) return false
        resolver.takePersistableUriPermission(
            tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        return true
    }
}

private fun Uri.opens(place: Place): Boolean =
    authority == STORAGE &&
        runCatching { DocumentsContract.getTreeDocumentId(this) }.getOrNull().equals(place.documentId, ignoreCase = true)

private val Place.documentId: String
    get() = "${if (volume == PRIMARY_VOLUME) "primary" else volume.uppercase(Locale.ROOT)}:${path.trimEnd('/')}"
