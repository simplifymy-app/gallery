package app.simplifymy.gallery.feature.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import app.simplifymy.gallery.ui.component.AccentPicker
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.MenuEntry
import app.simplifymy.gallery.ui.component.OverflowMenu
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import kotlin.math.roundToInt
import kotlin.math.sign

const val DISABLED = 0.38f
const val SELECTED = 0.16f

fun TextStyle.scaled(factor: Float) = copy(fontSize = fontSize * factor)

fun signed(value: Int) = when {
    value > 0 -> "+$value"
    value < 0 -> "−${-value}"
    else -> "0"
}

@Composable
fun ValueSlider(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    labelWidth: Dp = 84.dp,
    height: Dp = Spacing.hitTarget,
    readout: String = if (range.first < 0) signed(value) else "$value",
    ticks: Int = 0,
    enabled: Boolean = true,
    track: (DrawScope.() -> Unit)? = null,
) {
    val colors = GalleryTheme.colors
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    val span = (range.last - range.first).toFloat()
    val fraction = (value - range.first) / span
    val origin = ((0 - range.first) / span).coerceIn(0f, 1f)
    val inset = 12.dp
    fun valueAt(x: Float, width: Int, pad: Float): Int =
        (range.first + ((x - pad) / (width - pad * 2)).coerceIn(0f, 1f) * span).roundToInt()
    fun moveTo(next: Int) {
        if (next == current) return
        if (range.first < 0 && (next == 0 || current.sign * next.sign < 0)) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        change(next)
    }

    Row(
        modifier = modifier.fillMaxWidth().height(height).alpha(if (enabled) 1f else DISABLED),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (labelWidth > 0.dp) {
            Text(
                label,
                style = GalleryTheme.type.label,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(labelWidth),
            )
        }
        Canvas(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .semantics { contentDescription = label }
                .then(
                    if (!enabled) Modifier else Modifier
                        .pointerInput(range) {
                            val pad = inset.toPx()
                            detectTapGestures(
                                onDoubleTap = { change(0.coerceIn(range)) },
                                onTap = { change(valueAt(it.x, size.width, pad)) },
                            )
                        }
                        .pointerInput(range) {
                            val pad = inset.toPx()
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    start()
                                    moveTo(valueAt(it.x, size.width, pad))
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    moveTo(valueAt(change.position.x, size.width, pad))
                                },
                                onDragEnd = { end() },
                                onDragCancel = { end() },
                            )
                        }
                )
        ) {
            val pad = inset.toPx()
            val width = size.width - pad * 2
            val middle = size.height / 2f
            val thick = 4.dp.toPx()
            val x = { at: Float -> pad + width * at }
            if (ticks > 0) {
                (0..ticks).forEach { tick ->
                    val tx = x(tick / ticks.toFloat())
                    drawLine(colors.textMuted.copy(alpha = 0.6f), Offset(tx, middle - 6.dp.toPx()), Offset(tx, middle + 6.dp.toPx()), 1.dp.toPx())
                }
            }
            if (track != null) {
                track()
            } else {
                drawLine(colors.hairline, Offset(x(0f), middle), Offset(x(1f), middle), thick, StrokeCap.Round)
                drawLine(colors.accent, Offset(x(origin), middle), Offset(x(fraction), middle), thick, StrokeCap.Round)
            }
            if (range.first < 0) {
                drawLine(colors.textMuted, Offset(x(origin), middle - 6.dp.toPx()), Offset(x(origin), middle + 6.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(colors.surface, radius = 12.dp.toPx(), center = Offset(x(fraction), middle))
            drawCircle(colors.accent, radius = 8.dp.toPx(), center = Offset(x(fraction), middle))
        }
        Text(
            readout,
            style = GalleryTheme.type.meta,
            color = colors.text,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(44.dp),
        )
    }
}

fun DrawScope.hueTrack(from: Float, to: Float) {
    val stops = (0..12).map { step ->
        val rgb = hueColor(from + (to - from) * step / 12f)
        Color(rgb[0], rgb[1], rgb[2])
    }
    val pad = 12.dp.toPx()
    val middle = size.height / 2f
    drawLine(Brush.horizontalGradient(stops, startX = pad, endX = size.width - pad), Offset(pad, middle), Offset(size.width - pad, middle), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
}

@Composable
fun ToolItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(66.dp),
    value: String? = null,
    enabled: Boolean = true,
) {
    val colors = GalleryTheme.colors
    Column(
        modifier = modifier
            .height(if (value != null) 80.dp else 64.dp)
            .alpha(if (enabled) 1f else DISABLED)
            .clip(RoundedCornerShape(ControlRadius))
            .background(if (selected) colors.accent.copy(alpha = SELECTED) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.text,
            modifier = Modifier.iconSize(22.dp),
        )
        Text(
            label,
            style = SMALL_LABEL,
            color = if (selected) colors.text else colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (value != null) {
            Text(value, style = GalleryTheme.type.meta, color = colors.textMuted, maxLines = 1, modifier = Modifier.height(14.dp))
        }
    }
}

private val SMALL_LABEL: TextStyle @Composable get() = GalleryTheme.type.label.copy(fontSize = GalleryTheme.type.label.fontSize * 0.885f)

@Composable
fun PhotoTile(
    bitmap: Bitmap?,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    overlay: (DrawScope.() -> Unit)? = null,
) {
    val colors = GalleryTheme.colors
    Column(
        modifier = Modifier
            .width(66.dp)
            .clip(RoundedCornerShape(ControlRadius))
            .clickable(onClick = onClick)
            .padding(top = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier
                .size(60.dp)
                .then(if (selected) Modifier.ring(colors.accent) else Modifier)
                .clip(RoundedCornerShape(ControlRadius))
                .background(colors.surfaceAlt)
        ) {
            if (bitmap != null) {
                val image = remember(bitmap) { bitmap.asImageBitmap() }
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (overlay != null) Canvas(Modifier.fillMaxSize()) { overlay() }
        }
        Text(
            label,
            style = SMALL_LABEL,
            color = if (selected) colors.text else colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ResetTile(onClick: () -> Unit) {
    val colors = GalleryTheme.colors
    Column(
        modifier = Modifier.width(66.dp).clickable(onClick = onClick).padding(top = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            Modifier.size(60.dp).clip(RoundedCornerShape(ControlRadius)).background(colors.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            Icon(GalleryIcons.Reset, contentDescription = null, tint = colors.textMuted, modifier = Modifier.iconSize(20.dp))
        }
        Text(stringResource(R.string.action_reset), style = SMALL_LABEL, color = colors.textMuted)
    }
}

fun Modifier.ring(color: Color) = drawWithContent {
    drawContent()
    val gap = 2.dp.toPx()
    val stroke = 2.dp.toPx()
    val reach = gap + stroke / 2f
    val radius = 4.dp.toPx() + reach
    drawRoundRect(
        color = color,
        topLeft = Offset(-reach, -reach),
        size = Size(size.width + reach * 2, size.height + reach * 2),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
        style = DrawStroke(width = stroke),
    )
}

@Composable
fun EditorChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = GalleryTheme.type.body.copy(fontWeight = FontWeight.Medium),
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = GalleryTheme.colors
    Box(
        modifier = modifier.height(Spacing.hitTarget).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(ControlRadius))
                .background(if (selected) colors.accent else colors.surfaceAlt)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides if (selected) colors.onAccent else colors.textMuted) { leading?.invoke() }
            Text(label, style = style, color = if (selected) colors.onAccent else colors.textMuted, maxLines = 1)
        }
    }
}

@Composable
fun <T> ChipRow(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    leading: (@Composable (T) -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { option ->
            EditorChip(
                label = label(option),
                selected = option == selected,
                onClick = { onSelect(option) },
                leading = leading?.let { { it(option) } },
            )
        }
    }
}

@Composable
fun TileRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(PaddingValues(horizontal = 13.dp)),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

@Composable
fun ToolFooter(title: String, onCancel: () -> Unit, onDone: () -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(GalleryIcons.Close, onClick = onCancel, label = stringResource(R.string.action_cancel), tint = colors.textMuted)
        Text(
            title,
            style = GalleryTheme.type.title,
            color = colors.text,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        IconAction(GalleryIcons.Check, onClick = onDone, label = stringResource(R.string.action_done), tint = colors.accent)
    }
}

@Composable
fun SwatchDot(color: Int, selected: Boolean, onClick: () -> Unit, label: String? = null, size: Dp = 28.dp) {
    val colors = GalleryTheme.colors
    Box(
        Modifier
            .size(Spacing.hitTarget)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size + 12.dp)) {
            val radius = (size / 2).toPx()
            drawCircle(Color(color), radius = radius)
            drawCircle(colors.text.copy(alpha = 0.22f), radius = radius, style = DrawStroke(width = 1.dp.toPx()))
            if (selected) drawCircle(colors.text, radius = radius + 4.dp.toPx(), style = DrawStroke(width = 2.dp.toPx()))
        }
    }
}

private val SPECTRUM = listOf(0xFFE0574A, 0xFFE6CB5C, 0xFF5FBF8F, 0xFF5CC4C4, 0xFF6E8BFF, 0xFFD96A8B, 0xFFE0574A).map { Color(it) }

@Composable
fun InkRow(selected: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    var picking by remember { mutableStateOf(false) }
    var custom by remember { mutableIntStateOf(if (selected in INKS) CUSTOM_INK else selected) }
    val colors = GalleryTheme.colors
    val label = stringResource(R.string.ink_custom)
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp).alpha(if (enabled) 1f else DISABLED),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        INKS.forEach { ink ->
            SwatchDot(ink, selected = enabled && ink == selected, onClick = { if (enabled) onPick(ink) })
        }
        Box(
            Modifier
                .size(Spacing.hitTarget)
                .clip(CircleShape)
                .clickable(enabled = enabled) { picking = true }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(40.dp)) {
                val radius = 14.dp.toPx()
                drawCircle(Brush.sweepGradient(SPECTRUM), radius = radius)
                drawCircle(Color(custom), radius = 7.dp.toPx())
                if (enabled && selected !in INKS) drawCircle(colors.text, radius = radius + 4.dp.toPx(), style = DrawStroke(width = 2.dp.toPx()))
            }
        }
    }
    if (picking) {
        DialogCard(title = label, onDismiss = { picking = false }) {
            AccentPicker(custom, onChange = {
                custom = it
                onPick(it)
            }, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

private const val CUSTOM_INK = 0xFFD96A8B.toInt()

@Composable
fun EditorTopBar(
    canSave: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    closeMenu: Boolean,
    onClose: () -> Unit,
    onDismissCloseMenu: () -> Unit,
    onDiscard: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onReset: () -> Unit,
    onSave: () -> Unit,
) {
    val colors = GalleryTheme.colors
    Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp)) {
        Box(Modifier.align(Alignment.CenterStart)) {
            IconAction(GalleryIcons.Close, onClick = onClose, label = stringResource(R.string.action_close))
            DropdownMenu(
                expanded = closeMenu,
                onDismissRequest = onDismissCloseMenu,
                shape = RoundedCornerShape(6.dp),
                containerColor = colors.surfaceAlt,
            ) {
                MenuEntry(stringResource(R.string.editor_save_changes), onClick = onSave)
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.editor_discard_changes), style = GalleryTheme.type.body, color = colors.danger) },
                    onClick = onDiscard,
                )
                MenuEntry(stringResource(R.string.action_cancel), onClick = onDismissCloseMenu)
            }
        }
        Row(Modifier.align(Alignment.Center)) {
            IconAction(
                GalleryIcons.Undo,
                onClick = onUndo,
                label = stringResource(R.string.action_undo),
                enabled = canUndo,
            )
            IconAction(
                GalleryIcons.Redo,
                onClick = onRedo,
                label = stringResource(R.string.action_redo),
                enabled = canRedo,
            )
        }
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
            OverflowMenu(tint = colors.textMuted) { dismiss ->
                MenuEntry(stringResource(R.string.editor_reset_all)) {
                    onReset()
                    dismiss()
                }
            }
            Text(
                stringResource(R.string.action_save),
                style = GalleryTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onAccent,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .alpha(if (canSave) 1f else DISABLED)
                    .clip(RoundedCornerShape(ControlRadius))
                    .background(colors.accent)
                    .clickable(enabled = canSave, onClick = onSave)
                    .height(36.dp)
                    .wrapContentHeight()
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
fun <T> TabBar(
    tabs: List<T>,
    selected: T,
    onPick: (T) -> Unit,
    label: @Composable (T) -> String,
    icon: (T) -> ImageVector,
) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .drawTopHairline(colors.hairline),
    ) {
        tabs.forEach { tab ->
            val on = tab == selected
            val name = label(tab)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .then(if (on) Modifier.drawTopHairline(colors.accent, 2.dp) else Modifier)
                    .clickable { onPick(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            ) {
                Icon(
                    icon(tab),
                    contentDescription = name,
                    tint = if (on) colors.accent else colors.textMuted,
                    modifier = Modifier.iconSize(20.dp),
                )
                Text(
                    name,
                    style = GalleryTheme.type.label.copy(fontSize = GalleryTheme.type.label.fontSize * 0.85f),
                    color = if (on) colors.text else colors.textMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

fun Modifier.drawTopHairline(color: Color, thickness: Dp = 1.dp) = drawWithContent {
    drawContent()
    drawRect(color = color, size = Size(size.width, thickness.toPx()))
}
