package app.simplifymy.gallery.feature.vault

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.feature.media.MediaTile
import app.simplifymy.gallery.ui.component.ConfirmDialog
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.GalleryTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VaultFolderScreen(onBack: () -> Unit, onOpenMedium: (Medium) -> Unit, viewModel: VaultFolderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<Set<Long>?>(null) }
    val restore = rememberRestore(viewModel)
    BackHandler(enabled = state.selecting, onBack = viewModel::clearSelection)
    if (state.loaded && state.items.isEmpty()) LaunchedEffect(Unit) { onBack() }

    VaultFrame(
        title = viewModel.title,
        subtitle = if (state.selecting) stringResource(R.string.selection_count, state.selected.size) else formatCount(state.items.size),
        highlight = state.selecting,
        onBack = if (state.selecting) viewModel::clearSelection else onBack,
        actions = {
            if (state.selecting) {
                IconAction(GalleryIcons.Undo, label = stringResource(R.string.action_restore), onClick = { restore(state.selected) })
                IconAction(GalleryIcons.Trash, label = stringResource(R.string.action_delete_forever), onClick = { deleting = state.selected })
            }
            Text(
                stringResource(R.string.action_select_all),
                style = GalleryTheme.type.label,
                color = GalleryTheme.colors.text,
                modifier = Modifier.clickable(onClick = viewModel::selectAll).padding(8.dp),
            )
        },
    ) {
        val gap = state.settings.thumbnailSpacing.gap
        LazyVerticalGrid(
            columns = GridCells.Fixed(state.settings.mediaColumns),
            contentPadding = PaddingValues(horizontal = gap),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            items(state.items, key = Medium::id) { medium ->
                val tap = { if (state.selecting) viewModel.toggle(medium.id) else onOpenMedium(medium) }
                Box(Modifier.combinedClickable(onClick = tap, onLongClick = { viewModel.toggle(medium.id) })) {
                    MediaTile(
                        medium = medium,
                        selected = medium.id in state.selected,
                        selecting = state.selecting,
                        showDuration = state.settings.showVideoDuration,
                        crop = state.settings.cropThumbnails,
                        onTap = tap,
                        onHold = { viewModel.toggle(medium.id) },
                    )
                }
            }
        }
    }

    deleting?.let { ids ->
        DeleteForever(onConfirm = { viewModel.delete(ids) }, onDismiss = { deleting = null })
    }
}

@Composable
internal fun rememberRestore(viewModel: VaultFolderViewModel): (Set<Long>) -> Unit {
    val context = LocalContext.current
    return remember(viewModel) {
        { ids ->
            viewModel.restore(ids) { ok ->
                if (!ok) Toast.makeText(context, R.string.vault_restore_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun DeleteForever(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.vault_delete_title),
        message = stringResource(R.string.vault_delete_message),
        confirmLabel = stringResource(R.string.action_delete_forever),
        onConfirm = {
            onConfirm()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}
