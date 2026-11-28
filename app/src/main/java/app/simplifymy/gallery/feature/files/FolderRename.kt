package app.simplifymy.gallery.feature.files

import android.app.Activity
import android.content.IntentSender
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.ui.component.TextDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FolderToRename(val bucketId: Long, val name: String)

@Composable
fun FolderRename(
    folder: FolderToRename?,
    onRenamed: (FolderToRename) -> Unit,
    onDismiss: () -> Unit,
    viewModel: FolderRenameViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val failed = { Toast.makeText(context, R.string.folders_rename_failed, Toast.LENGTH_SHORT).show() }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.finish(it.resultCode == Activity.RESULT_OK, onRenamed, failed)
    }

    if (folder == null) return
    TextDialog(
        title = stringResource(R.string.menu_rename_folder),
        initial = folder.name,
        isValid = { isValidName(it) && it.trim() != folder.name },
        onConfirm = { name ->
            onDismiss()
            viewModel.request(
                folder.bucketId,
                name.trim(),
                onReady = { consent.launch(IntentSenderRequest.Builder(it).build()) },
                onFailed = failed,
            )
        },
        onDismiss = onDismiss,
    )
}

@HiltViewModel
class FolderRenameViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val writer: MediaWriter,
) : ViewModel() {

    private var pending: (suspend () -> FolderToRename?)? = null

    fun request(bucketId: Long, name: String, onReady: (IntentSender) -> Unit, onFailed: () -> Unit) =
        viewModelScope.launch {
            val target = repository.renamedFolderPath(bucketId, name)
            val media = repository.mediaForFolders(listOf(bucketId))
            if (target == null || media.isEmpty()) return@launch onFailed()
            pending = { repository.renameFolder(bucketId, media, target)?.let { FolderToRename(it, name) } }
            onReady(writer.writeRequest(media))
        }

    fun finish(granted: Boolean, onRenamed: (FolderToRename) -> Unit, onFailed: () -> Unit) = viewModelScope.launch {
        val rename = pending ?: return@launch
        pending = null
        if (granted) rename()?.let(onRenamed) ?: onFailed()
    }
}
