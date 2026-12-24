package app.simplifymy.gallery.feature.media

import app.simplifymy.gallery.core.model.fits
import app.simplifymy.gallery.feature.viewer.MetadataEditor
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.BarAction
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalConfiguration
import app.simplifymy.gallery.core.model.MEDIA_COLUMN_RANGE
import app.simplifymy.gallery.core.model.GridItem
import app.simplifymy.gallery.core.model.HeaderKind
import java.time.format.DateTimeFormatter
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.ScrollDirection
import app.simplifymy.gallery.feature.files.FileAction
import app.simplifymy.gallery.feature.files.FileActions
import app.simplifymy.gallery.feature.files.FolderRename
import app.simplifymy.gallery.feature.files.FolderToRename
import app.simplifymy.gallery.feature.vault.MoveToPrivate
import app.simplifymy.gallery.ui.dateLabel
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.ActionBar
import app.simplifymy.gallery.ui.component.FastScroller
import app.simplifymy.gallery.ui.component.GridRows
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.pinchColumns
import app.simplifymy.gallery.ui.component.rememberPinchColumns
import app.simplifymy.gallery.ui.component.MenuEntry
import app.simplifymy.gallery.ui.component.OverflowMenu
import app.simplifymy.gallery.ui.component.MediaThumbnail
import app.simplifymy.gallery.ui.component.PullToRefresh
import app.simplifymy.gallery.ui.component.fadedOut
import app.simplifymy.gallery.ui.component.island
import app.simplifymy.gallery.ui.component.islandGap
import app.simplifymy.gallery.ui.component.shadowed
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.formatDuration
import app.simplifymy.gallery.ui.formatSize
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import kotlinx.coroutines.delay

@Composable
fun MediaScreen(
    onBack: () -> Unit,
    onOpenMedium: (Medium) -> Unit,
    onEdit: (Medium) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onFolderRenamed: (FolderToRename) -> Unit,
    pick: PickRequest? = null,
    onPick: (List<Medium>) -> Unit = {},
    viewedId: Long? = null,
    onViewedShown: () -> Unit = {},
    viewModel: MediaViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = GalleryTheme.colors
    val context = LocalContext.current

    val trashLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { if (it.resultCode == Activity.RESULT_OK) viewModel.onTrashed() }
    BackHandler(enabled = state.selecting && state.target == null, onBack = viewModel::clearSelection)

    val overlay = state.settings.overlayUi
    val gridState = rememberLazyGridState()
    var barHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val scrolled by remember { derivedStateOf { gridState.canScrollBackward } }
    var fileAction by remember { mutableStateOf<FileAction?>(null) }
    var renamingFolder by remember { mutableStateOf(false) }
    var arranging by remember { mutableStateOf(false) }
    var privateMove by remember { mutableStateOf(false) }
    var metadataFor by remember { mutableStateOf<Medium?>(null) }
    val single = remember(state.selected, state.items) { viewModel.selectedMedia().singleOrNull() }
    var dragAnchor by remember { mutableStateOf<Long?>(null) }
    var dragPoint by remember { mutableStateOf(Offset.Zero) }
    var autoScroll by remember { mutableFloatStateOf(0f) }
    var slid by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val pinch = rememberPinchColumns(state.settings.mediaColumns, MEDIA_COLUMN_RANGE, viewModel::setColumns)
    val canSelect = pick == null || pick.multiple
    val sections = remember(state.items) { state.items.indices.filter { state.items[it] is GridItem.Header } }
    val rows = remember(state.items, pinch.columns) { GridRows(state.items.map { it is GridItem.Header }, pinch.columns) }
    val openOrToggle: (Medium) -> Unit = {
        when {
            state.selecting || pick?.multiple == true -> viewModel.toggle(it.id)
            pick != null -> onPick(listOf(it))
            else -> onOpenMedium(it)
        }
    }
    val currentTap by rememberUpdatedState<(Long) -> Unit> { id ->
        state.items.firstNotNullOfOrNull { (it as? GridItem.Item)?.medium?.takeIf { m -> m.id == id } }?.let(openOrToggle)
    }

    val gridPadding = PaddingValues(
        start = state.settings.thumbnailSpacing.gap,
        end = state.settings.thumbnailSpacing.gap,
        top = if (overlay) barHeight else 0.dp,
    )
    val layoutDirection = LocalLayoutDirection.current
    val contentOrigin by rememberUpdatedState(
        with(density) {
            IntOffset(gridPadding.calculateLeftPadding(layoutDirection).roundToPx(), gridPadding.calculateTopPadding().roundToPx())
        }
    )

    LaunchedEffect(autoScroll) {
        while (autoScroll != 0f) {
            gridState.scrollBy(autoScroll)
            val anchor = dragAnchor ?: break
            if (slid) gridState.mediumAt(dragPoint, contentOrigin)?.let { viewModel.selectRange(anchor, it) }
            delay(16)
        }
    }

    LaunchedEffect(state.settings.scrollDirection, state.items.isNotEmpty()) {
        if (state.settings.scrollDirection == ScrollDirection.Up && state.items.isNotEmpty()) {
            gridState.scrollToItem(state.items.lastIndex)
        }
    }

    LaunchedEffect(viewedId, state.items.isNotEmpty()) {
        val id = viewedId ?: return@LaunchedEffect
        if (state.items.isEmpty()) return@LaunchedEffect
        val index = state.items.indexOfFirst { (it as? GridItem.Item)?.medium?.id == id }
        val layout = gridState.layoutInfo
        val shown = layout.visibleItemsInfo.any {
            it.index == index && it.offset.y >= layout.viewportStartOffset && it.offset.y + it.size.height <= layout.viewportEndOffset
        }
        if (index >= 0 && !shown) gridState.scrollToItem(index, -(layout.viewportEndOffset - layout.viewportStartOffset) / 3)
        onViewedShown()
    }

    val bar: @Composable () -> Unit = {
        if (state.selecting) {
            SelectionBar(
                count = state.selected.size,
                island = overlay,
                hint = stringResource(if (state.target != null) R.string.new_folder_hint else R.string.selection_hint_tap),
                onClose = if (state.target != null) onBack else viewModel::clearSelection,
                actionEnabled = (state.target == null && pick == null) || state.selected.isNotEmpty(),
                actionLabel = stringResource(
                    when {
                        pick != null -> R.string.action_done
                        state.target != null -> R.string.action_create
                        else -> R.string.action_select_all
                    }
                ),
                onAction = when {
                    pick != null -> ({ onPick(viewModel.selectedMedia()) })
                    state.target != null -> ({ fileAction = FileAction.Move })
                    else -> viewModel::selectAll
                },
            )
        } else {
            BrowseBar(
                title = state.title,
                subtitle = stringResource(
                    R.string.media_summary,
                    formatCount(state.totalCount),
                    formatSize(state.totalSize),
                ),
                island = overlay,
                titleFaded = overlay && scrolled,
                onBack = onBack,
                menu = {
                    IconAction(
                        GalleryIcons.Search,
                        onClick = onOpenSearch,
                        modifier = Modifier.island(overlay),
                        label = stringResource(R.string.action_search),
                    )
                    OverflowMenu(Modifier.island(overlay)) { dismiss ->
                        MenuEntry(stringResource(R.string.menu_refresh)) { dismiss(); viewModel.refresh() }
                        MenuEntry(stringResource(R.string.menu_sort_layout)) {
                            dismiss()
                            arranging = true
                        }
                        if (!state.recent) {
                            MenuEntry(stringResource(R.string.menu_rename_folder)) { dismiss(); renamingFolder = true }
                            MenuEntry(stringResource(R.string.menu_ignore_folder)) { dismiss(); viewModel.ignoreFolder(); onBack() }
                        }
                        MenuEntry(stringResource(R.string.menu_settings)) { dismiss(); onOpenSettings() }
                    }
                },
            )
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
            atTop = { !gridState.canScrollBackward },
            indicatorOffset = if (overlay) barHeight else 0.dp,
            modifier = Modifier.weight(1f),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(pinch.columns),
                state = gridState,
                modifier = Modifier.fillMaxSize().pinchColumns(pinch).gridGestures(
                    grid = gridState,
                    contentOrigin = { contentOrigin },
                    onTap = { id -> currentTap(id) },
                    onLongPress = onLongPress@{ id ->
                        if (!canSelect) return@onLongPress
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.toggle(id)
                        viewModel.beginRange()
                        dragAnchor = id
                    },
                    onSlide = { point, height ->
                        dragPoint = point
                        dragAnchor?.let { anchor -> gridState.mediumAt(point, contentOrigin)?.let { if (it != anchor) slid = true } }
                        if (slid) dragAnchor?.let { anchor -> gridState.mediumAt(point, contentOrigin)?.let { viewModel.selectRange(anchor, it) } }
                        val edge = with(density) { AUTO_SCROLL_EDGE.toPx() }
                        val top = contentOrigin.y + edge
                        autoScroll = when {
                            point.y < top -> -(top - point.y) / edge * AUTO_SCROLL_SPEED
                            point.y > height - edge -> (point.y - height + edge) / edge * AUTO_SCROLL_SPEED
                            else -> 0f
                        }
                    },
                    onSlideEnd = {
                        dragAnchor = null
                        slid = false
                        autoScroll = 0f
                    },
                ),
                contentPadding = gridPadding,
                horizontalArrangement = Arrangement.spacedBy(state.settings.thumbnailSpacing.gap),
                verticalArrangement = Arrangement.spacedBy(state.settings.thumbnailSpacing.gap),
            ) {
                items(
                    count = state.items.size,
                    key = { index -> state.items[index].key },
                    span = { index -> GridItemSpan(if (state.items[index] is GridItem.Header) maxLineSpan else 1) },
                    contentType = { index -> state.items[index] is GridItem.Header },
                ) { index ->
                    when (val item = state.items[index]) {
                        is GridItem.Header -> GroupHeader(item)
                        is GridItem.Item -> MediaTile(
                            medium = item.medium,
                            selected = item.medium.id in state.selected,
                            selecting = state.selecting,
                            showDuration = state.settings.showVideoDuration,
                            crop = state.settings.cropThumbnails,
                            onTap = { openOrToggle(item.medium) },
                            onHold = { if (canSelect) viewModel.toggle(item.medium.id) },
                        )
                    }
                }
            }

            if (state.settings.fastScroll) {
                FastScroller(
                    grid = gridState,
                    rows = rows,
                    sections = sections,
                    label = stringResource(R.string.setting_fast_scroll),
                    modifier = Modifier.padding(top = if (overlay) barHeight else 0.dp, bottom = Spacing.base),
                ) { index ->
                    (state.items.getOrNull(index) as? GridItem.Header)?.let { headerLabel(it) }.orEmpty()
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

        if (state.selecting && state.target == null && pick == null) {
            ActionBar(
                layout = state.settings.selectionBar.only { action ->
                    when (action) {
                        BarAction.Rename -> state.selected.size == 1
                        BarAction.Edit, BarAction.Metadata -> single?.let { action.fits(it.type) } == true
                        else -> true
                    }
                },
                onAction = { action ->
                    when (action) {
                        BarAction.Share -> {
                            val media = viewModel.selectedMedia()
                            if (media.isNotEmpty()) {
                                context.startActivity(Intent.createChooser(shareIntent(media), null))
                            }
                        }
                        BarAction.Favorite -> viewModel.toggleFavorite()
                        BarAction.Copy -> fileAction = FileAction.Copy
                        BarAction.Move -> fileAction = FileAction.Move
                        BarAction.Rename -> fileAction = FileAction.Rename
                        BarAction.Edit -> single?.let {
                            viewModel.clearSelection()
                            onEdit(it)
                        }
                        BarAction.Metadata -> metadataFor = single
                        BarAction.CopyPath -> viewModel.copySelectedPaths { context.copyToClipboard(it) }
                        BarAction.Private -> privateMove = true
                        BarAction.Delete -> trashLauncher.launch(
                            IntentSenderRequest.Builder(viewModel.trashSelected()).build()
                        )
                        else -> Unit
                    }
                },
                modifier = Modifier
                    .background(GalleryTheme.colors.surface)
                    .padding(vertical = Spacing.base),
            )
        }
    }

    if (arranging) {
        LayoutDialog(
            settings = state.settings,
            custom = state.view.custom,
            onSort = viewModel::setSorting,
            onGroup = viewModel::setGrouping,
            onColumns = viewModel::setColumns,
            onReset = viewModel::resetView,
            onDismiss = { arranging = false },
        )
    }

    MetadataEditor(
        medium = metadataFor,
        onDismiss = {
            metadataFor = null
            viewModel.clearSelection()
        },
    )

    if (privateMove) {
        MoveToPrivate(
            media = remember { viewModel.selectedMedia() },
            onDone = {
                privateMove = false
                viewModel.clearSelection()
            },
            onDismiss = { privateMove = false },
        )
    }

    FolderRename(
        folder = if (renamingFolder) FolderToRename(viewModel.bucketId, state.title) else null,
        onRenamed = onFolderRenamed,
        onDismiss = { renamingFolder = false },
    )

    FileActions(
        action = fileAction,
        media = if (fileAction == null) emptyList() else viewModel.selectedMedia(),
        target = state.target,
        onDone = {
            fileAction = null
            viewModel.clearSelection()
            if (state.target != null) onBack()
        },
        onDismiss = { fileAction = null },
    )
}

@Composable
private fun BrowseBar(
    title: String,
    subtitle: String,
    island: Boolean,
    titleFaded: Boolean,
    onBack: () -> Unit,
    menu: @Composable () -> Unit,
) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 14.dp, top = islandGap(island), bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(islandGap(island)),
    ) {
        BackAction(onClick = onBack, modifier = Modifier.island(island))
        Column(Modifier.weight(1f).padding(horizontal = 4.dp).fadedOut(titleFaded)) {
            Text(
                title,
                style = GalleryTheme.type.title.shadowed(island),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle, style = GalleryTheme.type.meta.shadowed(island), color = colors.textMuted)
        }
        menu()
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    island: Boolean,
    hint: String,
    onClose: () -> Unit,
    actionEnabled: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = Spacing.screen, top = islandGap(island), bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(islandGap(island)),
    ) {
        BackAction(onClick = onClose, modifier = Modifier.island(island))
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(stringResource(R.string.selection_count, count), style = GalleryTheme.type.title.shadowed(island), color = colors.accent)
            Text(hint, style = GalleryTheme.type.meta.shadowed(island), color = colors.textMuted)
        }
        Text(
            actionLabel,
            style = GalleryTheme.type.label,
            color = if (actionEnabled) colors.text else colors.textMuted,
            modifier = Modifier.island(island).clickable(enabled = actionEnabled, onClick = onAction).padding(8.dp),
        )
    }
}

private fun Context.copyToClipboard(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.action_copy_path), text))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, R.string.paths_copied, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun headerLabel(header: GridItem.Header): String {
    return when (header.kind) {
        HeaderKind.Today -> stringResource(R.string.group_today)
        HeaderKind.Yesterday -> stringResource(R.string.group_yesterday)
        HeaderKind.Month -> header.date.format(DateTimeFormatter.ofPattern("LLLL yyyy", LocalConfiguration.current.locales[0]))
        HeaderKind.Day -> dateLabel(header.date)
    }
}

@Composable
private fun GroupHeader(header: GridItem.Header) {
    val label = headerLabel(header)
    Row(
        modifier = Modifier.padding(start = 13.dp, top = 14.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(Spacing.base),
    ) {
        Text(label, style = GalleryTheme.type.label, color = GalleryTheme.colors.text)
        Text(formatCount(header.count), style = GalleryTheme.type.meta, color = GalleryTheme.colors.textFaint)
    }
}

@Composable
internal fun MediaTile(
    medium: Medium,
    selected: Boolean,
    selecting: Boolean,
    showDuration: Boolean,
    crop: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
) {
    val colors = GalleryTheme.colors
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(if (selected) colors.accent else Color.Transparent, RoundedCornerShape(4.dp))
            .semantics(mergeDescendants = true) {
                this.selected = selected
                onClick { onTap(); true }
                onLongClick { onHold(); true }
            },
    ) {
        MediaThumbnail(
            model = medium.uri,
            crop = crop,
            description = medium.name,
            modifier = Modifier.fillMaxSize().then(if (selected) Modifier.padding(SELECTION_BORDER) else Modifier),
        )
        if (medium.type == MediaType.Video && showDuration) {
            Text(
                formatDuration(medium.durationMs),
                style = GalleryTheme.type.meta,
                color = Color(0xFFEDEDEF),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .background(Color(0x990B0B0C), RoundedCornerShape(2.dp))
                    .padding(horizontal = 4.dp),
            )
        }
        if (medium.isFavorite) {
            Icon(
                GalleryIcons.Heart,
                contentDescription = null,
                tint = Color(0xFFEDEDEF),
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(12.dp),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .size(17.dp)
                    .background(colors.accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(GalleryIcons.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(11.dp))
            }
        }
        if (selecting && !selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .size(17.dp)
                    .clip(CircleShape)
                    .background(Color(0x660B0B0C)),
            )
        }
    }
}

private val SELECTION_BORDER = 3.dp
private val AUTO_SCROLL_EDGE = 64.dp
private const val AUTO_SCROLL_SPEED = 24f

private fun Modifier.gridGestures(
    grid: LazyGridState,
    contentOrigin: () -> IntOffset,
    onTap: (Long) -> Unit,
    onLongPress: (Long) -> Unit,
    onSlide: (point: Offset, height: Int) -> Unit,
    onSlideEnd: () -> Unit,
) = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val id = grid.mediumAt(down.position, contentOrigin()) ?: return@awaitEachGesture
        var held = true
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                held = false
                if (change == null || change.isConsumed) break
                if (!change.pressed) { onTap(id); break }
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                held = true
            }
        }
        if (!held) return@awaitEachGesture
        onLongPress(id)
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            change.consume()
            if (!change.pressed) break
            onSlide(change.position, size.height)
        }
        onSlideEnd()
    }
}

private val GridItem.key: Any
    get() = when (this) {
        is GridItem.Header -> date
        is GridItem.Item -> medium.id
    }

private fun LazyGridState.mediumAt(point: Offset, contentOrigin: IntOffset): Long? =
    layoutInfo.visibleItemsInfo.firstOrNull { isUnder(point, contentOrigin, it.offset, it.size) }?.key as? Long

internal fun isUnder(point: Offset, contentOrigin: IntOffset, itemOffset: IntOffset, itemSize: IntSize) =
    IntRect(contentOrigin + itemOffset, itemSize).contains(point.round())

private fun shareIntent(media: List<Medium>) = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
    type = if (media.all { it.type == MediaType.Video }) "video/*" else "*/*"
    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(media.map(Medium::uri)))
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
