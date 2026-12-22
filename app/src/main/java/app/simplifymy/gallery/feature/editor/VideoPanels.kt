package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.border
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
    PanelColumn {
        ChipRow(
            options = listOf<PresetPack?>(null) + VIDEO_PACKS,
            selected = state.pack,
            onSelect = viewModel::pickPack,
            label = { pack -> pack?.let { stringResource(it.labelRes) } ?: stringResource(R.string.pack_all) },
        )
        TileRow {
            PhotoTile(state.thumb, stringResource(R.string.crop_original), edits.preset == null, { viewModel.pickPreset(null) })
            Preset.entries.filter { state.pack == null || it.pack == state.pack }.forEach { preset ->
                PhotoTile(
                    bitmap = state.presetThumbs[preset] ?: state.thumb,
                    label = stringResource(preset.labelRes),
                    selected = edits.preset == preset,
                    onClick = { viewModel.pickPreset(preset) },
                )
            }
        }
        ValueSlider(
            label = stringResource(R.string.editor_intensity),
            value = edits.presetAmount,
            range = 0..100,
            onChange = viewModel::setPresetAmount,
            onStart = viewModel::beginGesture,
            onEnd = viewModel::endGesture,
            modifier = Modifier.padding(SLIDER_PADDING),
            labelWidth = 0.dp,
            enabled = edits.preset != null,
        )
    }
}

@Composable
fun VideoAdjustPanel(state: VideoEditorUiState, viewModel: VideoEditorViewModel) {
    PanelColumn {
        ChipRow(
            options = VIDEO_GROUPS,
            selected = state.group,
            onSelect = viewModel::pickGroup,
            label = { stringResource(it.labelRes) },
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            VIDEO_ADJUSTMENTS.filter { it.videoGroup == state.group }.forEach { adjustment ->
                val value = state.edits[adjustment]
                ToolItem(
                    icon = adjustment.icon,
                    label = stringResource(adjustment.labelRes),
                    selected = state.adjustment == adjustment,
                    onClick = { viewModel.pickAdjustmentTool(adjustment) },
                    value = when {
                        value == 0 -> ""
                        adjustment.bipolar -> signed(value)
                        else -> "$value"
                    },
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
            modifier = Modifier.padding(SLIDER_PADDING),
            labelWidth = 0.dp,
        )
    }
}

@Composable
fun TrimPanel(state: VideoEditorUiState, positionMs: Long, viewModel: VideoEditorViewModel, onSeek: (Long) -> Unit) {
    val colors = GalleryTheme.colors
    val type = GalleryTheme.type
    val edits = state.edits
    val span = state.durationMs.coerceAtLeast(1L).toFloat()
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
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
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp).height(22.dp)) {
            val left = edits.startMs / span
            val right = 1f - edits.endMs / span
            val tight = (LABEL_ROOM - (1f - left - right)).coerceAtLeast(0f)
            val start = (left - tight / 2f).coerceIn(0f, left)
            val end = (right - tight / 2f - (tight / 2f - left).coerceAtLeast(0f)).coerceAtLeast(0f)
            Text(formatClock(edits.startMs), style = type.meta, color = colors.textMuted, modifier = Modifier.padding(start = maxWidth * start))
            Text(
                formatClock(edits.endMs),
                style = type.meta,
                color = colors.textMuted,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = maxWidth * end),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(Spacing.hitTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.video_length), style = type.body, color = colors.text, modifier = Modifier.weight(1f))
            Text(formatClock(edits.lengthMs), style = type.meta.let { it.copy(fontSize = it.fontSize * 1.25f) }, color = colors.text)
            Text("/ ${formatDuration(state.durationMs)}", style = type.meta, color = colors.textMuted)
        }
    }
}

private const val LABEL_ROOM = 0.36f

@Composable
fun VideoCropPanel(state: VideoEditorUiState, viewModel: VideoEditorViewModel) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically)) {
        RatioRow(state.edits.ratio, viewModel::pickRatio)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val action: @Composable (ImageVector, Int, () -> Unit) -> Unit = { icon, label, onClick ->
                ToolItem(icon, stringResource(label), selected = false, onClick = onClick, modifier = Modifier.weight(1f))
            }
            action(GalleryIcons.RotateLeft, R.string.crop_left) { viewModel.rotate(false) }
            action(GalleryIcons.RotateRight, R.string.crop_right) { viewModel.rotate(true) }
            action(GalleryIcons.Mirror, R.string.action_mirror, viewModel::mirror)
            action(GalleryIcons.FlipVertical, R.string.crop_flip, viewModel::flipVertically)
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
        Row(Modifier.fillMaxSize().clip(RoundedCornerShape(ControlRadius)).background(colors.surfaceAlt)) {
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
            val shade = colors.surface.copy(alpha = SHADE)
            drawRect(shade, size = Size(left, size.height))
            drawRect(shade, topLeft = Offset(right, 0f), size = Size(size.width - right, size.height))
            drawRect(colors.accent, topLeft = Offset(left, 0f), size = Size((right - left).coerceAtLeast(0f), edge))
            drawRect(colors.accent, topLeft = Offset(left, size.height - edge), size = Size((right - left).coerceAtLeast(0f), edge))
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
            drawLine(colors.surface, Offset(head, -5.dp.toPx()), Offset(head, size.height + 5.dp.toPx()), strokeWidth = edge * 2f)
            drawLine(colors.text, Offset(head, -5.dp.toPx()), Offset(head, size.height + 5.dp.toPx()), strokeWidth = edge, cap = StrokeCap.Round)
        }
    }
}

private fun clampedTime(x: Float, width: Int, clip: VideoEdits, durationMs: Long): Long =
    (x / width * durationMs).toLong().coerceIn(clip.startMs, clip.endMs)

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
    val shape = RoundedCornerShape(ControlRadius)
    val info = "${output.width} × ${output.height} · ${formatDuration(edits.lengthMs)} · ≈ ${formatSize(bytes)} · MP4"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 236.dp)
            .background(colors.surface)
            .drawTopHairline(colors.hairline)
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
    ) {
        if (progress != null) {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Text(stringResource(R.string.video_saving), style = type.body, color = colors.text, modifier = Modifier.weight(1f))
                Text("${(progress * 100).roundToInt()}%", style = type.meta, color = colors.text)
            }
            Box(Modifier.padding(vertical = 16.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.hairline)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(colors.accent))
            }
            Text(info, style = type.meta, color = colors.textMuted, maxLines = 1, modifier = Modifier.padding(bottom = 24.dp))
            Text(
                stringResource(R.string.action_cancel),
                style = type.body.copy(fontWeight = FontWeight.Medium),
                color = colors.text,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Spacing.hitTarget)
                    .clip(shape)
                    .background(colors.surfaceAlt)
                    .border(1.dp, colors.hairline, shape)
                    .clickable(onClick = viewModel::cancelSave)
                    .wrapContentHeight(),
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
        Text(info, style = type.meta, color = colors.textMuted, maxLines = 1, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
        Text(
            stringResource(R.string.action_save),
            style = type.body.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onAccent,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(Spacing.hitTarget)
                .clip(shape)
                .background(colors.accent)
                .clickable(onClick = viewModel::save)
                .wrapContentHeight(),
        )
    }
}

@Composable
private fun SaveRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, style = GalleryTheme.type.body, color = GalleryTheme.colors.text, maxLines = 1, modifier = Modifier.weight(1f))
        content()
    }
}

private val STRIP_HEIGHT = 60.dp
private val GRIP_WIDTH = 14.dp
private val GRIP_REACH = 28.dp
private const val SHADE = 0.76f
