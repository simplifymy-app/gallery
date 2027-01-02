package app.simplifymy.gallery.feature.vault

import android.app.Activity
import android.content.IntentSender
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.vault.Hidden
import app.simplifymy.gallery.core.vault.LockConfig
import app.simplifymy.gallery.core.vault.VaultFolder
import app.simplifymy.gallery.core.vault.VaultStore
import app.simplifymy.gallery.feature.files.isValidName
import app.simplifymy.gallery.feature.permission.rememberLocationGuard
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.GallerySheet
import app.simplifymy.gallery.ui.component.SheetRow
import app.simplifymy.gallery.ui.component.TextDialog
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoveToPrivateViewModel @Inject constructor(
    private val store: VaultStore,
    private val writer: MediaWriter,
    private val repository: MediaRepository,
) : ViewModel() {

    val folders: StateFlow<List<VaultFolder>> =
        store.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun hide(media: List<Medium>, folderOf: (Medium) -> String, onReady: (List<Hidden>) -> Unit) =
        viewModelScope.launch { onReady(store.hide(media, folderOf)) }

    fun deleteRequest(hidden: List<Hidden>): IntentSender = writer.deleteRequest(hidden.map(Hidden::medium))

    fun finish(onDone: () -> Unit) = viewModelScope.launch {
        repository.sync()
        store.forgetOriginals()
        onDone()
    }

    fun discard(hidden: List<Hidden>) = viewModelScope.launch { store.discard(hidden.map(Hidden::vaultId)) }
}

@Composable
fun MoveToPrivate(
    media: List<Medium>,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
    folderNames: Map<Long, String>? = null,
) {
    VaultGateDialog(unlocks = LockConfig::sealed, asks = media.isNotEmpty(), onCancel = onDismiss) {
        MoveIntoVault(media, onDone, onDismiss, folderNames)
    }
}

@Composable
private fun MoveIntoVault(
    media: List<Medium>,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
    folderNames: Map<Long, String>?,
    viewModel: MoveToPrivateViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(emptyList<Hidden>()) }
    val failed = { Toast.makeText(context, R.string.vault_move_failed, Toast.LENGTH_SHORT).show() }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val moved = hidden
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.finish {
                if (moved.size < media.size) failed()
                onDone()
            }
        } else {
            viewModel.discard(moved)
            onDismiss()
        }
    }

    val keepingLocation = rememberLocationGuard(onCancel = onDismiss)

    fun hide(folderOf: (Medium) -> String) {
        busy = true
        viewModel.hide(media, folderOf) { result ->
            hidden = result
            if (result.isEmpty()) {
                failed()
                onDismiss()
            } else {
                consent.launch(IntentSenderRequest.Builder(viewModel.deleteRequest(result)).build())
            }
        }
    }

    fun move(folderOf: (Medium) -> String) {
        checking = true
        keepingLocation { hide(folderOf) }
    }

    when {
        media.isEmpty() -> LaunchedEffect(Unit) { onDismiss() }
        busy -> DialogCard(stringResource(R.string.vault_moving), onDismiss = {}) {
            Text(stringResource(R.string.vault_moving_hint), style = GalleryTheme.type.meta, color = GalleryTheme.colors.textMuted, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.vault_warning), style = GalleryTheme.type.meta, color = GalleryTheme.colors.textMuted, modifier = Modifier.padding(top = 8.dp))
        }
        checking -> Unit
        folderNames != null -> LaunchedEffect(Unit) { move { folderNames[it.bucketId].orEmpty() } }
        naming -> TextDialog(
            title = stringResource(R.string.vault_new_folder),
            initial = "",
            isValid = ::isValidName,
            onConfirm = { name -> move { name.trim() } },
            onDismiss = { naming = false },
        )
        else -> GallerySheet(stringResource(R.string.action_private), onDismiss) {
            Text(
                stringResource(R.string.vault_warning),
                style = GalleryTheme.type.meta,
                color = GalleryTheme.colors.textMuted,
                modifier = Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.base),
            )
            LazyColumn(Modifier.padding(bottom = Spacing.base)) {
                item {
                    SheetRow(icon = GalleryIcons.Add, title = stringResource(R.string.vault_new_folder), onClick = { naming = true })
                }
                items(folders, key = VaultFolder::id) { folder ->
                    SheetRow(title = folder.name, trailing = formatCount(folder.itemCount), onClick = { move { folder.name } })
                }
            }
        }
    }
}
