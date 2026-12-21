package app.simplifymy.gallery.feature.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.formatDuration
import app.simplifymy.gallery.ui.formatSize
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun VideoPresetsPanel(state: VideoEditorUiState, viewModel: VideoEditorViewModel) {
    val edits = state.edits
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChipRow(
            options = listOf<PresetPack?>(null) + VIDEO_PACKS,
            selected = state.pack,
            onSelect = viewModel::pickPack,
            label = { pack -> pack?.let { stringResource(it.labelRes) } ?: stringResource(R.string.pack_all) },
        )
        TileRow {
            ResetTile { viewModel.pickPreset(null) }
            Preset.entries.filter { state.pack == null || it.pack == state.pack }.forEach { preset ->
                PhotoTile(
                    bitmap = state.presetThumbs[preset] ?: state.thumb,
                    label = stringResource(preset.labelRes),
                    selected = edits.preset == preset,
                    onClick = { viewModel.pickPreset(preset) },
                )
            }
        }
        if (edits.preset != null) {
            ValueSlider(
                label = stringResource(R.string.editor_intensity),
                value = edits.presetAmount,
                range = 0..100,
                onChange = viewModel::setPresetAmount,
                onStart = viewModel::beginGesture,
                onEnd = viewModel::endGesture,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }
    }
}

@Composable
fun VideoAdjustPanel(state: VideoEditorUiState, viewModel: VideoEditorViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TileRow {
            ToolItem(GalleryIcons.Reset, stringResource(R.string.action_reset), selected = false, onClick = viewModel::resetAdjustments)
            VIDEO_ADJUSTMENTS.forEach { adjustment ->
                ToolItem(
                    icon = adjustment.icon,
                    label = stringResource(adjustment.labelRes),
                    selected = state.adjustment == adjustment,
                    onClick = { viewModel.pickAdjustmentTool(adjustment) },
                )
            }
        }
        ValueSlider(
            label = stringResource(state.adjustment.labelRes),
            value = state.edits[state.adjustment],
            range = state.adjustment.range,
            onChange = { viewModel.setAdjustment(state.adjustment, it) },
            onStart = viewModel::beginGesture,
            onEnd = viewModel::endGesture,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

@Composable
fun TrimPanel(state: VideoEditorUiState, positionMs: Long, viewModel: VideoEditorViewModel, onSeek: (Long) -> Unit) {
    val colors = GalleryTheme.colors
    val type = GalleryTheme.type
    val edits = state.edits
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TrimStrip(
            frames = state.frames,
            durationMs = state.durationMs,
            edits = edits,
            positionMs = positionMs,
            onStart = {
                viewModel.setStart(it)
                onSeek(it)
            },
            onEnd = {
                viewModel.setEnd(it)
                onSeek(it)
            },
            onSeek = onSeek,
            onDragStart = viewModel::beginGesture,
            onDragEnd = viewModel::endGesture,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatClock(edits.startMs), style = type.meta, color = colors.textMuted)
            Text(formatClock(edits.endMs), style = type.meta, color = colors.textMuted)
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(Spacing.hitTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.video_length), style = type.label, color = colors.textMuted, modifier = Modifier.width(84.dp))
            Text("/ ${formatDuration(state.durationMs)}", style = type.meta, color = colors.textFaint, modifier = Modifier.weight(1f))
            Text(formatClock(edits.lengthMs), style = type.meta, color = colors.text)
        }
    }
}

private enum class TrimGrip { Start, End, Playhead }

@Composable
private fun TrimStrip(
    frames: List<Bitmap>,
    durationMs: Long,
    edits: VideoEdits,
    positionMs: Long,
    onStart: (Long) -> Unit,
    onEnd: (Long) -> Unit,
    onSeek: (Long) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
) {
    val colors = GalleryTheme.colors
    val clip by rememberUpdatedState(edits)
    val moveStart by rememberUpdatedState(onStart)
    val moveEnd by rememberUpdatedState(onEnd)
    val seek by rememberUpdatedState(onSeek)
    val begin by rememberUpdatedState(onDragStart)
    val finish by rememberUpdatedState(onDragEnd)
    val label = stringResource(R.string.editor_trim)
    val span = durationMs.coerceAtLeast(1L).toFloat()

    Box(
        Modifier
            .fillMaxWidth()
            .height(STRIP_HEIGHT)
            .systemGestureExclusion()
            .semantics { contentDescription = label }
            .pointerInput(durationMs) {
                detectTapGestures { seek(clampedTime(it.x, size.width, clip, durationMs)) }
            }
            .pointerInput(durationMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val reach = GRIP_REACH.toPx()
                    val toStart = abs(down.position.x - clip.startMs / span * size.width)
                    val toEnd = abs(down.position.x - clip.endMs / span * size.width)
                    val grip = when {
                        toStart <= reach && toStart <= toEnd -> TrimGrip.Start
                        toEnd <= reach -> TrimGrip.End
                        else -> TrimGrip.Playhead
                    }
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    val move = { change: PointerInputChange ->
                        change.consume()
                        val ms = (change.position.x / size.width * span).roundToInt().toLong().coerceIn(0L, durationMs)
                        when (grip) {
                            TrimGrip.Start -> moveStart(ms)
                            TrimGrip.End -> moveEnd(ms)
                            TrimGrip.Playhead -> seek(ms.coerceIn(clip.startMs, clip.endMs))
                        }
                    }
                    if (grip != TrimGrip.Playhead) begin()
                    move(slop)
                    horizontalDrag(slop.id, move)
                    if (grip != TrimGrip.Playhead) finish()
                }
            }
    ) {
        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(ControlRadius)).background(colors.surface)) {
            frames.forEach { frame ->
                val image = remember(frame) { frame.asImageBitmap() }
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxHeight())
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val left = edits.startMs / span * size.width
            val right = edits.endMs / span * size.width
            val grip = GRIP_WIDTH.toPx()
            val edge = 2.dp.toPx()
            val corner = CornerRadius(ControlRadius.toPx())
            val shade = colors.background.copy(alpha = SHADE)
            drawRect(shade, size = Size(left, size.height))
            drawRect(shade, topLeft = Offset(right, 0f), size = Size(size.width - right, size.height))
            drawRoundRect(
                colors.accent,
                topLeft = Offset(left + edge / 2f, edge / 2f),
                size = Size((right - left - edge).coerceAtLeast(0f), size.height - edge),
                cornerRadius = corner,
                style = DrawStroke(edge),
            )
            listOf(left, right - grip).forEach { x ->
                drawRoundRect(colors.accent, topLeft = Offset(x, 0f), size = Size(grip, size.height), cornerRadius = corner)
                drawLine(
                    colors.onAccent,
                    Offset(x + grip / 2f, size.height / 2f - 8.dp.toPx()),
                    Offset(x + grip / 2f, size.height / 2f + 8.dp.toPx()),
                    strokeWidth = edge,
                )
            }
            val head = positionMs.coerceIn(edits.startMs, edits.endMs) / span * size.width
            drawLine(colors.text, Offset(head, -4.dp.toPx()), Offset(head, size.height + 4.dp.toPx()), strokeWidth = edge)
        }
    }
}

private fun clampedTime(x: Float, width: Int, clip: VideoEdits, durationMs: Long): Long =
    (x / width * durationMs).toLong().coerceIn(clip.startMs, clip.endMs)

@Composable
fun RotatePanel(viewModel: VideoEditorViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        ToolItem(GalleryIcons.Reset, stringResource(R.string.action_reset), selected = false, onClick = viewModel::resetRotation)
        ToolItem(GalleryIcons.RotateLeft, stringResource(R.string.action_rotate_left), selected = false, onClick = { viewModel.rotate(false) })
        ToolItem(GalleryIcons.RotateRight, stringResource(R.string.action_rotate_right), selected = false, onClick = { viewModel.rotate(true) })
        ToolItem(GalleryIcons.Mirror, stringResource(R.string.action_mirror), selected = false, onClick = viewModel::mirror)
        ToolItem(GalleryIcons.FlipVertical, stringResource(R.string.action_flip_vertical), selected = false, onClick = viewModel::flipVertically)
    }
}

@Composable
fun SavePanel(state: VideoEditorUiState, viewModel: VideoEditorViewModel) {
    val colors = GalleryTheme.colors
    val type = GalleryTheme.type
    val options = state.saveOptions
    val edits = state.edits
    val frame = edits.croppedFrame(state.frame)
    val resolutions = resolutionsFor(frame)
    val output = outputSize(frame, options.resolution)
    val bytes = estimatedBytes(videoBitrate(output, options.quality), edits.lengthMs, sound = !edits.muted)
    val progress = state.progress
    Column(
        modifier = Modifier.fillMaxWidth().height(PANEL_HEIGHT).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        if (progress != null) {
            SaveRow(stringResource(R.string.video_saving)) {
                Box(Modifier.weight(1f).height(3.dp).background(colors.surfaceAlt)) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(colors.accent))
                }
                Text("${(progress * 100).roundToInt()}%", style = type.meta, color = colors.text)
            }
            Text(
                stringResource(R.string.action_cancel),
                style = type.label,
                color = colors.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(ControlRadius))
                    .background(colors.surface)
                    .clickable(onClick = viewModel::cancelSave)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            return@Column
        }
        SaveRow(stringResource(R.string.video_resolution)) {
            SegmentedPicker(
                options = resolutions,
                selected = options.resolution.takeIf { it in resolutions } ?: VideoResolution.Original,
                onSelect = viewModel::pickResolution,
                label = { if (it.edge == null) stringResource(R.string.crop_original) else it.label },
            )
        }
        SaveRow(stringResource(R.string.video_quality)) {
            SegmentedPicker(
                options = VideoQuality.entries,
                selected = options.quality,
                onSelect = viewModel::pickQuality,
                label = { stringResource(it.labelRes) },
            )
        }
        Text(
            "${output.width} × ${output.height} · ${formatDuration(edits.lengthMs)} · ≈ ${formatSize(bytes)} · MP4",
            style = type.meta,
            color = colors.textFaint,
            maxLines = 1,
        )
    }
}

@Composable
private fun SaveRow(label: String, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(Spacing.hitTarget),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = GalleryTheme.type.label, color = GalleryTheme.colors.textMuted, maxLines = 1, modifier = Modifier.width(84.dp))
        content()
    }
}

private val STRIP_HEIGHT = 60.dp
private val GRIP_WIDTH = 14.dp
private val GRIP_REACH = 28.dp
private const val SHADE = 0.72f
