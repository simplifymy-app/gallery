package app.simplifymy.gallery.feature.files

import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.simplifymy.gallery.core.data.FolderAccess
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.model.FolderEntry
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FileActionsViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val writer: MediaWriter,
    private val access: FolderAccess,
) : ViewModel() {

    val folders: StateFlow<List<FolderEntry>> =
        repository.visibleFolderEntries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun writeRequest(media: List<Medium>): IntentSender = writer.writeRequest(media)

    fun hasAccess(folder: String): Boolean = access.treeFor(folder) != null

    fun pickerStart(folder: String): Uri = access.pickerStart(folder)

    fun keepAccess(tree: Uri, folder: String): Boolean = access.keep(tree, folder)

    fun copy(media: List<Medium>, folder: String, onDone: (Boolean) -> Unit) =
        perform(onDone) { repository.copy(media, folder) == media.size }

    fun move(media: List<Medium>, folder: String, onDone: (Boolean) -> Unit) =
        perform(onDone) { repository.move(media, folder) == media.size }

    fun rename(medium: Medium, name: String, onDone: (Boolean) -> Unit) =
        perform(onDone) { repository.rename(medium, name) }

    private fun perform(onDone: (Boolean) -> Unit, work: suspend () -> Boolean) =
        viewModelScope.launch { onDone(work()) }
}

data class Destination(val folder: FolderEntry, val needsAccess: Boolean)

enum class FolderReach { MediaStore, UserGrant }

fun destinationsFor(
    media: List<Medium>,
    folders: List<FolderEntry>,
    hasAccess: (String) -> Boolean,
): List<Destination> =
    folders.mapNotNull { folder ->
        if (folder.path.isEmpty() || media.none { it.bucketId != folder.bucketId }) return@mapNotNull null
        when (reachOf(folder.path, media.map(Medium::type))) {
            FolderReach.MediaStore -> Destination(folder, needsAccess = false)
            FolderReach.UserGrant -> Destination(folder, needsAccess = !hasAccess(folder.path))
            null -> null
        }
    }

fun reachOf(path: String, types: List<MediaType>): FolderReach? {
    val root = path.substringBefore('/')
    return when {
        types.all { root in rootsFor(it) } -> FolderReach.MediaStore
        root.isNotEmpty() && root != "Android" && path.trimEnd('/') != "Download" -> FolderReach.UserGrant
        else -> null
    }
}

fun newFolderPath(name: String) = "Pictures/${name.trim()}/"

fun isValidName(name: String) = name.isNotBlank() && name.none { it in "/\\:*?\"<>|" } && name.trim() !in setOf(".", "..")

private fun rootsFor(type: MediaType) =
    if (type == MediaType.Video) setOf("DCIM", "Movies", "Pictures") else setOf("DCIM", "Pictures")
