package app.simplifymy.gallery.feature.settings

import app.simplifymy.gallery.ui.component.settingHint
import app.simplifymy.gallery.ui.component.ScreenHeader
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import app.simplifymy.gallery.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.model.FolderEntry
import app.simplifymy.gallery.core.model.FolderNode
import app.simplifymy.gallery.core.model.FolderTreeRow
import app.simplifymy.gallery.core.model.flattenTree
import app.simplifymy.gallery.core.model.folderTree
import app.simplifymy.gallery.ui.component.CheckBox
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IgnoredFoldersUiState(
    val folders: List<FolderEntry> = emptyList(),
    val ignored: Set<Long> = emptySet(),
    val edited: Set<Long>? = null,
    val rows: List<FolderTreeRow> = emptyList(),
) {
    val checked: Set<Long> get() = edited ?: ignored
    val dirty: Boolean get() = edited != null && edited != ignored

    fun isChecked(node: FolderNode): Boolean = node.bucketIds.all { it in checked }
    fun isPartial(node: FolderNode): Boolean = !isChecked(node) && node.bucketIds.any { it in checked }
}

@HiltViewModel
class IgnoredFoldersViewModel @Inject constructor(
    private val repository: MediaRepository,
) : ViewModel() {

    private val edits = MutableStateFlow<Set<Long>?>(null)

    val state: StateFlow<IgnoredFoldersUiState> =
        combine(
            repository.folderEntries,
            repository.ignoredFolders.map { list -> list.map { it.bucketId }.toSet() },
            edits,
        ) { folders, ignored, edited -> IgnoredFoldersUiState(folders, ignored, edited, flattenTree(folderTree(folders))) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IgnoredFoldersUiState())

    fun toggle(node: FolderNode) {
        val current = state.value
        edits.value = if (current.isChecked(node)) current.checked - node.bucketIds.toSet() else current.checked + node.bucketIds
    }

    fun save() = viewModelScope.launch {
        val current = state.first()
        repository.setIgnoredFolders(current.folders, current.checked)
        edits.value = null
    }
}

@Composable
fun IgnoredFoldersScreen(onBack: () -> Unit, viewModel: IgnoredFoldersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = GalleryTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        ScreenHeader(stringResource(R.string.ignored_title), onBack) {
            Text(
                stringResource(R.string.action_save),
                style = GalleryTheme.type.body.copy(fontWeight = FontWeight.Medium),
                color = colors.onAccent,
                modifier = Modifier
                    .alpha(if (state.dirty) 1f else 0.38f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(ControlRadius))
                    .background(colors.accent)
                    .clickable(enabled = state.dirty, onClick = viewModel::save)
                    .wrapContentHeight()
                    .padding(horizontal = 14.dp),
            )
        }

        Text(
            stringResource(R.string.ignored_hint, state.checked.size),
            style = settingHint,
            color = colors.textMuted,
            modifier = Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = 4.dp, bottom = 12.dp),
        )

        LazyColumn {
            items(state.rows, key = { it.node.key }) { row ->
                val inherited = row.parent?.let(state::isChecked) == true
                IgnoreRow(
                    row = row,
                    checked = state.isChecked(row.node),
                    partial = state.isPartial(row.node),
                    inherited = inherited,
                ) { viewModel.toggle(row.node) }
            }
        }
    }
}

private val TreeIndent = 28.dp
private val BoxSize = 22.dp
private val BoxGap = 12.dp

@Composable
private fun IgnoreRow(row: FolderTreeRow, checked: Boolean, partial: Boolean, inherited: Boolean, onClick: () -> Unit) {
    val colors = GalleryTheme.colors
    val folder = row.node
    val lineColor = colors.hairline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) colors.surface else colors.background)
            .clickable(onClick = onClick)
            .treeGuides(row, lineColor)
            .heightIn(min = 48.dp)
            .padding(start = Spacing.screen + TreeIndent * row.depth, end = Spacing.screen),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BoxGap),
    ) {
        CheckBox(checked, partial = partial, inherited = inherited)
        Column(Modifier.weight(1f)) {
            Text(
                folder.name,
                style = GalleryTheme.type.body,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (folder.path.isNotEmpty()) {
                Text(
                    folder.path,
                    style = GalleryTheme.type.meta,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
            }
        }
        Text(formatCount(folder.itemCount), style = GalleryTheme.type.meta, color = colors.textMuted)
    }
}

private fun Modifier.treeGuides(row: FolderTreeRow, color: Color): Modifier = drawBehind {
    val stroke = 1.dp.toPx()
    val centerY = size.height / 2
    fun lineX(level: Int) = (Spacing.screen + TreeIndent * level + BoxSize / 2).toPx()
    row.guides.forEachIndexed { level, continues ->
        val x = lineX(level)
        if (level == row.depth - 1) {
            drawLine(color, Offset(x, 0f), Offset(x, if (continues) size.height else centerY), stroke)
            drawLine(color, Offset(x, centerY), Offset((Spacing.screen + TreeIndent * row.depth - 6.dp).toPx(), centerY), stroke)
        } else if (continues) {
            drawLine(color, Offset(x, 0f), Offset(x, size.height), stroke)
        }
    }
    if (row.node.children.isNotEmpty()) {
        val x = lineX(row.depth)
        drawLine(color, Offset(x, centerY + (BoxSize / 2 + 4.dp).toPx()), Offset(x, size.height), stroke)
    }
}
