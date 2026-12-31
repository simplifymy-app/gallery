package app.simplifymy.gallery.feature.files

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.Place
import app.simplifymy.gallery.feature.permission.rememberLocationGuard
import app.simplifymy.gallery.ui.component.ConfirmDialog
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.GallerySheet
import app.simplifymy.gallery.ui.component.SheetRow
import app.simplifymy.gallery.ui.component.TextDialog
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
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
    var asking by remember(action) { mutableStateOf<Folder?>(null) }
    var granting by remember { mutableStateOf<Folder?>(null) }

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
            viewModel.keepAccess(tree, folder.place) -> next?.invoke()
            else -> {
                Toast.makeText(context, context.getString(R.string.files_access_wrong_folder, folder.name), Toast.LENGTH_LONG).show()
                busy = false
            }
        }
    }

    val keepingLocation = rememberLocationGuard(onCancel = onDismiss)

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

    fun commit(place: Place) {
        if (action == FileAction.Copy) {
            busy = true
            keepingLocation { viewModel.copy(media, place, finish) }
        } else {
            withConsent { viewModel.move(media, place, finish) }
        }
    }

    fun askAccess(folder: Folder) {
        asking = null
        busy = true
        granting = folder
        pending = { commit(folder.place) }
        picker.launch(viewModel.pickerStart(folder.place))
    }

    if (target != null && action != FileAction.Rename) {
        LaunchedEffect(action) { commit(Place(target)) }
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
            onConfirm = { commit(Place(newFolderPath(it))) },
            onDismiss = { naming = false },
        )
        else -> FolderSheet(
            title = stringResource(action.labelRes),
            destinations = destinationsFor(media, folders, viewModel::hasAccess),
            onPick = { if (it.needsAccess) asking = it.folder else commit(it.folder.place) },
            volumeLabel = { viewModel.volumeLabel(it.place) },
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
    volumeLabel: (Folder) -> String?,
    onNewFolder: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val searchable = destinations.size > SEARCH_FROM
    val shown = if (searchable && query.isNotBlank()) destinations.filter { it.matches(query) } else destinations
    GallerySheet(title, onDismiss) {
        if (searchable) FolderSearch(query) { query = it }
        LazyColumn(
            Modifier.padding(bottom = Spacing.base).imePadding().then(if (searchable) Modifier.fillMaxHeight() else Modifier)
        ) {
            if (query.isBlank()) {
                item {
                    SheetRow(icon = GalleryIcons.Add, title = stringResource(R.string.files_new_folder), onClick = onNewFolder)
                }
            }
            if (shown.isEmpty() && query.isNotBlank()) {
                item {
                    Text(
                        stringResource(R.string.search_no_matches),
                        style = GalleryTheme.type.body,
                        color = GalleryTheme.colors.textMuted,
                        modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.base),
                    )
                }
            }
            items(shown, key = { it.folder.bucketId }) { destination ->
                val folder = destination.folder
                val path = listOfNotNull(volumeLabel(folder), folder.path.removeSuffix("/")).joinToString(" · ")
                SheetRow(
                    title = folder.name,
                    thumbnail = folder.coverUri,
                    subtitle = if (destination.needsAccess) stringResource(R.string.files_needs_access, path) else path,
                    trailing = formatCount(folder.itemCount),
                    onClick = { onPick(destination) },
                )
            }
        }
    }
}

@Composable
private fun FolderSearch(query: String, onQuery: (String) -> Unit) {
    val colors = GalleryTheme.colors
    val label = stringResource(R.string.files_search_folders)
    Row(
        modifier = Modifier
            .padding(horizontal = Spacing.screen, vertical = Spacing.base)
            .fillMaxWidth()
            .heightIn(min = Spacing.hitTarget)
            .clip(RoundedCornerShape(ControlRadius))
            .background(colors.surface)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(GalleryIcons.Search, contentDescription = null, tint = colors.textFaint, modifier = Modifier.iconSize(18.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(label, style = GalleryTheme.type.body, color = colors.textFaint)
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                textStyle = GalleryTheme.type.body.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            )
        }
        if (query.isNotEmpty()) {
            IconAction(GalleryIcons.Close, onClick = { onQuery("") }, label = stringResource(R.string.action_reset), tint = colors.textMuted)
        }
    }
}

private const val SEARCH_FROM = 8
