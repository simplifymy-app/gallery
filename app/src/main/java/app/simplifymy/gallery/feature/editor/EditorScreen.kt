package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState

import androidx.compose.foundation.clickable

import androidx.compose.foundation.layout.Row

import androidx.compose.ui.draw.alpha

import androidx.compose.ui.platform.LocalDensity

import androidx.compose.ui.text.style.TextOverflow

import app.simplifymy.gallery.ui.theme.ControlRadius

import app.simplifymy.gallery.ui.theme.Spacing

import android.widget.Toast

import android.graphics.Bitmap

import android.graphics.Paint

import androidx.activity.compose.BackHandler

import androidx.compose.foundation.Canvas

import androidx.compose.foundation.background

import androidx.compose.foundation.gestures.awaitEachGesture

import androidx.compose.foundation.gestures.awaitFirstDown

import androidx.compose.foundation.gestures.awaitLongPressOrCancellation

import androidx.compose.foundation.gestures.detectDragGestures

import androidx.compose.foundation.gestures.waitForUpOrCancellation

import androidx.compose.foundation.layout.Box

import androidx.compose.foundation.layout.Column

import androidx.compose.foundation.layout.WindowInsets

import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.foundation.layout.fillMaxHeight

import androidx.compose.foundation.layout.fillMaxSize

import androidx.compose.foundation.layout.fillMaxWidth

import androidx.compose.foundation.layout.height

import androidx.compose.foundation.layout.imePadding

import androidx.compose.foundation.layout.PaddingValues

import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.layout.safeDrawing

import androidx.compose.foundation.layout.size

import androidx.compose.foundation.layout.windowInsetsPadding

import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.material3.Text

import androidx.compose.runtime.Composable

import androidx.compose.runtime.LaunchedEffect

import androidx.compose.runtime.getValue

import androidx.compose.runtime.mutableStateOf

import androidx.compose.runtime.remember

import androidx.compose.runtime.setValue

import androidx.compose.ui.Alignment

import androidx.compose.ui.Modifier

import androidx.compose.ui.draw.clip

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.geometry.Rect

import androidx.compose.ui.geometry.Size

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke

import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

import androidx.compose.ui.graphics.nativeCanvas

import androidx.compose.ui.input.pointer.pointerInput

import androidx.compose.ui.platform.testTag

import androidx.compose.ui.res.stringResource

import androidx.compose.ui.unit.dp

import androidx.hilt.navigation.compose.hiltViewModel

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import app.simplifymy.gallery.R

import app.simplifymy.gallery.ui.component.GalleryIcons

import app.simplifymy.gallery.ui.theme.GalleryTheme


const val EDITOR_PREVIEW = "editor_preview"

enum class Overlay { None, Crop, Perspective, Text, Draw }

private val TOOL_PANEL_HEIGHT = 224.dp

@Composable
fun EditorScreen(
    onBack: () -> Unit,
    viewModel: EditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = GalleryTheme.colors
    var straightening by remember { mutableStateOf(false) }

    val context = LocalContext.current
    LaunchedEffect(state.notice) { state.notice?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    BackHandler(onBack = viewModel::requestClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
    ) {
        TopBar(state, viewModel)

        val overlay = overlayOf(state)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(if (overlay == Overlay.Crop || overlay == Overlay.Perspective) PaddingValues(CROP_MARGIN) else PaddingValues(vertical = 4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val shown = if (state.comparing) state.original else state.preview
            shown?.let { bitmap ->
                Preview(
                    source = bitmap,
                    edits = when {
                        state.comparing -> PhotoEdits()
                        overlay == Overlay.Perspective -> state.edits.oriented
                        else -> state.edits
                    },
                    overlay = overlay,
                    straightening = straightening,
                    comparable = state.tab.comparable,
                    state = state,
                    viewModel = viewModel,
                )
            }
        }

        StatusRow(state, viewModel)

        Box(
            Modifier
                .fillMaxWidth()
                .height(TOOL_PANEL_HEIGHT)
                .background(colors.surface)
                .drawTopHairline(colors.hairline)
                .padding(vertical = 8.dp),
        ) {
            when (state.tab) {
                EditorTab.Presets -> PresetsPanel(state, viewModel)
                EditorTab.Adjust -> AdjustPanel(state, viewModel)
                EditorTab.Effects -> EffectsPanel(state, viewModel)
                EditorTab.Crop -> CropPanel(state, viewModel) { straightening = it }
                EditorTab.Markup -> MarkupPanel(state, viewModel)
                EditorTab.Text -> TextPanel(state, viewModel)
            }
        }

        TabBar(
            tabs = EditorTab.entries,
            selected = state.tab,
            onPick = viewModel::pickTab,
            label = { stringResource(it.labelRes) },
            icon = { it.icon },
        )
    }
}

private val EditorTab.comparable: Boolean
    get() = this == EditorTab.Presets || this == EditorTab.Adjust || this == EditorTab.Effects

private fun overlayOf(state: EditorUiState): Overlay = when {
    state.comparing -> Overlay.None
    state.tab == EditorTab.Crop -> if (state.perspective) Overlay.Perspective else Overlay.Crop
    state.tab == EditorTab.Markup -> Overlay.Draw
    state.tab == EditorTab.Text -> Overlay.Text
    else -> Overlay.None
}

@Composable
private fun TopBar(state: EditorUiState, viewModel: EditorViewModel) {
    EditorTopBar(
        canSave = state.original != null && !state.saving,
        canUndo = state.canUndo,
        canRedo = state.canRedo,
        closeMenu = state.closeMenu,
        onClose = viewModel::requestClose,
        onDismissCloseMenu = viewModel::dismissCloseMenu,
        onDiscard = viewModel::discard,
        onUndo = viewModel::undo,
        onRedo = viewModel::redo,
        onReset = viewModel::reset,
        onSave = viewModel::save,
    )
}

@Composable
private fun StatusRow(state: EditorUiState, viewModel: EditorViewModel) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(Spacing.hitTarget).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            statusOf(state),
            style = GalleryTheme.type.meta,
            color = colors.textMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (state.tab.comparable) {
            Text(
                stringResource(R.string.editor_hold_to_compare),
                style = GalleryTheme.type.label,
                color = colors.textMuted,
                modifier = Modifier
                    .clip(RoundedCornerShape(ControlRadius))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            viewModel.compare(true)
                            waitForUpOrCancellation()
                            viewModel.compare(false)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
        if (state.tab != EditorTab.Crop) {
            val enabled = canReset(state)
            Text(
                stringResource(if (state.tab == EditorTab.Markup) R.string.markup_clear else R.string.action_reset),
                style = GalleryTheme.type.label,
                color = colors.textMuted,
                modifier = Modifier
                    .alpha(if (enabled) 1f else DISABLED)
                    .clip(RoundedCornerShape(ControlRadius))
                    .clickable(enabled = enabled, onClick = viewModel::resetTab)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            )
        }
    }
}

private fun canReset(state: EditorUiState): Boolean {
    val edits = state.edits
    return when (state.tab) {
        EditorTab.Presets -> when {
            state.cameraOpen -> edits.camera?.let { edits.cameraSettings != it.defaults() } == true || edits.dateStamp != null
            state.pack == PresetPack.Cameras -> edits.camera != null
            else -> edits.preset != null
        }
        EditorTab.Adjust -> when (state.group) {
            AdjustGroup.Curve -> edits.curves.isNotEmpty()
            AdjustGroup.Mix -> edits.hsl.isNotEmpty()
            AdjustGroup.Split -> edits.split != SplitTone()
            else -> state.group.adjustments.any { edits[it] != 0 }
        }
        EditorTab.Effects -> edits.effects.isNotEmpty() || edits.dateStamp != null
        EditorTab.Text -> edits.texts.firstOrNull { it.id == state.selectedText }?.let { it != TextLayer(id = it.id, text = it.text) } == true
        EditorTab.Markup -> edits.strokes.isNotEmpty()
        EditorTab.Crop -> false
    }
}

@Composable
private fun statusOf(state: EditorUiState): String {
    val edits = state.edits
    val resources = LocalContext.current.resources
    return when (state.tab) {
        EditorTab.Presets -> {
            val camera = edits.camera
            when {
                state.cameraOpen && camera != null -> {
                    val stock = FilmStock.entries[edits.cameraSettings.stock.coerceIn(FilmStock.entries.indices)]
                    "${stringResource(camera.labelRes)} · ${stringResource(stock.labelRes)}"
                }
                state.pack == PresetPack.Cameras -> stringResource(if (camera == null) R.string.camera_hint_pick else R.string.camera_hint_settings)
                edits.preset != null -> "${stringResource(edits.preset.labelRes)} · ${edits.presetAmount}%"
                else -> stringResource(R.string.crop_original)
            }
        }
        EditorTab.Adjust -> when (state.group) {
            AdjustGroup.Curve -> "${stringResource(R.string.editor_title_curves)} · ${stringResource(state.channel.labelRes)}"
            AdjustGroup.Mix -> "${stringResource(R.string.editor_title_hsl)} · ${stringResource(state.band.labelRes)}"
            AdjustGroup.Split -> "${stringResource(R.string.editor_title_split)} · ${stringResource(if (state.shadowTone) R.string.editor_shadows else R.string.editor_highlights)}"
            else -> {
                val adjustment = state.adjustment
                val value = edits[adjustment]
                val changed = Adjustment.entries.count { edits[it] != 0 }
                val shown = if (adjustment.bipolar) signed(value) else "$value"
                "${stringResource(adjustment.labelRes)} $shown · ${resources.getQuantityString(R.plurals.adjust_changed, changed, changed)}"
            }
        }
        EditorTab.Effects -> {
            val count = edits.effects.size + if (edits.dateStamp != null) 1 else 0
            resources.getQuantityString(R.plurals.effects_on, count, count)
        }
        EditorTab.Crop -> "${edits.ratio.labelRes?.let { stringResource(it) } ?: edits.ratio.label} · ${angleLabel(edits.straighten)}"
        EditorTab.Markup -> resources.getQuantityString(R.plurals.markup_marks, edits.strokes.size, edits.strokes.size)
        EditorTab.Text -> stringResource(R.string.text_gesture_hint)
    }
}

@Composable
private fun Preview(
    source: Bitmap,
    edits: PhotoEdits,
    overlay: Overlay,
    straightening: Boolean,
    comparable: Boolean,
    state: EditorUiState,
    viewModel: EditorViewModel,
) {
    val (frameWidth, frameHeight) = orientedSize(source.width, source.height, edits.turns)
    val cropping = overlay == Overlay.Crop || overlay == Overlay.Perspective
    val nib = state.nib * LocalDensity.current.density
    val window = if (cropping) FULL_FRAME else edits.crop
    val aspect = frameWidth * window.width / (frameHeight * window.height)
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    var live by remember { mutableStateOf(emptyList<Offset>()) }
    var canvas by remember { mutableStateOf(Size.Zero) }
    val drawing = overlay == Overlay.Draw
    val hiding = edits.strokes.any { it.tool.hides } || (drawing && state.markup.hides)
    val veils by produceState<Veils?>(null, source, hiding, edits.turns, edits.flipped, edits.straighten, edits.quad) {
        if (hiding) value = withContext(Dispatchers.Default) { veilsOf(source, edits, grading = null) }
    }

    Box(
        Modifier
            .aspectRatio(aspect)
            .then(if (aspect >= 1f) Modifier.fillMaxWidth() else Modifier.fillMaxHeight())
            .then(if (overlay == Overlay.Crop || overlay == Overlay.Perspective) Modifier else Modifier.clip(RoundedCornerShape(2.dp)))
            .testTag(EDITOR_PREVIEW)
            .then(
                if (!comparable) Modifier else Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (awaitLongPressOrCancellation(down.id) != null) {
                            viewModel.compare(true)
                            waitForUpOrCancellation()
                            viewModel.compare(false)
                        }
                    }
                }
            )
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!drawing) Modifier else Modifier.pointerInput(state.markup, state.ink, nib, window) {
                        val tool = state.markup
                        val erase = { point: Offset ->
                            val size = canvas
                            if (size.minDimension > 0f) {
                                viewModel.erase(normalized(point, size, window), nib * tool.scale / size.width * window.width)
                            }
                        }
                        detectDragGestures(
                            onDragStart = {
                                live = listOf(it)
                                if (tool == MarkupTool.Eraser) {
                                    viewModel.beginGesture()
                                    erase(it)
                                }
                            },
                            onDrag = { change, _ ->
                                live = when {
                                    tool == MarkupTool.Eraser -> listOf(change.position)
                                    tool.shape -> listOf(live.first(), change.position)
                                    else -> live + change.position
                                }
                                if (tool == MarkupTool.Eraser) erase(change.position)
                            },
                            onDragEnd = {
                                val size = canvas
                                if (tool != MarkupTool.Eraser && size.minDimension > 0f && live.size > 1) {
                                    viewModel.addStroke(strokeOf(live, tool, state.ink, nib, size, window))
                                }
                                if (tool == MarkupTool.Eraser) viewModel.endGesture()
                                live = emptyList()
                            },
                            onDragCancel = {
                                if (tool == MarkupTool.Eraser) viewModel.endGesture()
                                live = emptyList()
                            },
                        )
                    }
                )
        ) {
            canvas = size
            val matrix = frameMatrix(source.width, source.height, edits).apply {
                postTranslate(-window.left * frameWidth, -window.top * frameHeight)
                postScale(size.width / (window.width * frameWidth), size.height / (window.height * frameHeight))
            }
            drawIntoCanvas { it.nativeCanvas.drawBitmap(source, matrix, paint) }
            if (cropping) return@Canvas
            val shown = edits.strokes + liveStroke(live, state.markup, state.ink, nib, size, window)
            veils?.let { ready -> drawIntoCanvas { drawVeils(it.nativeCanvas, shown, ready, window, size.width, size.height) } }
            drawIntoCanvas { drawFinish(it.nativeCanvas, size.width, size.height, edits, state.date, viewModel.fonts) }
            drawIntoCanvas { drawStrokes(it.nativeCanvas, shown, window, size.width, size.height) }
            if (drawing && state.markup == MarkupTool.Eraser && live.isNotEmpty()) {
                drawCircle(
                    color = Color.White,
                    radius = nib * MarkupTool.Eraser.scale,
                    center = live.last(),
                    style = DrawStroke(width = 1.dp.toPx()),
                )
            }
            drawIntoCanvas { drawTexts(it.nativeCanvas, size.width, size.height, edits.texts, viewModel.fonts) }
        }
        when (overlay) {
            Overlay.Crop -> CropBox(
                crop = edits.crop,
                ratio = edits.ratio.aspect(frameWidth, frameHeight),
                interactive = true,
                lines = if (straightening) 6 else 3,
                onStart = viewModel::beginGesture,
                onCrop = viewModel::setCrop,
                onEnd = viewModel::endGesture,
            )
            Overlay.Perspective -> PerspectiveBox(state.edits.quad, viewModel::beginGesture, viewModel::moveCorner, viewModel::endGesture)
            Overlay.Text -> TextOverlay(edits.texts, state.selectedText, viewModel)
            Overlay.None, Overlay.Draw -> Unit
        }
    }
}

private fun normalized(point: Offset, canvas: Size, window: Rect) = Offset(
    window.left + point.x / canvas.width * window.width,
    window.top + point.y / canvas.height * window.height,
)

private fun strokeOf(points: List<Offset>, tool: MarkupTool, ink: Int, nib: Float, canvas: Size, window: Rect) = Stroke(
    color = ink,
    width = nib * tool.scale / canvas.width * window.width,
    points = points.map { normalized(it, canvas, window) },
    tool = tool,
)

private fun liveStroke(points: List<Offset>, tool: MarkupTool, ink: Int, nib: Float, canvas: Size, window: Rect) =
    if (tool == MarkupTool.Eraser || points.size < 2 || canvas.minDimension <= 0f) emptyList()
    else listOf(strokeOf(points, tool, ink, nib, canvas, window))

private val EditorTab.icon
    get() = when (this) {
        EditorTab.Presets -> GalleryIcons.Filter
        EditorTab.Adjust -> GalleryIcons.Adjust
        EditorTab.Markup -> GalleryIcons.Markup
        EditorTab.Effects -> GalleryIcons.Effects
        EditorTab.Crop -> GalleryIcons.Crop
        EditorTab.Text -> GalleryIcons.Text
    }
