package app.simplifymy.gallery.feature.files

import android.app.Activity
import android.content.IntentSender
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.ui.component.ConfirmDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoveToTrashViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val writer: MediaWriter,
) : ViewModel() {

    fun trashRequest(media: List<Medium>): IntentSender = writer.trashRequest(media, trashed = true)

    fun deleteRequest(media: List<Medium>): IntentSender = writer.deleteRequest(media)

    fun settle(media: List<Medium>, onSettled: (remaining: List<Medium>) -> Unit) = viewModelScope.launch(NonCancellable) {
        val remaining = repository.stillPresent(media)
        onSettled(remaining)
        repository.forget(media - remaining.toSet())
    }
}

@Composable
fun rememberMoveToTrash(
    viewModel: MoveToTrashViewModel = hiltViewModel(),
    onSettled: (allGone: Boolean) -> Unit,
): (List<Medium>) -> Unit {
    val context = LocalContext.current
    var requested by remember { mutableStateOf(emptyList<Medium>()) }
    var refused by remember { mutableStateOf(emptyList<Medium>()) }

    val deletion = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.settle(requested) { remaining ->
                if (remaining.isNotEmpty()) Toast.makeText(context, R.string.files_delete_failed, Toast.LENGTH_SHORT).show()
                onSettled(remaining.isEmpty())
            }
        }
    }

    val trashing = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.settle(requested) { remaining ->
                refused = remaining
                onSettled(remaining.isEmpty())
            }
        }
    }

    if (refused.isNotEmpty()) {
        ConfirmDialog(
            title = stringResource(R.string.vault_delete_title),
            message = stringResource(R.string.trash_refused_message),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                requested = refused
                refused = emptyList()
                deletion.launch(IntentSenderRequest.Builder(viewModel.deleteRequest(requested)).build())
            },
            onDismiss = { refused = emptyList() },
        )
    }

    return { media ->
        requested = media
        trashing.launch(IntentSenderRequest.Builder(viewModel.trashRequest(media)).build())
    }
}
