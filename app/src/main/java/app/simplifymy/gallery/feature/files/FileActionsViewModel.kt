package app.simplifymy.gallery.feature.files

import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.simplifymy.gallery.core.data.FolderAccess
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.Place
import app.simplifymy.gallery.core.model.arranged
import app.simplifymy.gallery.core.settings.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FileActionsViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val writer: MediaWriter,
    private val access: FolderAccess,
    settings: SettingsRepository,
) : ViewModel() {

    val folders: StateFlow<List<Folder>> =
        combine(repository.folders(MediaFilter.All), repository.folderOrder, settings.settings) { folders, order, config ->
            folders.arranged(config.folderSorting, order)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun writeRequest(media: List<Medium>): IntentSender = writer.writeRequest(media)

    fun hasAccess(place: Place): Boolean = access.treeFor(place) != null

    fun pickerStart(place: Place): Uri = access.pickerStart(place)

    fun volumeLabel(place: Place): String? = access.volumeLabel(place.volume)

    fun keepAccess(tree: Uri, place: Place): Boolean = access.keep(tree, place)

    fun copy(media: List<Medium>, place: Place, onDone: (Boolean) -> Unit) =
        perform(onDone) { repository.copy(media, place) == media.size }

    fun move(media: List<Medium>, place: Place, onDone: (Boolean) -> Unit) =
        perform(onDone) { repository.move(media, place) == media.size }

    fun rename(medium: Medium, name: String, onDone: (Boolean) -> Unit) =
        perform(onDone) { repository.rename(medium, name) }

    private fun perform(onDone: (Boolean) -> Unit, work: suspend () -> Boolean) =
        viewModelScope.launch { onDone(work()) }
}

data class Destination(val folder: Folder, val needsAccess: Boolean) {
    fun matches(query: String): Boolean =
        folder.name.contains(query.trim(), ignoreCase = true) || folder.path.contains(query.trim(), ignoreCase = true)
}

enum class FolderReach { MediaStore, UserGrant }

fun destinationsFor(
    media: List<Medium>,
    folders: List<Folder>,
    hasAccess: (Place) -> Boolean,
): List<Destination> =
    folders.mapNotNull { folder ->
        if (folder.path.isEmpty() || media.none { it.bucketId != folder.bucketId }) return@mapNotNull null
        when (reachOf(folder.path, media.map(Medium::type))) {
            FolderReach.MediaStore -> Destination(folder, needsAccess = false)
            FolderReach.UserGrant -> Destination(folder, needsAccess = !hasAccess(folder.place))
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
