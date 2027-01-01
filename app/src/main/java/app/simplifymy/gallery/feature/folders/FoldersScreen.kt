package app.simplifymy.gallery.feature.folders

import android.app.Activity
import app.simplifymy.gallery.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import app.simplifymy.gallery.ui.theme.captionShade
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSortKey
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.feature.vault.MoveToPrivate
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.feature.files.FolderRename
import app.simplifymy.gallery.feature.files.FolderToRename
import app.simplifymy.gallery.feature.files.isValidName
import app.simplifymy.gallery.feature.files.newFolderPath
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.TextDialog
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.component.pinchColumns
import app.simplifymy.gallery.ui.component.rememberPinchColumns
import app.simplifymy.gallery.ui.component.FolderRow
import app.simplifymy.gallery.ui.component.LabelledAction
import app.simplifymy.gallery.ui.component.MediaThumbnail
import app.simplifymy.gallery.ui.component.MenuEntry
import app.simplifymy.gallery.ui.component.OverflowMenu
import app.simplifymy.gallery.ui.component.PullToRefresh
import app.simplifymy.gallery.ui.component.coverRatio
import app.simplifymy.gallery.ui.component.fadedOut
import app.simplifymy.gallery.ui.component.folderRowEdge
import app.simplifymy.gallery.ui.component.island
import app.simplifymy.gallery.ui.component.islandGap
import app.simplifymy.gallery.ui.component.shadowed
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.formatSize
import app.simplifymy.gallery.ui.theme.DetailsPlacement
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun FoldersScreen(
    onOpenFolder: (Folder) -> Unit,
    onNewFolder: (name: String, path: String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenIgnored: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenPrivate: () -> Unit,
    viewModel: FoldersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = GalleryTheme.colors
    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { viewModel.onTrashResult(it.resultCode == Activity.RESULT_OK) }
    BackHandler(enabled = state.selecting, onBack = viewModel::clearSelection)
    var renaming by remember { mutableStateOf<FolderToRename?>(null) }
    var creating by remember { mutableStateOf(false) }
    var privateMove by remember { mutableStateOf<Pair<List<Medium>, Map<Long, String>>?>(null) }
    var sortingOpen by remember { mutableStateOf(false) }
    val labelled = state.settings.showFolderNames
    val below = state.settings.detailsPlacement == DetailsPlacement.Below
    val listed = state.settings.folderLayout == FolderLayout.List
    val gap = if (listed) 0.dp else state.settings.thumbnailSpacing.gap
    val captioned = labelled || state.settings.showFolderDetails

    val overlay = state.settings.overlayUi
    val recentName = stringResource(R.string.folder_recent)
    var barHeight by remember { mutableStateOf(0.dp) }
    val gridState = rememberLazyGridState()
    val arrangement = rememberFolderArrangement(gridState)
    val folders = arrangement.folders ?: state.folders.map { if (it.isRecent) it.copy(name = recentName) else it }
    val arrange = {
        viewModel.clearSelection()
        arrangement.open(state.folders)
    }
    BackHandler(enabled = arrangement.active, onBack = arrangement::close)
    val pinch = rememberPinchColumns(state.settings.shownFolderColumns, state.settings.folderLayout.columnRange, viewModel::setColumns)
    val density = LocalDensity.current
    val scrolled by remember { derivedStateOf { gridState.canScrollBackward } }

    val bar: @Composable () -> Unit = {
        if (arrangement.active) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.screen, end = Spacing.screen, top = islandGap(overlay), bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(islandGap(overlay)),
            ) {
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        stringResource(R.string.menu_arrange_folders),
                        style = GalleryTheme.type.title.shadowed(overlay),
                        color = colors.accent,
                    )
                    Text(
                        stringResource(R.string.arrange_hint),
                        style = GalleryTheme.type.meta.shadowed(overlay),
                        color = colors.textMuted,
                    )
                }
                Text(
                    stringResource(R.string.action_done),
                    style = GalleryTheme.type.label,
                    color = colors.text,
                    modifier = Modifier.island(overlay).clickable(onClick = arrangement::close).padding(8.dp),
                )
            }
        } else if (state.selecting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = Spacing.screen, top = islandGap(overlay), bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(islandGap(overlay)),
            ) {
                IconAction(GalleryIcons.Close, onClick = viewModel::clearSelection, modifier = Modifier.island(overlay))
                Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                    Text(
                        stringResource(R.string.selection_count, state.selected.size),
                        style = GalleryTheme.type.title.shadowed(overlay),
                        color = colors.accent,
                    )
                    Text(
                        stringResource(R.string.selection_hint_long_press),
                        style = GalleryTheme.type.meta.shadowed(overlay),
                        color = colors.textMuted,
                    )
                }
                Text(
                    stringResource(R.string.action_select_all),
                    style = GalleryTheme.type.label,
                    color = colors.text,
                    modifier = Modifier.island(overlay).clickable(onClick = viewModel::selectAll).padding(8.dp),
                )
            }
        } else Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.screen, end = 14.dp, top = islandGap(overlay), bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(islandGap(overlay)),
        ) {
            Text(
                stringResource(R.string.app_name),
                style = GalleryTheme.type.display.shadowed(overlay),
                color = colors.text,
                modifier = Modifier.fadedOut(overlay && scrolled),
            )
            Spacer(Modifier.weight(1f))
            IconAction(
                GalleryIcons.Search,
                onClick = onOpenSearch,
                modifier = Modifier.island(overlay),
                label = stringResource(R.string.action_search),
            )
            OverflowMenu(Modifier.island(overlay)) { dismiss ->
                MenuEntry(stringResource(R.string.files_new_folder)) { dismiss(); creating = true }
                MenuEntry(stringResource(R.string.menu_sort_layout)) { dismiss(); sortingOpen = true }
                if (state.settings.folderSorting.key == FolderSortKey.Custom) {
                    MenuEntry(stringResource(R.string.menu_arrange_folders)) { dismiss(); arrange() }
                }
                MenuEntry(stringResource(R.string.menu_show), value = stringResource(state.settings.mediaFilter.labelRes)) { viewModel.cycleFilter() }
                MenuEntry(stringResource(R.string.setting_ignored)) { dismiss(); onOpenIgnored() }
                MenuEntry(stringResource(R.string.vault_title)) { dismiss(); onOpenPrivate() }
                MenuEntry(stringResource(R.string.trash_title)) { dismiss(); onOpenTrash() }
                MenuEntry(stringResource(R.string.menu_settings)) { dismiss(); onOpenSettings() }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(
                if (overlay) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                else WindowInsets.safeDrawing
            ),
    ) {
        if (!overlay) bar()

        PullToRefresh(
            refreshing = state.refreshing,
            onRefresh = viewModel::refresh,
            atTop = { !gridState.canScrollBackward && !arrangement.active },
            indicatorOffset = if (overlay) barHeight else 0.dp,
            modifier = Modifier.weight(1f),
        ) {
            val edge = if (listed) folderRowEdge(pinch.columns) else gap
            LazyVerticalGrid(
                columns = GridCells.Fixed(pinch.columns),
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .pinchColumns(pinch)
                    .arrangeable(arrangement, viewModel::arrange),
                contentPadding = PaddingValues(start = edge, end = edge, top = if (overlay) barHeight else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(if (captioned && below && !listed) gap + 14.dp else gap),
            ) {
                items(folders, key = { it.bucketId }) { folder ->
                    val lifted = folder.bucketId == arrangement.dragged
                    val selected = folder.bucketId in state.selected
                    val onLongClick = { viewModel.toggle(folder.bucketId) }
                    val onClick = { if (state.selecting) viewModel.toggle(folder.bucketId) else onOpenFolder(folder) }
                    val placement = if (arrangement.active) {
                        Modifier
                            .zIndex(if (lifted) 1f else 0f)
                            .graphicsLayer {
                                val shift = arrangement.translation(folder.bucketId)
                                translationX = shift.x
                                translationY = shift.y
                                if (lifted) {
                                    scaleX = LIFTED_SCALE
                                    scaleY = LIFTED_SCALE
                                }
                            }
                            .animateItem(placementSpec = if (lifted) null else spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold))
                    } else Modifier
                    if (listed) {
                        FolderRow(
                            name = folder.name,
                            cover = folder.coverUri,
                            details = when {
                                !state.settings.showFolderDetails -> null
                                pinch.columns < 3 -> folder.details()
                                else -> formatCount(folder.itemCount)
                            },
                            columns = pinch.columns,
                            onClick = onClick,
                            modifier = placement,
                            enabled = !arrangement.active,
                            pinned = folder.isPinned,
                            selected = selected,
                            onLongClick = onLongClick,
                        ) {
                            if (arrangement.active) {
                                Icon(GalleryIcons.Grip, contentDescription = null, tint = colors.textMuted, modifier = Modifier.iconSize(20.dp))
                            } else if (state.selecting && !folder.isRecent) {
                                SelectionMark(selected)
                            }
                        }
                    } else FolderCard(
                        modifier = placement,
                        arranging = arrangement.active,
                        folder = folder,
                        selected = selected,
                        onLongClick = onLongClick,
                        ratio = coverRatio(pinch.columns),
                        crop = state.settings.cropThumbnails,
                        showName = labelled,
                        showDetails = state.settings.showFolderDetails,
                        below = below,
                        shade = state.settings.viewerScrim,
                        compact = pinch.columns >= 4,
                        onClick = onClick,
                    )
                }
            }

            if (overlay) {
                Box(
                    modifier = Modifier
                        .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
                ) { bar() }
            }
        }

        if (state.selecting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .padding(horizontal = Spacing.base, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val slot = Modifier.weight(1f)
                LabelledAction(
                    GalleryIcons.Pin,
                    label = stringResource(if (state.selectionPinned) R.string.action_unpin else R.string.action_pin),
                    onClick = viewModel::pinSelected,
                    modifier = slot,
                )
                if (state.selected.size == 1) {
                    LabelledAction(GalleryIcons.Rename, label = stringResource(R.string.action_rename), modifier = slot, onClick = {
                        renaming = folders.firstOrNull { it.bucketId in state.selected }?.let { FolderToRename(it.bucketId, it.name) }
                    })
                }
                LabelledAction(GalleryIcons.Hide, label = stringResource(R.string.action_ignore), onClick = viewModel::ignoreSelected, modifier = slot)
                LabelledAction(
                    GalleryIcons.Lock,
                    label = stringResource(R.string.action_private),
                    caption = stringResource(R.string.action_private_short),
                    modifier = slot,
                    onClick = { viewModel.selectedForPrivate { media, names -> privateMove = media to names } },
                )
                LabelledAction(GalleryIcons.Trash, label = stringResource(R.string.action_delete), modifier = slot, onClick = {
                    viewModel.trashSelected { sender ->
                        trashLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                })
            }
        }
    }

    if (sortingOpen) {
        FolderSortDialog(
            sorting = state.settings.folderSorting,
            layout = state.settings.folderLayout,
            columns = state.settings.shownFolderColumns,
            onSort = viewModel::setSorting,
            onLayout = viewModel::setLayout,
            onColumns = viewModel::setColumns,
            onArrange = arrange,
            onDismiss = { sortingOpen = false },
        )
    }

    privateMove?.let { (media, names) ->
        MoveToPrivate(
            media = media,
            folderNames = names,
            onDone = {
                privateMove = null
                viewModel.clearSelection()
            },
            onDismiss = { privateMove = null },
        )
    }

    FolderRename(
        folder = renaming,
        onRenamed = { viewModel.clearSelection() },
        onDismiss = { renaming = null },
    )

    if (creating) {
        TextDialog(
            title = stringResource(R.string.files_new_folder),
            initial = "",
            isValid = ::isValidName,
            onConfirm = { name ->
                creating = false
                onNewFolder(name.trim(), newFolderPath(name))
            },
            onDismiss = { creating = false },
        )
    }
}

@Composable
private fun FolderCard(
    modifier: Modifier,
    arranging: Boolean,
    folder: Folder,
    selected: Boolean,
    onLongClick: () -> Unit,
    ratio: Float,
    crop: Boolean,
    showName: Boolean,
    showDetails: Boolean,
    below: Boolean,
    shade: Float,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val captioned = showName || showDetails

    if (captioned && !below) {
        Box(modifier.selectable(selected, !arranging, onClick, onLongClick)) {
            MediaThumbnail(model = folder.coverUri, crop = crop, aspectRatio = ratio, modifier = Modifier.fillMaxWidth())
            if (folder.isPinned) PinBadge(Modifier.align(Alignment.TopEnd))
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(captionShade(shade))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
            ) {
                Caption(folder, showName, showDetails, compact, Color(0xFFEDEDEF), Color(0xB3EDEDEF))
            }
        }
        return
    }

    Column(
        modifier = modifier.selectable(selected, !arranging, onClick, onLongClick),
        verticalArrangement = Arrangement.spacedBy(Spacing.base),
    ) {
        Box {
            MediaThumbnail(model = folder.coverUri, crop = crop, aspectRatio = ratio, modifier = Modifier.fillMaxWidth())
            if (folder.isPinned) PinBadge(Modifier.align(Alignment.TopEnd))
        }
        if (captioned) {
            Caption(folder, showName, showDetails, compact, colors.text, colors.textMuted)
        }
    }
}

private fun Folder.details() = "${formatCount(itemCount)} · ${formatSize(size)}"

@Composable
private fun SelectionMark(selected: Boolean) {
    val colors = GalleryTheme.colors
    Box(
        modifier = Modifier
            .size(20.dp)
            .background(if (selected) colors.accent else Color.Transparent, CircleShape)
            .border(1.5.dp, if (selected) colors.accent else colors.textMuted, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(GalleryIcons.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun PinBadge(modifier: Modifier = Modifier) {
    Icon(
        GalleryIcons.Pin,
        contentDescription = stringResource(R.string.pinned),
        tint = Color(0xFFEDEDEF),
        modifier = modifier
            .padding(6.dp)
            .background(PIN_BACKDROP, RoundedCornerShape(GalleryTheme.corners.radius))
            .padding(5.dp)
            .iconSize(16.dp),
    )
}

private val PIN_BACKDROP = Color(0xB3000000)

private const val LIFTED_SCALE = 1.05f

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.selectable(selected: Boolean, enabled: Boolean, onClick: () -> Unit, onLongClick: () -> Unit): Modifier {
    val accent = GalleryTheme.colors.accent
    return this
        .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
        .then(if (selected) Modifier.border(2.dp, accent, RoundedCornerShape(4.dp)).padding(3.dp) else Modifier)
}

@Composable
private fun Caption(
    folder: Folder,
    showName: Boolean,
    showDetails: Boolean,
    compact: Boolean,
    primary: Color,
    secondary: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (showName) {
            Text(
                folder.name,
                style = if (compact) GalleryTheme.type.meta else GalleryTheme.type.label,
                color = primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showDetails) {
            Text(
                folder.details(),
                style = GalleryTheme.type.meta,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
