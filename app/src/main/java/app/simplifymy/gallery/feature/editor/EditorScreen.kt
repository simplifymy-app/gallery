package app.simplifymy.gallery.feature.editor

import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.foundation.layout.Spacer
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
import java.util.Locale

const val EDITOR_PREVIEW = "editor_preview"

enum class Overlay { None, Crop, Straighten, Perspective, Text, Draw }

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
        when (state.tool) {
            null -> TopBar(state, viewModel)
            EditorTool.Crop -> ToolTopBar(
                title = stringResource(R.string.editor_crop),
                start = stringResource(R.string.action_reset),
                onStart = viewModel::resetTool,
                onDone = viewModel::finishTool,
            )
            EditorTool.Curves -> ToolTopBar(
                title = stringResource(state.curvesMode.titleRes),
                start = stringResource(R.string.action_cancel),
                onStart = viewModel::cancelTool,
                onDone = viewModel::finishTool,
            )
            EditorTool.Camera, EditorTool.Markup, EditorTool.Text -> Spacer(Modifier.height(12.dp))
        }

        val overlay = overlayOf(state)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    if (overlay == Overlay.Crop) PaddingValues(CROP_MARGIN) else PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ),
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
                    comparable = state.tool == null,
                    state = state,
                    viewModel = viewModel,
                )
            }
        }

        if (state.tool == null) Caption(state)

        when (state.tool) {
            EditorTool.Crop -> CropPanel(state, viewModel) { straightening = it }
            EditorTool.Curves -> CurvesPanel(state, viewModel)
            EditorTool.Camera -> CameraPanel(state, viewModel)
            EditorTool.Markup -> MarkupPanel(state, viewModel)
            EditorTool.Text -> TextPanel(state, viewModel)
            null -> Box(Modifier.fillMaxWidth().height(PANEL_HEIGHT), contentAlignment = Alignment.Center) {
                when (state.tab) {
                    EditorTab.Presets -> PresetsPanel(state, viewModel)
                    EditorTab.Adjust -> AdjustPanel(state, viewModel)
                    EditorTab.Effects -> EffectsPanel(state, viewModel)
                    EditorTab.Markup, EditorTab.Crop, EditorTab.Text -> Unit
                }
            }
        }

        when (state.tool) {
            null -> TabBar(
                tabs = EditorTab.entries,
                selected = state.tab,
                onPick = viewModel::pickTab,
                label = { stringResource(it.labelRes) },
                icon = { it.icon },
            )
            EditorTool.Camera -> ToolFooter(
                title = state.edits.camera?.let { stringResource(it.labelRes) } ?: "",
                onCancel = viewModel::cancelTool,
                onDone = viewModel::finishTool,
            )
            EditorTool.Markup -> ToolFooter(
                title = stringResource(R.string.editor_markup),
                onCancel = viewModel::cancelTool,
                onDone = viewModel::finishTool,
            )
            EditorTool.Text -> ToolFooter(
                title = stringResource(R.string.editor_text),
                onCancel = viewModel::cancelTool,
                onDone = viewModel::finishTool,
            )
            EditorTool.Crop, EditorTool.Curves -> Spacer(Modifier.height(8.dp))
        }
    }
}

val PANEL_HEIGHT = 200.dp

private fun overlayOf(state: EditorUiState): Overlay = when {
    state.comparing -> Overlay.None
    state.tool == EditorTool.Crop -> when (state.cropMode) {
        CropMode.Crop -> Overlay.Crop
        CropMode.Straighten -> Overlay.Straighten
        CropMode.Perspective -> Overlay.Perspective
    }
    state.tool == EditorTool.Markup -> Overlay.Draw
    state.tool == EditorTool.Text -> Overlay.Text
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
private fun Caption(state: EditorUiState) {
    val edits = state.edits
    val parts = buildList {
        edits.preset?.let { add(it.code) ; add("${edits.presetAmount}%") }
        edits.camera?.let { add(stringResource(it.labelRes).uppercase(Locale.getDefault())) }
        if (edits.ratio != CropRatio.Free) add(edits.ratio.labelRes?.let { stringResource(it).uppercase(Locale.getDefault()) } ?: edits.ratio.label)
        add(stringResource(R.string.editor_hold_to_compare).uppercase(Locale.getDefault()))
    }
    Text(
        parts.joinToString(" · "),
        style = GalleryTheme.type.meta,
        color = GalleryTheme.colors.textFaint,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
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
    val cropping = overlay == Overlay.Crop || overlay == Overlay.Straighten || overlay == Overlay.Perspective
    val window = if (cropping) FULL_FRAME else edits.crop
    val aspect = frameWidth * window.width / (frameHeight * window.height)
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
    var live by remember { mutableStateOf(emptyList<Offset>()) }
    var canvas by remember { mutableStateOf(Size.Zero) }
    val drawing = overlay == Overlay.Draw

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
                    if (!drawing) Modifier else Modifier.pointerInput(state.markup, state.ink, state.nib, window) {
                        val tool = state.markup
                        val erase = { point: Offset ->
                            val size = canvas
                            if (size.minDimension > 0f) {
                                viewModel.erase(normalized(point, size, window), state.nib * tool.scale / size.width * window.width)
                            }
                        }
                        detectDragGestures(
                            onDragStart = {
                                live = listOf(it)
                                if (tool == MarkupTool.Eraser) erase(it)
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
                                    viewModel.addStroke(strokeOf(live, tool, state.ink, state.nib, size, window))
                                }
                                live = emptyList()
                            },
                            onDragCancel = { live = emptyList() },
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
            drawIntoCanvas { drawFinish(it.nativeCanvas, size.width, size.height, edits, state.date, viewModel.fonts) }
            val shown = edits.strokes + liveStroke(live, state.markup, state.ink, state.nib, size, window)
            drawIntoCanvas { drawStrokes(it.nativeCanvas, shown, window, size.width, size.height) }
            if (drawing && state.markup == MarkupTool.Eraser && live.isNotEmpty()) {
                drawCircle(
                    color = Color.White,
                    radius = state.nib * MarkupTool.Eraser.scale,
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
                lines = 3,
                onStart = viewModel::beginGesture,
                onCrop = viewModel::setCrop,
                onEnd = viewModel::endGesture,
            )
            Overlay.Straighten -> CropBox(
                crop = edits.crop,
                ratio = null,
                interactive = false,
                lines = if (straightening) 6 else 3,
                onStart = {},
                onCrop = {},
                onEnd = {},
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
