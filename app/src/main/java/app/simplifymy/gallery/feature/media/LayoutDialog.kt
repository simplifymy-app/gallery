package app.simplifymy.gallery.feature.media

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
import app.simplifymy.gallery.core.model.MEDIA_COLUMN_RANGE
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.model.SortKey
import app.simplifymy.gallery.core.model.Sorting
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.ui.component.DialogButton
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.ui.component.DialogOption
import app.simplifymy.gallery.ui.component.DialogSection
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun LayoutDialog(
    settings: GallerySettings,
    custom: Boolean,
    onSort: (Sorting) -> Unit,
    onGroup: (Grouping) -> Unit,
    onColumns: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sorting = settings.sorting
    DialogCard(stringResource(R.string.menu_sort_layout), onDismiss) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            DialogSection(stringResource(R.string.menu_sort))
            SortKey.entries.forEach { key ->
                DialogOption(stringResource(key.labelRes), selected = key == sorting.key) { onSort(sorting.copy(key = key)) }
            }
            SegmentedPicker(
                options = listOf(false, true),
                selected = sorting.descending,
                onSelect = { onSort(sorting.copy(descending = it)) },
                modifier = Modifier.padding(top = Spacing.base),
            ) { stringResource(sorting.key.directionRes(it)) }
            DialogSection(stringResource(R.string.menu_group_by))
            SegmentedPicker(Grouping.entries, settings.grouping, onGroup) { stringResource(it.labelRes) }
            DialogSection(stringResource(R.string.setting_media_columns))
            SegmentedPicker(MEDIA_COLUMN_RANGE.toList(), settings.mediaColumns, onColumns)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.base, Alignment.End),
        ) {
            if (custom) {
                DialogButton(stringResource(R.string.sort_reset), filled = false, enabled = true) {
                    onReset()
                    onDismiss()
                }
            }
            DialogButton(stringResource(R.string.action_done), filled = true, enabled = true, onClick = onDismiss)
        }
    }
}
