package app.simplifymy.gallery.feature.viewer

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import app.simplifymy.gallery.R
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.ui.compose.PlayerSurface
import app.simplifymy.gallery.core.codec.GalleryExtractorsFactory
import app.simplifymy.gallery.core.codec.GalleryRenderersFactory
import app.simplifymy.gallery.core.codec.softwareDecoderCanRecover
import app.simplifymy.gallery.core.media.Panorama
import app.simplifymy.gallery.core.model.HoldSpeed
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.formatDuration
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import kotlinx.coroutines.delay
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.zoomable
import java.util.concurrent.atomic.AtomicLong

private val CHROME = Color(0xFFEDEDEF)
private val SPEEDS = List(8) { 0.25f * (it + 1) }
internal val VIDEO_CONTROLS_BOTTOM = 96.dp
internal val VIDEO_CONTROLS_HEIGHT = Spacing.hitTarget
private val SKIP_SECONDS = listOf(5, 10, 30, 60, 120, 300)
private const val SKIP_CHAIN_MS = 1500L

private data class Skip(val direction: Int, val level: Int, val at: Long)

enum class VideoFit(@StringRes val labelRes: Int) {
    Fit(R.string.fit_fit),
    Fill(R.string.fit_fill),
    Stretch(R.string.fit_stretch),
}

class VideoClock {
    internal var read: (() -> Long)? = null
    val position: Long? get() = read?.invoke()
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    uri: Uri,
    title: String,
    controlsVisible: Boolean,
    autoplayNext: Boolean,
    muted: Boolean,
    onMutedChange: (Boolean) -> Unit,
    backgroundPlayback: Boolean,
    holdSpeed: HoldSpeed,
    centerPlayButton: Boolean,
    onToggleChrome: () -> Unit,
    onEnded: () -> Unit,
    onZoomedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    panorama: Panorama? = null,
    controlsBottom: Dp = VIDEO_CONTROLS_BOTTOM,
    scrim: Float = 0f,
    resumeAt: Long = 0L,
    clock: VideoClock? = null,
    onLeave: (position: Long, duration: Long) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    var softwareDecoding by remember(uri) { mutableStateOf(false) }
    val player = remember(uri, softwareDecoding) {
        ExoPlayer.Builder(context, GalleryRenderersFactory(context, softwareDecoding), DefaultMediaSourceFactory(context, GalleryExtractorsFactory())).build()
    }
    val currentAutoplayNext by rememberUpdatedState(autoplayNext)
    val currentOnEnded by rememberUpdatedState(onEnded)
    val currentOnLeave by rememberUpdatedState(onLeave)
    var playing by rememberSaveable(uri) { mutableStateOf(true) }
    var paused by remember(uri) { mutableStateOf(!playing) }
    var position by rememberSaveable(uri) { mutableLongStateOf(resumeAt) }
    var duration by remember { mutableLongStateOf(0L) }
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    var speed by rememberSaveable { mutableFloatStateOf(1f) }
    var fit by rememberSaveable { mutableStateOf(VideoFit.Fit) }
    var failed by remember(uri) { mutableStateOf(false) }
    val zoom = rememberZoomableState()
    var skip by remember(uri) { mutableStateOf<Skip?>(null) }
    var viewportWidth by remember { mutableIntStateOf(0) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    val levels = rememberLevels()
    var shownLevel by remember { mutableStateOf<Pair<Level, Float>?>(null) }
    var levelAtStart by remember { mutableFloatStateOf(0f) }
    val zoomOnDoubleTap = remember { DoubleClickToZoomListener.cycle() }
    val currentHoldSpeed by rememberUpdatedState(holdSpeed)
    val currentPlayer by rememberUpdatedState(player)
    var held by remember(uri) { mutableStateOf(false) }

    val scrubbing = rememberVideoScrubbing(player)

    fun skip(direction: Int) {
        val level = skip?.takeIf { it.direction == direction }?.let { (it.level + 1).coerceAtMost(SKIP_SECONDS.lastIndex) } ?: 0
        val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (player.currentPosition + direction * SKIP_SECONDS[level] * 1000L).coerceIn(0L, end)
        player.seekTo(target)
        position = target
        skip = Skip(direction, level, SystemClock.uptimeMillis())
    }

    LaunchedEffect(skip) {
        if (skip != null) {
            delay(SKIP_CHAIN_MS)
            skip = null
        }
    }

    LaunchedEffect(zoom) {
        snapshotFlow { (zoom.zoomFraction ?: 0f) > 0.01f }.collect(onZoomedChange)
    }

    DisposableEffect(player) {
        player.setMediaItem(
            MediaItem.Builder()
                .setUri(uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build())
                .build()
        )
        player.seekTo(position)
        player.setPlaybackSpeed(speed)
        player.volume = if (muted) 0f else 1f
        player.prepare()
        player.playWhenReady = playing
        paused = !playing
        var retrying = false
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!retrying) playing = isPlaying }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { paused = !playWhenReady }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED && currentAutoplayNext) currentOnEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w("VideoPlayer", "Playback failed: ${error.errorCodeName}", error)
                if (!softwareDecoding && error.softwareDecoderCanRecover()) {
                    retrying = true
                    softwareDecoding = true
                } else {
                    failed = true
                }
            }
        }
        player.addListener(listener)
        val shown = AtomicLong(-1)
        val onFrame = VideoFrameMetadataListener { time, _, _, _ -> shown.set(time / 1000) }
        if (panorama == null) player.setVideoFrameMetadataListener(onFrame)
        val reading = { shown.get().takeIf { it >= 0 } ?: player.currentPosition }
        clock?.read = reading
        onDispose {
            if (clock?.read === reading) clock.read = null
            currentOnLeave(player.currentPosition, player.duration)
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player, muted) {
        player.volume = if (muted) 0f else 1f
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), !muted)
    }

    LaunchedEffect(player, autoplayNext) {
        player.repeatMode = if (autoplayNext) Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (!backgroundPlayback) player.pause()
        currentOnLeave(player.currentPosition, player.duration)
    }

    if (backgroundPlayback) PlaybackSessionEffect(player)

    LaunchedEffect(player) {
        while (true) {
            if (!scrubbing.active) position = player.currentPosition
            duration = player.duration.coerceAtLeast(0L)
            delay(250)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeight = it.height }
            .holdToSpeedUp(
                enabled = { start, size ->
                    currentHoldSpeed != HoldSpeed.Off && playing && (zoom.zoomFraction ?: 0f) < 0.01f && start.x > size.width * 2f / 3f
                },
                onHold = {
                    held = it
                    currentPlayer.setPlaybackSpeed(if (it) currentHoldSpeed.speed else speed)
                },
            )
            .verticalSwipe(
                enabled = { start, size -> panorama == null && (zoom.zoomFraction ?: 0f) < 0.01f && isSideZone(start.x, size.width) },
                onDrag = { start, dy ->
                    val level = if (start.x < viewportWidth / 2f) Level.Brightness else Level.Volume
                    if (shownLevel?.first != level) levelAtStart = levels.get(level)
                    val value = (levelAtStart - dy / viewportHeight.coerceAtLeast(1)).coerceIn(0f, 1f)
                    levels.set(level, value)
                    shownLevel = level to value
                },
                onRelease = { shownLevel = null },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (panorama != null) {
            PanoramaVideo(player, panorama, onTap = onToggleChrome)
        } else BoxWithConstraints(
            modifier = Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewportWidth = it.width }.zoomable(
                zoom,
                onClick = { onToggleChrome() },
                onDoubleClick = { state, centroid ->
                    when {
                        centroid.x < viewportWidth / 3f -> skip(-1)
                        centroid.x > viewportWidth * 2f / 3f -> skip(1)
                        else -> zoomOnDoubleTap.onDoubleClick(state, centroid)
                    }
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            val containerRatio = maxWidth / maxHeight
            val wide = ratio > containerRatio
            val surface = when (fit) {
                VideoFit.Stretch -> Modifier.fillMaxSize()
                VideoFit.Fit -> if (wide) Modifier.size(maxWidth, maxWidth / ratio)
                else Modifier.size(maxHeight * ratio, maxHeight)
                VideoFit.Fill -> if (wide) Modifier.size(maxHeight * ratio, maxHeight)
                else Modifier.size(maxWidth, maxWidth / ratio)
            }
            PlayerSurface(player = player, modifier = surface)
        }

        if (failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.video_unsupported), style = GalleryTheme.type.body, color = CHROME)
                Pill(stringResource(R.string.video_open_with)) {
                    val view = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "video/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    runCatching { context.startActivity(Intent.createChooser(view, null)) }
                }
            }
        }

        skip?.let {
            Text(
                (if (it.direction < 0) "\u2212" else "+") + formatDuration(SKIP_SECONDS[it.level] * 1000L),
                style = GalleryTheme.type.body,
                color = CHROME,
                modifier = Modifier
                    .align(if (it.direction < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 36.dp)
                    .background(Color(0x99000000), RoundedCornerShape(ControlRadius))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        if (held) HoldIndicator(holdSpeed, Modifier.align(Alignment.TopCenter).padding(top = 96.dp))

        shownLevel?.let { (level, value) -> LevelIndicator(level, value, Modifier.align(Alignment.TopCenter).padding(top = 96.dp)) }

        AnimatedVisibility(
            visible = centerPlayButton && paused && !scrubbing.active && !scrubbing.resumes && controlsVisible && !failed && shownLevel == null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .clickable { player.play() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    GalleryIcons.Play,
                    contentDescription = stringResource(R.string.action_play),
                    tint = CHROME,
                    modifier = Modifier.iconSize(26.dp),
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = controlsBottom),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = scrim))
                    .padding(start = 8.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconAction(
                    if (playing || scrubbing.resumes) GalleryIcons.Pause else GalleryIcons.Play,
                    onClick = { if (playing) player.pause() else player.play() },
                    label = stringResource(if (playing || scrubbing.resumes) R.string.action_pause else R.string.action_play),
                    tint = CHROME,
                    enabled = !failed,
                )
                Text(formatDuration(position), style = GalleryTheme.type.meta, color = CHROME)
                Scrubber(
                    progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    modifier = Modifier.weight(1f),
                    onSeek = { fraction ->
                        if (duration > 0) {
                            position = (fraction.coerceIn(0f, 1f) * duration).toLong()
                            scrubbing.moveTo(position)
                        }
                    },
                    onSeekEnd = scrubbing::finish,
                )
                Text(formatDuration(duration), style = GalleryTheme.type.meta, color = CHROME)

                SpeedPicker(speed) {
                    speed = it
                    player.setPlaybackSpeed(it)
                }
                if (panorama == null) {
                    Pill(stringResource(fit.labelRes)) { fit = VideoFit.entries[(fit.ordinal + 1) % VideoFit.entries.size] }
                }
                Icon(
                    if (muted) GalleryIcons.VolumeOff else GalleryIcons.VolumeOn,
                    contentDescription = null,
                    tint = CHROME,
                    modifier = Modifier
                        .iconSize(18.dp)
                        .clickable { onMutedChange(!muted) },
                )
            }
        }
    }
}

@Composable
private fun HoldIndicator(holdSpeed: HoldSpeed, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color(0x99000000), RoundedCornerShape(ControlRadius))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(holdSpeed.speed.speedLabel(), style = GalleryTheme.type.body, color = CHROME)
        Icon(GalleryIcons.FastForward, contentDescription = null, tint = CHROME, modifier = Modifier.iconSize(16.dp))
    }
}

@Composable
private fun LevelIndicator(level: Level, value: Float, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color(0x99000000), RoundedCornerShape(ControlRadius))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val icon = when {
            level == Level.Brightness -> GalleryIcons.Brightness
            value == 0f -> GalleryIcons.VolumeOff
            else -> GalleryIcons.VolumeOn
        }
        Icon(icon, contentDescription = stringResource(level.labelRes), tint = CHROME, modifier = Modifier.iconSize(18.dp))
        Box(Modifier.size(width = 120.dp, height = 3.dp).background(Color(0x59EDEDEF), RoundedCornerShape(2.dp))) {
            Box(Modifier.fillMaxWidth(value).height(3.dp).background(GalleryTheme.colors.accent, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun Scrubber(progress: Float, modifier: Modifier = Modifier, onSeek: (Float) -> Unit, onSeekEnd: () -> Unit) {
    val accent = GalleryTheme.colors.accent
    val seek by rememberUpdatedState(onSeek)
    val finish by rememberUpdatedState(onSeekEnd)
    Box(
        modifier = modifier
            .height(VIDEO_CONTROLS_HEIGHT)
            .pointerInput(Unit) {
                detectTapGestures {
                    seek(it.x / size.width)
                    finish()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                ) { change, _ -> seek(change.position.x / size.width) }
            }
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                setProgress { target ->
                    seek(target)
                    finish()
                    true
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(Color(0x59EDEDEF), RoundedCornerShape(2.dp))
        )
        Box(
            Modifier
                .fillMaxWidth(progress)
                .height(3.dp)
                .background(accent, RoundedCornerShape(2.dp))
        )
        Box(Modifier.align(BiasAlignment(horizontalBias = progress * 2 - 1, verticalBias = 0f)).size(11.dp).clip(CircleShape).background(accent))
    }
}

@Composable
private fun SpeedPicker(speed: Float, onSelect: (Float) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val accent = GalleryTheme.colors.accent
    val onAccent = GalleryTheme.colors.onAccent
    Box {
        Pill(speed.speedLabel()) { open = true }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(6.dp),
            containerColor = MENU_SURFACE,
            border = BorderStroke(1.dp, MENU_EDGE),
            modifier = Modifier.width(244.dp).padding(horizontal = 4.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                SPEEDS.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.forEach { option ->
                            val on = option == speed
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(ControlRadius))
                                    .background(if (on) accent else Color.Transparent)
                                    .selectable(selected = on, role = Role.RadioButton) {
                                        onSelect(option)
                                        open = false
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(option.speedLabel(), style = GalleryTheme.type.meta, color = if (on) onAccent else CHROME)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val MENU_SURFACE = Color(0xFF0C0C0D)
private val MENU_EDGE = Color(0xFF232326)

@Composable
private fun Pill(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(24.dp)
            .background(Color(0x73000000), RoundedCornerShape(ControlRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = GalleryTheme.type.meta, color = CHROME)
    }
}

internal fun Float.speedLabel() = "${toString().trimEnd('0').trimEnd('.')}×"
