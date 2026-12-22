package app.simplifymy.gallery.ui.component

import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import app.simplifymy.gallery.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.widthIn
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme

@Composable
fun OverflowMenu(
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = GalleryTheme.colors.text,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconAction(GalleryIcons.More, onClick = { open = true }, label = stringResource(R.string.action_more), tint = tint)
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(6.dp),
            containerColor = GalleryTheme.colors.surface,
            border = BorderStroke(1.dp, GalleryTheme.colors.hairline),
            modifier = Modifier.clip(RoundedCornerShape(6.dp)),
        ) {
            content { open = false }
        }
    }
}

@Composable
fun MenuEntry(
    label: String,
    value: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val afterPress = rememberAfterPress(onClick)
    DropdownMenuItem(
        text = {
            Text(label, style = GalleryTheme.type.body, color = GalleryTheme.colors.text)
        },
        leadingIcon = icon?.let {
            { Icon(it, contentDescription = null, tint = GalleryTheme.colors.textMuted, modifier = Modifier.iconSize(18.dp)) }
        },
        trailingIcon = value?.let {
            {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(ControlRadius))
                        .background(GalleryTheme.colors.surfaceAlt)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(it, style = GalleryTheme.type.meta, color = GalleryTheme.colors.textMuted)
                }
            }
        },
        onClick = afterPress,
    )
}

@Composable
fun <T> DropdownSetting(
    label: String,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionLabel: @Composable (T) -> String = { it.toString() },
) {
    SettingRow(label = label, modifier = modifier) {
        DropdownField(options, selected, onSelect, label = label, optionLabel = optionLabel)
    }
}

@Composable
fun <T> DropdownField(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    minWidth: Dp = 148.dp,
    optionLabel: @Composable (T) -> String = { it.toString() },
) {
    var open by remember { mutableStateOf(false) }
    val colors = GalleryTheme.colors
    val shape = RoundedCornerShape(ControlRadius)
    val text = GalleryTheme.type.body.copy(fontWeight = FontWeight.Medium)
    Box(modifier) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .widthIn(min = minWidth)
                .clip(shape)
                .background(colors.surfaceAlt)
                .border(1.dp, colors.hairline, shape)
                .clickable(onClickLabel = label) { open = true }
                .padding(start = 12.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(optionLabel(selected), style = text, color = colors.text, maxLines = 1, modifier = Modifier.padding(end = 12.dp))
            Icon(
                GalleryIcons.Chevron,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.iconSize(16.dp).rotate(if (open) 180f else 0f),
            )
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = DpOffset(0.dp, 4.dp),
            shape = shape,
            containerColor = colors.surfaceAlt,
            border = BorderStroke(1.dp, colors.hairline),
            shadowElevation = 0.dp,
            modifier = Modifier.widthIn(min = 200.dp).padding(horizontal = 4.dp),
        ) {
            options.forEach { option ->
                val on = option == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(shape)
                        .background(if (on) colors.accent.copy(alpha = 0.16f) else Color.Transparent)
                        .selectable(selected = on, role = Role.RadioButton) {
                            onSelect(option)
                            open = false
                        }
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(optionLabel(option), style = GalleryTheme.type.body, color = colors.text, maxLines = 1, modifier = Modifier.weight(1f))
                    if (on) Icon(GalleryIcons.Check, contentDescription = null, tint = colors.accent, modifier = Modifier.iconSize(16.dp))
                }
            }
        }
    }
}
