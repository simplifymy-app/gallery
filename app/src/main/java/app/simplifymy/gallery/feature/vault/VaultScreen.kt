package app.simplifymy.gallery.feature.vault

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.vault.VaultFolder
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.FolderRow
import app.simplifymy.gallery.ui.component.MediaThumbnail
import app.simplifymy.gallery.ui.component.coverRatio
import app.simplifymy.gallery.ui.component.folderRowEdge
import app.simplifymy.gallery.ui.component.MenuEntry
import app.simplifymy.gallery.ui.component.OverflowMenu
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun VaultScreen(onBack: () -> Unit, onOpenFolder: (VaultFolder) -> Unit, viewModel: VaultViewModel = hiltViewModel()) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val fingerprint = remember { context.canAuthenticate(FINGERPRINT) }
    var changing by remember { mutableStateOf(false) }
    var switching by remember { mutableStateOf<Boolean?>(null) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var restoring by rememberSaveable { mutableStateOf(false) }
    val conversion by viewModel.conversion.collectAsStateWithLifecycle()
    val uncopied by viewModel.uncopied.collectAsStateWithLifecycle()
    val leave = {
        viewModel.lock()
        onBack()
    }

    if (changing) {
        LockSetup(
            onCancel = { changing = false },
            onDone = { type, secret, biometric -> viewModel.setLock(type, secret, biometric) { changing = false } },
        )
        return
    }
    switching?.let { on ->
        EncryptionSwitch(on, onDone = { switching = null }, onCancel = { switching = null }, viewModel = viewModel)
    }
    if (saving) SaveCopy(onDone = { saving = false })
    if (restoring && config?.encrypts == null) {
        EncryptionSwitch(on = true, onDone = {}, onCancel = { restoring = false }, viewModel = viewModel)
    } else if (restoring) {
        RestoreCopy(onDone = { restoring = false })
    }
    BackHandler(onBack = leave)

    VaultFrame(
        title = stringResource(R.string.vault_title),
        subtitle = stringResource(R.string.vault_hint),
        onBack = leave,
        actions = {
            OverflowMenu { dismiss ->
                MenuEntry(stringResource(R.string.lock_change)) { dismiss(); changing = true }
                if (fingerprint) {
                    MenuEntry(stringResource(R.string.lock_fingerprint), value = if (config?.biometric == true) "✓" else null) {
                        viewModel.setBiometric(config?.biometric != true)
                    }
                }
                MenuEntry(stringResource(R.string.vault_encryption), value = if (config?.encrypts == true) "✓" else null) {
                    dismiss()
                    switching = config?.encrypts != true
                }
                if (folders.isNotEmpty()) MenuEntry(stringResource(R.string.copy_save)) { dismiss(); saving = true }
                MenuEntry(stringResource(R.string.copy_restore)) { dismiss(); restoring = true }
            }
        },
    ) {
        Text(
            stringResource(R.string.vault_warning),
            style = GalleryTheme.type.meta,
            color = GalleryTheme.colors.textMuted,
            modifier = Modifier.padding(horizontal = Spacing.screen).padding(bottom = 14.dp),
        )
        conversion?.let { ConversionNote(it, onRetry = viewModel::resumeConversion) }
        if (uncopied > 0 && conversion == null) {
            VaultNote(
                text = pluralStringResource(R.plurals.copy_missing, uncopied, uncopied),
                action = stringResource(R.string.copy_save_short),
                onClick = { saving = true },
            )
        }
        if (folders.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(Spacing.screen), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.vault_empty), style = GalleryTheme.type.body, color = GalleryTheme.colors.textMuted, textAlign = TextAlign.Center)
            }
            return@VaultFrame
        }
        val listed = settings.folderLayout == FolderLayout.List
        val columns = settings.shownFolderColumns
        val gap = if (listed) 0.dp else settings.thumbnailSpacing.gap
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(horizontal = if (listed) folderRowEdge(columns) else gap),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(if (listed) 0.dp else gap + 14.dp),
        ) {
            items(folders, key = VaultFolder::id) { folder ->
                if (listed) {
                    FolderRow(
                        name = folder.name,
                        cover = folder.cover,
                        details = formatCount(folder.itemCount),
                        columns = columns,
                        onClick = { onOpenFolder(folder) },
                    )
                } else Column(
                    modifier = Modifier.clickable { onOpenFolder(folder) },
                    verticalArrangement = Arrangement.spacedBy(Spacing.base),
                ) {
                    MediaThumbnail(model = folder.cover, crop = settings.cropThumbnails, aspectRatio = coverRatio(columns), modifier = Modifier.fillMaxWidth())
                    Column {
                        Text(folder.name, style = GalleryTheme.type.label, color = GalleryTheme.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatCount(folder.itemCount), style = GalleryTheme.type.meta, color = GalleryTheme.colors.textMuted)
                    }
                }
            }
        }
    }
}

@Composable
internal fun VaultFrame(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    highlight: Boolean = false,
    actions: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val colors = GalleryTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackAction(onClick = onBack)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(title, style = GalleryTheme.type.title, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = GalleryTheme.type.meta, color = if (highlight) colors.accent else colors.textMuted, maxLines = 2)
            }
            actions()
        }
        content()
    }
}
