package app.simplifymy.gallery.feature.viewer

import android.app.Activity
import android.content.IntentSender
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.media.MediaDetails
import app.simplifymy.gallery.core.media.MediaDetailsLoader
import app.simplifymy.gallery.core.media.MetadataEdit
import app.simplifymy.gallery.core.model.Medium
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MetadataViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val writer: MediaWriter,
    private val detailsLoader: MediaDetailsLoader,
) : ViewModel() {

    private val loaded = MutableStateFlow<Pair<Long, MediaDetails>?>(null)
    val details: StateFlow<Pair<Long, MediaDetails>?> = loaded

    fun load(medium: Medium) = viewModelScope.launch {
        loaded.value = medium.id to detailsLoader.load(medium.id, medium.type)
    }

    fun writeRequest(medium: Medium): IntentSender = writer.writeRequest(listOf(medium))

    fun save(medium: Medium, edit: MetadataEdit, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(repository.editMetadata(medium, edit))
    }
}

@Composable
fun MetadataEditor(
    medium: Medium?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit = {},
    viewModel: MetadataViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val details by viewModel.details.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Pair<Medium, MetadataEdit>?>(null) }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val (edited, edit) = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.save(edited, edit) { saved ->
                if (saved) onSaved() else Toast.makeText(context, R.string.metadata_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    medium ?: return
    LaunchedEffect(medium.id) { viewModel.load(medium) }
    val (id, loaded) = details ?: return
    if (id != medium.id) return

    MetadataSheet(
        medium = medium,
        details = loaded,
        onSave = { edit ->
            pending = medium to edit
            onDismiss()
            consent.launch(IntentSenderRequest.Builder(viewModel.writeRequest(medium)).build())
        },
        onDismiss = onDismiss,
    )
}
