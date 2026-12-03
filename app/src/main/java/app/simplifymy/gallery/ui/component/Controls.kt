package app.simplifymy.gallery.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun IconAction(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    tint: Color = GalleryTheme.colors.text,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(GalleryTheme.hitTarget)
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(ControlRadius))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.iconSize(20.dp))
    }
}

private const val PRESS_FEEDBACK_MILLIS = 120L

@Composable
fun rememberAfterPress(action: () -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(action)
    val wait = if (GalleryTheme.touchFeedback) PRESS_FEEDBACK_MILLIS else 0L
    val pending = remember { mutableStateOf<Job?>(null) }
    return {
        if (pending.value?.isActive != true) {
            pending.value = scope.launch {
                delay(wait)
                latest()
            }
        }
    }
}

@Composable
fun BackAction(onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = GalleryTheme.colors.text) {
    IconAction(GalleryIcons.Back, onClick = rememberAfterPress(onClick), modifier = modifier, tint = tint)
}

@Composable
fun CheckBox(checked: Boolean, modifier: Modifier = Modifier, partial: Boolean = false, inherited: Boolean = false) {
    val colors = GalleryTheme.colors
    val filled = checked && !inherited
    val marked = checked || partial
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(RoundedCornerShape(ControlRadius))
            .background(if (filled) colors.accent else colors.background)
            .border(1.5.dp, if (marked) colors.accent else colors.textFaint, RoundedCornerShape(ControlRadius)),
        contentAlignment = Alignment.Center,
    ) {
        if (marked) {
            Icon(
                if (checked) GalleryIcons.Check else GalleryIcons.Minus,
                contentDescription = null,
                tint = if (filled) colors.onAccent else colors.accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun Modifier.island(on: Boolean): Modifier =
    if (on) background(GalleryTheme.colors.surface.copy(alpha = 0.55f), RoundedCornerShape(ControlRadius)) else this

fun islandGap(on: Boolean): Dp = if (on) 6.dp else 0.dp

@Composable
fun Modifier.fadedOut(faded: Boolean): Modifier {
    val opacity by animateFloatAsState(if (faded) 0f else 1f, label = "fadedOut")
    return graphicsLayer { alpha = opacity }
}

@Composable
fun TextStyle.shadowed(on: Boolean): TextStyle =
    if (on) copy(shadow = Shadow(GalleryTheme.colors.background.copy(alpha = 0.9f), blurRadius = 14f)) else this

@Composable
fun Chip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    trailingIcon: ImageVector? = null,
) {
    val colors = GalleryTheme.colors
    Row(
        modifier = modifier
            .sizeIn(minHeight = 32.dp)
            .clip(RoundedCornerShape(ControlRadius))
            .background(if (selected) colors.accent else colors.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val content = if (selected) colors.onAccent else colors.textMuted
        Text(label, style = GalleryTheme.type.label, color = content)
        if (trailingIcon != null) {
            Icon(trailingIcon, contentDescription = null, tint = content, modifier = Modifier.iconSize(12.dp))
        }
    }
}

@Composable
fun <T> SegmentedPicker(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (T) -> String = { it.toString() },
) {
    val colors = GalleryTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(colors.surface)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            Box(
                modifier = Modifier
                    .sizeIn(minWidth = 28.dp, minHeight = 28.dp)
                    .clip(RoundedCornerShape(ControlRadius))
                    .background(if (on) colors.accent else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    centeredArrows(label(option)),
                    style = GalleryTheme.type.label,
                    color = if (on) colors.onAccent else colors.textMuted,
                )
            }
        }
    }
}

private const val ARROW = '→'
private val ARROW_LIFT = BaselineShift(0.12f)

private fun centeredArrows(text: String): AnnotatedString = buildAnnotatedString {
    text.forEach { char ->
        if (char == ARROW) withStyle(SpanStyle(baselineShift = ARROW_LIFT)) { append(char) } else append(char)
    }
}

@Composable
fun ToggleRow(label: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = Spacing.screen, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = GalleryTheme.type.body, color = colors.text)
            if (hint != null) Text(hint, style = GalleryTheme.type.meta, color = colors.textFaint)
        }
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 23.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (checked) colors.accent else colors.surfaceAlt)
                .padding(2.5.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.size(18.dp).clip(CircleShape).background(if (checked) colors.onAccent else colors.textFaint))
        }
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        Text(
            title.uppercase(),
            style = GalleryTheme.type.section,
            color = GalleryTheme.colors.textFaint,
            modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 8.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
fun PickerRow(label: String, control: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = GalleryTheme.type.body, color = GalleryTheme.colors.text, modifier = Modifier.weight(1f))
        control()
    }
}
