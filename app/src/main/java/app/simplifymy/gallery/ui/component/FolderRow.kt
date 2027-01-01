package app.simplifymy.gallery.ui.component

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderRow(
    name: String,
    cover: Uri?,
    details: String?,
    columns: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pinned: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val colors = GalleryTheme.colors
    val single = columns == 1
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (single) 0.dp else ControlRadius))
            .background(if (selected) colors.accent.copy(alpha = 0.16f) else colors.background)
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = onLongClick)
            .then(if (onLongClick != null) Modifier.semantics { this.selected = selected } else Modifier)
            .padding(horizontal = if (single) Spacing.screen else 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (single) 14.dp else 8.dp),
    ) {
        MediaThumbnail(model = cover, modifier = Modifier.size(if (columns < 3) 48.dp else 36.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = GalleryTheme.type.label, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (details != null) {
                Text(details, style = GalleryTheme.type.meta, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (pinned) {
            Icon(
                GalleryIcons.Pin,
                contentDescription = stringResource(R.string.pinned),
                tint = colors.textMuted,
                modifier = Modifier.iconSize(if (single) 16.dp else 12.dp),
            )
        }
        if (single) trailing()
    }
}

fun folderRowEdge(columns: Int) = if (columns > 1) Spacing.base else 0.dp
