package app.simplifymy.gallery.feature.editor

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.Size
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.codec.FfmpegFrames
import app.simplifymy.gallery.core.codec.VideoOutline
import app.simplifymy.gallery.core.data.CopyPlace
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.navigation.VideoEditor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class VideoEditorUiState(
    val medium: Medium? = null,
    val durationMs: Long = 0L,
    val frame: FrameSize = FrameSize(16, 9),
    val thumb: Bitmap? = null,
    val presetThumbs: Map<Preset, Bitmap> = emptyMap(),
    val frames: List<Bitmap> = emptyList(),
    val tab: VideoTab = VideoTab.Presets,
    val pack: PresetPack? = null,
    val group: AdjustGroup = AdjustGroup.Light,
    val adjustment: Adjustment = Adjustment.Exposure,
    val edits: VideoEdits = VideoEdits(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val comparing: Boolean = false,
    val closeMenu: Boolean = false,
    val saveOptions: SaveOptions = SaveOptions(),
    val choosingSave: Boolean = false,
    val progress: Float? = null,
    val finished: Boolean = false,
    @StringRes val notice: Int? = null,
) {
    val ready: Boolean get() = durationMs > 0L
    val saving: Boolean get() = progress != null
    val changed: Boolean get() = edits != VideoEdits(endMs = durationMs)
    val trimmed: Boolean get() = edits.startMs > 0L || edits.endMs < durationMs
}


@HiltViewModel
class VideoEditorViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: MediaRepository,
    private val writer: MediaWriter,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<VideoEditor>()
    private val history = EditHistory<VideoEdits>()
    private var gestureStart: VideoEdits? = null
    private var export: Job? = null
    private val _state = MutableStateFlow(VideoEditorUiState())
    val state: StateFlow<VideoEditorUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val medium = repository.medium(route.mediumId)
            val loaded = medium != null && withContext(Dispatchers.IO) { runCatching { load(medium) }.getOrDefault(false) }
            if (!loaded) _state.update { it.copy(notice = R.string.video_unsupported, finished = true) }
        }
    }

    private suspend fun load(medium: Medium): Boolean {
        val retriever = MediaMetadataRetriever()
        try {
            val platform = runCatching {
                retriever.setDataSource(context, medium.uri)
                retriever.outline()
            }.getOrNull()
            val known = platform?.takeIf { it.width > 0 && it.height > 0 } ?: FfmpegFrames.describe(context, medium.uri)
            val durationMs = listOf(platform?.durationMs, known?.durationMs, medium.durationMs).firstOrNull { it != null && it > 0L } ?: 0L
            val frame = known?.takeIf { it.width > 0 && it.height > 0 }?.let { FrameSize(it.width, it.height) }
            if (durationMs <= 0L || frame == null) return false
            _state.update { it.copy(medium = medium, durationMs = durationMs, frame = frame, edits = VideoEdits(endMs = durationMs)) }

            fun frameAt(ms: Long, edge: Int): Bitmap? =
                (if (platform != null) retriever.frameAt(ms, edge) else null)
                    ?: FfmpegFrames.frame(context, medium.uri, Size(edge, edge), ms)

            val thumb = frameAt(durationMs / 2, THUMB_EDGE) ?: return true
            _state.update { it.copy(thumb = thumb) }
            repeat(STRIP_FRAMES) { index ->
                val shot = frameAt(durationMs * (2 * index + 1) / (2 * STRIP_FRAMES), STRIP_EDGE) ?: return@repeat
                _state.update { it.copy(frames = it.frames + shot) }
            }
            val presets = withContext(Dispatchers.Default) {
                Preset.entries.associateWith { renderPreview(thumb, PhotoEdits(preset = it)) }
            }
            _state.update { it.copy(presetThumbs = presets) }
            return true
        } finally {
            retriever.release()
        }
    }

    fun pickTab(tab: VideoTab) = _state.update { it.copy(tab = tab, comparing = false) }
    fun pickPack(pack: PresetPack?) = _state.update { it.copy(pack = pack) }
    fun pickGroup(group: AdjustGroup) = _state.update { state ->
        val adjustment = state.adjustment.takeIf { it.videoGroup == group } ?: VIDEO_ADJUSTMENTS.first { it.videoGroup == group }
        state.copy(group = group, adjustment = adjustment)
    }

    fun resetTab() = edit { edits ->
        when (_state.value.tab) {
            VideoTab.Presets -> edits.copy(preset = null, presetAmount = VideoEdits().presetAmount)
            VideoTab.Adjust -> edits.copy(adjustments = emptyMap())
            VideoTab.Trim -> edits.copy(startMs = 0L, endMs = _state.value.durationMs)
            VideoTab.Crop -> edits.copy(turns = 0, mirrored = false, crop = FULL_FRAME, ratio = VideoEdits().ratio)
        }
    }

    fun pickAdjustmentTool(adjustment: Adjustment) = _state.update { it.copy(adjustment = adjustment) }
    fun compare(on: Boolean) = _state.update { it.copy(comparing = on) }

    fun pickPreset(preset: Preset?) = edit { it.copy(preset = preset) }
    fun setPresetAmount(amount: Int) = edit { it.copy(presetAmount = amount.coerceIn(0, 100)) }
    fun setAdjustment(adjustment: Adjustment, value: Int) = edit { it.with(adjustment, value) }
    fun setStart(ms: Long) = edit { it.startingAt(ms) }
    fun setEnd(ms: Long) = edit { it.endingAt(ms, _state.value.durationMs) }
    fun rotate(clockwise: Boolean) = edit { it.turned(clockwise).keepingRatio() }
    fun mirror() = edit { it.mirroredAcross() }
    fun flipVertically() = edit { it.flippedVertically() }
    fun pickRatio(ratio: CropRatio) = edit { it.croppedTo(ratio, _state.value.frame) }
    fun setCrop(crop: Rect) = edit { it.copy(crop = crop) }
    fun toggleMute() = edit { it.copy(muted = !it.muted) }
    fun reset() = edit { VideoEdits(endMs = _state.value.durationMs) }

    fun beginGesture() {
        if (gestureStart == null) gestureStart = _state.value.edits
    }

    fun endGesture() {
        val start = gestureStart ?: return
        gestureStart = null
        if (start != _state.value.edits) history.record(start)
        _state.update { it.withHistory() }
    }

    fun undo() = _state.update { state ->
        val previous = history.undo(state.edits) ?: return@update state
        state.copy(edits = previous).withHistory()
    }

    fun redo() = _state.update { state ->
        val next = history.redo(state.edits) ?: return@update state
        state.copy(edits = next).withHistory()
    }

    fun requestClose() {
        val current = _state.value
        when {
            current.saving -> Unit
            current.choosingSave -> closeSave()
            current.changed -> _state.update { it.copy(closeMenu = true) }
            else -> _state.update { it.copy(finished = true) }
        }
    }

    fun dismissCloseMenu() = _state.update { it.copy(closeMenu = false) }
    fun discard() = _state.update { it.copy(closeMenu = false, finished = true) }

    fun openSave() = _state.update {
        if (it.ready && !it.saving) it.copy(choosingSave = true, closeMenu = false, comparing = false) else it
    }

    fun closeSave() = _state.update { it.copy(choosingSave = false) }
    fun pickResolution(resolution: VideoResolution) = _state.update { it.copy(saveOptions = it.saveOptions.copy(resolution = resolution)) }
    fun pickQuality(quality: VideoQuality) = _state.update { it.copy(saveOptions = it.saveOptions.copy(quality = quality)) }

    fun save() {
        val current = _state.value
        val medium = current.medium ?: return
        if (current.saving || !current.ready) return
        _state.update { it.copy(progress = 0f, notice = null) }
        export = viewModelScope.launch {
            val draft = File.createTempFile("video", ".mp4", context.cacheDir)
            val place = runCatching {
                val source = VideoSource(medium.uri, current.durationMs, current.frame)
                exportVideo(context, source, current.edits, current.saveOptions, draft) { progress ->
                    _state.update { if (it.saving) it.copy(progress = progress) else it }
                }
                writer.saveVideoCopy(medium, draft)
            }.getOrNull()
            draft.delete()
            ensureActive()
            val notice = when (place) {
                null -> R.string.video_save_failed
                CopyPlace.Movies -> R.string.video_saved_to_movies
                CopyPlace.BesideOriginal, CopyPlace.Pictures -> null
            }
            _state.update { it.copy(progress = null, finished = place != null, notice = notice) }
        }
    }

    fun cancelSave() {
        export?.cancel()
        export = null
        _state.update { it.copy(progress = null) }
    }

    private fun edit(block: (VideoEdits) -> VideoEdits) {
        val before = _state.value.edits
        val after = block(before)
        if (after == before) return
        if (gestureStart == null) history.record(before)
        _state.update { it.copy(edits = after).withHistory() }
    }

    private fun VideoEdits.keepingRatio() = if (ratio == CropRatio.Free) this else croppedTo(ratio, _state.value.frame)

    private fun VideoEditorUiState.withHistory() = copy(canUndo = history.canUndo, canRedo = history.canRedo)

    private companion object {
        const val THUMB_EDGE = 180
        const val STRIP_EDGE = 160
        const val STRIP_FRAMES = 8
    }
}

private fun MediaMetadataRetriever.outline(): VideoOutline {
    val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: 0
    val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: 0
    val durationMs = number(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
    val sideways = (number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) ?: 0) % 180 != 0
    return if (sideways) VideoOutline(durationMs, height, width) else VideoOutline(durationMs, width, height)
}

private fun MediaMetadataRetriever.number(key: Int): Int? = extractMetadata(key)?.toIntOrNull()

private fun MediaMetadataRetriever.frameAt(ms: Long, edge: Int): Bitmap? =
    getScaledFrameAtTime(ms * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, edge, edge)
