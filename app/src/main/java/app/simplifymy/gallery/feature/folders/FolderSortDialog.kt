package app.simplifymy.gallery.feature.folders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSortKey
import app.simplifymy.gallery.core.model.FolderSorting
import app.simplifymy.gallery.ui.component.DialogButton
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.ui.component.DialogOption
import app.simplifymy.gallery.ui.component.DialogSection
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun FolderSortDialog(
    sorting: FolderSorting,
    layout: FolderLayout,
    columns: Int,
    onSort: (FolderSorting) -> Unit,
    onLayout: (FolderLayout) -> Unit,
    onColumns: (Int) -> Unit,
    onArrange: () -> Unit,
    onDismiss: () -> Unit,
) {
    DialogCard(stringResource(R.string.menu_sort_layout), onDismiss) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            DialogSection(stringResource(R.string.setting_folder_layout))
            SegmentedPicker(FolderLayout.entries, layout, onLayout) { stringResource(it.labelRes) }
            DialogSection(stringResource(R.string.menu_sort))
            FolderSortKey.entries.forEach { key ->
                DialogOption(stringResource(key.labelRes), selected = key == sorting.key) { onSort(sorting.copy(key = key)) }
            }
            sorting.key.directions?.let { directions ->
                SegmentedPicker(
                    options = listOf(false, true),
                    selected = sorting.descending,
                    onSelect = { onSort(sorting.copy(descending = it)) },
                    modifier = Modifier.padding(top = Spacing.base),
                ) { stringResource(directions.directionRes(it)) }
            }
            DialogSection(stringResource(R.string.setting_folder_columns))
            SegmentedPicker(layout.columnRange.toList(), columns, onColumns)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.base, Alignment.End),
        ) {
            if (sorting.key == FolderSortKey.Custom) {
                DialogButton(stringResource(R.string.menu_arrange_folders), filled = false, enabled = true) {
                    onArrange()
                    onDismiss()
                }
            }
            DialogButton(stringResource(R.string.action_done), filled = true, enabled = true, onClick = onDismiss)
        }
    }
}
