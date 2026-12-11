package app.simplifymy.gallery.feature.files

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.FolderEntry
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.ui.component.ConfirmDialog
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.GallerySheet
import app.simplifymy.gallery.ui.component.SheetRow
import app.simplifymy.gallery.ui.component.TextDialog
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.Spacing

enum class FileAction(@StringRes val labelRes: Int, @StringRes val failedRes: Int) {
    Copy(R.string.action_copy_to, R.string.files_copy_failed),
    Move(R.string.action_move_to, R.string.files_move_failed),
    Rename(R.string.action_rename, R.string.files_rename_failed),
}

@Composable
fun FileActions(
    action: FileAction?,
    media: List<Medium>,
    onDone: (FileAction) -> Unit,
    onDismiss: () -> Unit,
    target: String? = null,
    viewModel: FileActionsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var busy by remember(action) { mutableStateOf(false) }
    var naming by remember(action) { mutableStateOf(action == FileAction.Rename) }
    var asking by remember(action) { mutableStateOf<FolderEntry?>(null) }
    var granting by remember { mutableStateOf<FolderEntry?>(null) }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) pending?.invoke() else onDismiss()
        pending = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        val folder = granting ?: return@rememberLauncherForActivityResult
        granting = null
        val next = pending
        pending = null
        when {
            tree == null -> {
                Toast.makeText(context, context.getString(R.string.files_access_denied, folder.name), Toast.LENGTH_LONG).show()
                onDismiss()
            }
            viewModel.keepAccess(tree, folder.path) -> next?.invoke()
            else -> {
                Toast.makeText(context, context.getString(R.string.files_access_wrong_folder, folder.name), Toast.LENGTH_LONG).show()
                busy = false
            }
        }
    }

    if (action == null || media.isEmpty() || busy) return

    val finish: (Boolean) -> Unit = { ok ->
        if (ok) onDone(action)
        else {
            Toast.makeText(context, action.failedRes, Toast.LENGTH_SHORT).show()
            onDismiss()
        }
    }

    fun withConsent(work: () -> Unit) {
        busy = true
        pending = work
        consent.launch(IntentSenderRequest.Builder(viewModel.writeRequest(media)).build())
    }

    fun commit(folder: String) {
        if (action == FileAction.Copy) {
            busy = true
            viewModel.copy(media, folder, finish)
        } else {
            withConsent { viewModel.move(media, folder, finish) }
        }
    }

    fun askAccess(folder: FolderEntry) {
        asking = null
        busy = true
        granting = folder
        pending = { commit(folder.path) }
        picker.launch(viewModel.pickerStart(folder.path))
    }

    if (target != null && action != FileAction.Rename) {
        LaunchedEffect(action) { commit(target) }
        return
    }

    when {
        action == FileAction.Rename -> {
            val medium = media.first()
            val extension = medium.name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
            val stem = medium.name.removeSuffix(extension)
            TextDialog(
                title = stringResource(R.string.action_rename),
                initial = stem,
                isValid = { isValidName(it) && it.trim() != stem },
                onConfirm = { stem -> withConsent { viewModel.rename(medium, stem.trim() + extension, finish) } },
                onDismiss = onDismiss,
            )
        }
        asking != null -> asking?.let { folder ->
            ConfirmDialog(
                title = stringResource(R.string.files_access_title, folder.name),
                message = stringResource(R.string.files_access_message, folder.name),
                confirmLabel = stringResource(R.string.files_access_continue),
                onConfirm = { askAccess(folder) },
                onDismiss = { asking = null },
            )
        }
        naming -> TextDialog(
            title = stringResource(R.string.files_new_folder),
            initial = "",
            isValid = ::isValidName,
            onConfirm = { commit(newFolderPath(it)) },
            onDismiss = { naming = false },
        )
        else -> FolderSheet(
            title = stringResource(action.labelRes),
            destinations = destinationsFor(media, folders, viewModel::hasAccess),
            onPick = { if (it.needsAccess) asking = it.folder else commit(it.folder.path) },
            onNewFolder = { naming = true },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun FolderSheet(
    title: String,
    destinations: List<Destination>,
    onPick: (Destination) -> Unit,
    onNewFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    GallerySheet(title, onDismiss) {
        LazyColumn(Modifier.padding(bottom = Spacing.base)) {
            item {
                SheetRow(icon = GalleryIcons.Add, title = stringResource(R.string.files_new_folder), onClick = onNewFolder)
            }
            items(destinations, key = { it.folder.bucketId }) { destination ->
                val folder = destination.folder
                val path = folder.path.removeSuffix("/")
                SheetRow(
                    title = folder.name,
                    subtitle = if (destination.needsAccess) stringResource(R.string.files_needs_access, path) else path,
                    trailing = formatCount(folder.itemCount),
                    onClick = { onPick(destination) },
                )
            }
        }
    }
}

