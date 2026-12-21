package app.simplifymy.gallery.feature.editor

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.codec.AviFirstExtractorsFactory
import app.simplifymy.gallery.core.codec.GalleryRenderersFactory
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.formatDuration
import app.simplifymy.gallery.ui.theme.GalleryTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

const val VIDEO_EDITOR_PREVIEW = "video_editor_preview"

@OptIn(UnstableApi::class)
@Composable
fun VideoEditorScreen(
    onBack: () -> Unit,
    viewModel: VideoEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context, GalleryRenderersFactory(context), DefaultMediaSourceFactory(context, AviFirstExtractorsFactory())).build()
    }
    val edits by rememberUpdatedState(state.edits)
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var graded by remember { mutableStateOf(false) }

    fun seek(ms: Long) {
        player.seekTo(ms)
        position = ms
    }

    LaunchedEffect(state.notice) { state.notice?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() } }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }
    BackHandler(onBack = viewModel::requestClose)

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) seek(edits.startMs)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    val uri = state.medium?.uri
    LaunchedEffect(uri) {
        if (uri == null) return@LaunchedEffect
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
    }

    LaunchedEffect(state.edits.muted) { player.volume = if (state.edits.muted) 0f else 1f }
    LaunchedEffect(state.saving) { if (state.saving) player.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }

    LaunchedEffect(player) {
        while (true) {
            val at = player.currentPosition
            if (playing && edits.endMs > 0L && at >= edits.endMs) seek(edits.startMs) else position = at
            delay(if (playing) PLAYING_TICK_MS else IDLE_TICK_MS)
        }
    }

    LaunchedEffect(state.edits.grading, state.comparing) {
        val effect = if (state.comparing) null else withContext(Dispatchers.Default) { gradeEffect(state.edits.grading) }
        if (effect == null && !graded) return@LaunchedEffect
        if (graded) delay(GRADE_SETTLE_MS)
        graded = true
        player.setVideoEffects(listOfNotNull(effect))
        player.stop()
        player.prepare()
    }

    VideoEditorLayout(
        state = state,
        positionMs = position,
        playing = playing,
        viewModel = viewModel,
        onTogglePlay = {
            if (player.isPlaying) {
                player.pause()
            } else {
                if (position < edits.startMs || position >= edits.endMs - END_SLACK_MS) seek(edits.startMs)
                player.play()
            }
        },
        onSeek = ::seek,
    ) {
        PlayerSurface(player = player, modifier = Modifier.fillMaxSize(), surfaceType = SURFACE_TYPE_TEXTURE_VIEW)
    }
}

@Composable
private fun VideoEditorLayout(
    state: VideoEditorUiState,
    positionMs: Long,
    playing: Boolean,
    viewModel: VideoEditorViewModel,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    video: @Composable () -> Unit,
) {
    val colors = GalleryTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        if (state.choosingSave) {
            Spacer(Modifier.height(12.dp))
        } else {
            EditorTopBar(
                canSave = state.ready,
                canUndo = state.canUndo,
                canRedo = state.canRedo,
                closeMenu = state.closeMenu,
                onClose = viewModel::requestClose,
                onDismissCloseMenu = viewModel::dismissCloseMenu,
                onDiscard = viewModel::discard,
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                onReset = viewModel::reset,
                onSave = viewModel::openSave,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(if (state.cropping) PaddingValues(CROP_MARGIN) else PaddingValues(horizontal = 16.dp, vertical = 8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (state.ready) VideoFrame(state, viewModel, onTogglePlay, video)
        }

        if (state.choosingSave) {
            SavePanel(state, viewModel)
            if (state.saving) {
                Spacer(Modifier.height(58.dp))
            } else {
                ToolFooter(
                    title = stringResource(R.string.video_save_copy),
                    onCancel = viewModel::closeSave,
                    onDone = viewModel::save,
                )
            }
            return@Column
        }

        Transport(state, positionMs, playing, viewModel, onTogglePlay, onSeek)
        VideoCaption(state)
        Box(Modifier.fillMaxWidth().height(PANEL_HEIGHT), contentAlignment = Alignment.Center) {
            when (state.tab) {
                VideoTab.Presets -> VideoPresetsPanel(state, viewModel)
                VideoTab.Adjust -> VideoAdjustPanel(state, viewModel)
                VideoTab.Trim -> TrimPanel(state, positionMs, viewModel, onSeek)
                VideoTab.Crop -> RatioRow(state.edits.ratio, viewModel::pickRatio)
                VideoTab.Rotate -> RotatePanel(viewModel)
            }
        }
        TabBar(
            tabs = VideoTab.entries,
            selected = state.tab,
            onPick = viewModel::pickTab,
            label = { stringResource(it.labelRes) },
            icon = { it.icon },
        )
    }
}

@Composable
private fun VideoFrame(
    state: VideoEditorUiState,
    viewModel: VideoEditorViewModel,
    onTogglePlay: () -> Unit,
    video: @Composable () -> Unit,
) {
    val edits = if (state.comparing) VideoEdits() else state.edits
    val frame = edits.orientedFrame(state.frame)
    val window = if (state.cropping) FULL_FRAME else edits.crop
    val toggle by rememberUpdatedState(onTogglePlay)
    val comparable by rememberUpdatedState(!state.cropping)
    Box(
        Modifier
            .aspectRatio(frame.width * window.width / (frame.height * window.height))
            .then(if (state.cropping) Modifier else Modifier.clip(RoundedCornerShape(2.dp)))
            .testTag(VIDEO_EDITOR_PREVIEW)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { toggle() },
                    onLongPress = { if (comparable) viewModel.compare(true) },
                    onPress = {
                        tryAwaitRelease()
                        viewModel.compare(false)
                    },
                )
            }
    ) {
        Box(Modifier.windowed(window)) {
            Box(
                Modifier
                    .sideways(edits.sideways)
                    .graphicsLayer {
                        scaleX = if (edits.mirrored) -1f else 1f
                        rotationZ = 90f * edits.turns
                    }
            ) { video() }
        }
        if (state.cropping) {
            CropBox(
                crop = edits.crop,
                ratio = edits.ratio.aspect(frame.width, frame.height),
                interactive = true,
                lines = 3,
                onStart = viewModel::beginGesture,
                onCrop = viewModel::setCrop,
                onEnd = viewModel::endGesture,
            )
        }
    }
}

private val VideoEditorUiState.cropping: Boolean get() = tab == VideoTab.Crop && !choosingSave

private fun Modifier.windowed(window: Rect) = layout { measurable, constraints ->
    val zoom = 1f / minOf(window.width, window.height)
    val fullWidth = constraints.maxWidth / window.width
    val fullHeight = constraints.maxHeight / window.height
    val placeable = measurable.measure(Constraints.fixed((fullWidth / zoom).roundToInt(), (fullHeight / zoom).roundToInt()))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.placeWithLayer((-window.left * fullWidth).roundToInt(), (-window.top * fullHeight).roundToInt()) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = zoom
            scaleY = zoom
        }
    }
}

private fun Modifier.sideways(on: Boolean) = if (!on) fillMaxSize() else layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints.fixed(constraints.maxHeight, constraints.maxWidth))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place((constraints.maxWidth - placeable.width) / 2, (constraints.maxHeight - placeable.height) / 2)
    }
}

@Composable
private fun Transport(
    state: VideoEditorUiState,
    positionMs: Long,
    playing: Boolean,
    viewModel: VideoEditorViewModel,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
) {
    val colors = GalleryTheme.colors
    val edits = state.edits
    val length = edits.lengthMs.coerceAtLeast(1L)
    val played = (positionMs - edits.startMs).coerceIn(0L, length)
    val seek by rememberUpdatedState(onSeek)
    val clip by rememberUpdatedState(edits)
    Row(
        modifier = Modifier.fillMaxWidth().height(GalleryTheme.hitTarget).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(
            if (playing) GalleryIcons.Pause else GalleryIcons.Play,
            onClick = onTogglePlay,
            label = stringResource(if (playing) R.string.action_pause else R.string.action_play),
            enabled = state.ready,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 4.dp)
                .pointerInput(Unit) {
                    detectTapGestures { seek(clip.startMs + (it.x / size.width * clip.lengthMs).toLong()) }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        seek(clip.startMs + ((change.position.x / size.width).coerceIn(0f, 1f) * clip.lengthMs).toLong())
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(colors.surfaceAlt))
            Box(Modifier.fillMaxWidth(played.toFloat() / length).height(3.dp).background(colors.text))
        }
        Text(
            "${formatDuration(played)} / ${formatDuration(length)}",
            style = GalleryTheme.type.meta,
            color = colors.textMuted,
            modifier = Modifier.padding(start = 8.dp),
        )
        IconAction(
            if (edits.muted) GalleryIcons.VolumeOff else GalleryIcons.VolumeOn,
            onClick = viewModel::toggleMute,
            label = stringResource(if (edits.muted) R.string.action_unmute else R.string.action_mute),
            tint = if (edits.muted) colors.accent else colors.textMuted,
            enabled = state.ready,
        )
    }
}

@Composable
private fun VideoCaption(state: VideoEditorUiState) {
    val edits = state.edits
    val parts = buildList {
        edits.preset?.let {
            add(it.code)
            add("${edits.presetAmount}%")
        }
        if (state.trimmed) add(formatDuration(edits.lengthMs))
        if (edits.turns != 0) add("${edits.turns * 90}°")
        if (edits.crop != FULL_FRAME) edits.croppedFrame(state.frame).let { add("${it.width} × ${it.height}") }
        if (!state.cropping) add(stringResource(R.string.editor_hold_to_compare).uppercase(Locale.getDefault()))
    }
    Text(
        parts.joinToString(" · "),
        style = GalleryTheme.type.meta,
        color = GalleryTheme.colors.textFaint,
        maxLines = 1,
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        textAlign = TextAlign.Center,
    )
}

private val VideoTab.icon
    get() = when (this) {
        VideoTab.Presets -> GalleryIcons.Filter
        VideoTab.Adjust -> GalleryIcons.Adjust
        VideoTab.Trim -> GalleryIcons.Trim
        VideoTab.Crop -> GalleryIcons.Crop
        VideoTab.Rotate -> GalleryIcons.RotateRight
    }

private const val PLAYING_TICK_MS = 40L
private const val IDLE_TICK_MS = 200L
private const val END_SLACK_MS = 80L
private const val GRADE_SETTLE_MS = 150L
