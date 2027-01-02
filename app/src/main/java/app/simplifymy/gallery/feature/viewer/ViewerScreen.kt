package app.simplifymy.gallery.feature.viewer

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.wrapContentSize
import app.simplifymy.gallery.core.model.HoldSpeed
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.CopyPlace
import app.simplifymy.gallery.core.model.BarAction
import app.simplifymy.gallery.core.model.BarLayout
import androidx.compose.ui.res.stringResource
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.ui.dateLabel
import app.simplifymy.gallery.ui.timeLabel
import app.simplifymy.gallery.ui.toZoned
import app.simplifymy.gallery.ui.component.iconSize
import coil3.compose.AsyncImage
import app.simplifymy.gallery.core.media.MediaDetails
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.fits
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.ActionBar
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.feature.files.FileAction
import app.simplifymy.gallery.feature.files.FileActions
import app.simplifymy.gallery.feature.files.rememberMoveToTrash
import app.simplifymy.gallery.feature.share.rememberShare
import app.simplifymy.gallery.feature.vault.MoveToPrivate
import app.simplifymy.gallery.ui.formatSize
import app.simplifymy.gallery.ui.theme.GalleryTheme
import me.saket.telephoto.zoomable.coil3.coil
import me.saket.telephoto.zoomable.ZoomableImage
import me.saket.telephoto.zoomable.ZoomableImageSource
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Precision
import coil3.toBitmap
import kotlinx.coroutines.flow.Flow
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.ZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

internal val CHROME_TEXT = Color(0xFFEDEDEF)
private val TOP_TINT = Color(0xAE000000)
private val BOTTOM_TINT = Color(0xB8000000)

internal val TOP_INSETS
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

internal val BOTTOM_INSETS
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)

internal fun topScrim(strength: Float) = Brush.verticalGradient(
    listOf(lerp(TOP_TINT, Color.Black, strength), lerp(Color.Transparent, Color.Black, strength)),
)

internal fun bottomScrim(strength: Float) = Brush.verticalGradient(
    listOf(lerp(Color.Transparent, Color.Black, strength), lerp(BOTTOM_TINT, Color.Black, strength)),
)

@Composable
fun ViewerScreen(
    onBack: () -> Unit,
    onEdit: (Medium) -> Unit,
    onViewed: (Long) -> Unit = {},
    viewModel: ViewerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var chrome by remember { mutableStateOf(true) }
    var videoMuted by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var info by remember { mutableStateOf(false) }
    var zoomed by remember { mutableStateOf(false) }
    var bottomBarHeight by remember { mutableStateOf(VIDEO_CONTROLS_BOTTOM) }
    var fileAction by remember { mutableStateOf<FileAction?>(null) }
    var metadata by remember { mutableStateOf(false) }
    var wallpaper by remember { mutableStateOf(false) }
    var privateMove by remember { mutableStateOf(false) }
    val pull = remember { Animatable(0f) }
    val density = LocalDensity.current
    val swipeThreshold = with(density) { SWIPE_THRESHOLD.toPx() }
    val scope = rememberCoroutineScope()

    val clock = remember { VideoClock() }
    val share = rememberShare()
    val moveToTrash = rememberMoveToTrash { allGone ->
        if (allGone && state.media.size <= 1) onBack()
    }

    if (state.media.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val pagerState = rememberPagerState(initialPage = state.startIndex) { state.media.size }
    val current = state.media[pagerState.currentPage.coerceAtMost(state.media.lastIndex)]
    val panorama = rememberPanoramaMode(current.uri, current.type == MediaType.Video, state.panoramaForAll)
    val sphere = panorama.sphere
    val locked by rememberUpdatedState(zoomed || sphere != null)
    val video = current.type == MediaType.Video
    val onVideo by rememberUpdatedState(video)
    var openedVideo by remember { mutableStateOf<Boolean?>(null) }
    if (openedVideo != video) {
        openedVideo = video
        chrome = if (video) state.barsOnVideos else state.barsOnPhotos
    }

    LaunchedEffect(current.id) {
        onViewed(current.id)
        zoomed = false
        viewModel.loadDetails(current)
    }

    SystemBars(visible = chrome)

    val pageAtEdge by rememberUpdatedState<(Float) -> Int?> { x ->
        val step = when {
            x < TAP_EDGE -> -1
            x > 1f - TAP_EDGE -> 1
            else -> 0
        }
        val turnable = state.paging.taps && !video && !locked && !pagerState.isScrollInProgress
        (pagerState.currentPage + step).takeIf { turnable && step != 0 && it in state.media.indices }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalSwipe(
                enabled = { start, size -> !locked && !(onVideo && isSideZone(start.x, size.width)) },
                onDrag = { _, dy -> if (!info) scope.launch { pull.snapTo(dy.coerceAtLeast(0f)) } },
                onRelease = { dy ->
                    when {
                        dy > swipeThreshold && info -> info = false
                        dy > swipeThreshold -> onBack()
                        dy < -swipeThreshold -> { chrome = true; info = true }
                    }
                    scope.launch { pull.animateTo(0f) }
                },
            ),
    ) {
        HorizontalPager(
            state = pagerState,
            key = { page -> state.media[page].id },
            userScrollEnabled = sphere == null && (video || state.paging.swipes),
            beyondViewportPageCount = if (state.paging.taps) 1 else 0,
            modifier = Modifier.fillMaxSize().instantTap { start, size ->
                pageAtEdge(start.x / size.width)?.let { page -> { scope.launch { pagerState.scrollToPage(page) } } }
            }.graphicsLayer {
                translationY = pull.value
                val shrink = 1f - (pull.value / size.height).coerceIn(0f, 1f) * 0.3f
                scaleX = shrink
                scaleY = shrink
            },
        ) { page ->
            val medium = state.media[page]
            if (medium.type == MediaType.Video) {
                if (page == pagerState.currentPage) {
                    VideoPlayer(
                        uri = medium.uri,
                        title = medium.name,
                        clock = clock,
                        resumeAt = remember(medium.id) { viewModel.resumeAt(medium) },
                        onLeave = { position, duration -> viewModel.savePosition(medium, position, duration) },
                        controlsVisible = chrome,
                        autoplayNext = state.autoplayNextVideo,
                        muted = videoMuted ?: state.startVideosMuted,
                        onMutedChange = { videoMuted = it },
                        backgroundPlayback = state.backgroundPlayback,
                        holdSpeed = state.holdSpeed,
                        centerPlayButton = state.centerPlayButton,
                        onToggleChrome = { chrome = !chrome },
                        onEnded = {
                            val ahead = state.media.drop(page + 1).indexOfFirst { it.type == MediaType.Video }
                            if (ahead >= 0) scope.launch { pagerState.animateScrollToPage(page + 1 + ahead) }
                        },
                        onZoomedChange = { zoomed = it },
                        panorama = sphere,
                        controlsBottom = bottomBarHeight,
                        scrim = state.scrim,
                    )
                } else {
                    VideoPoster(medium) { chrome = !chrome }
                }
            } else if (page == pagerState.currentPage && sphere != null) {
                PanoramaPhoto(medium.uri, sphere, onTap = { chrome = !chrome })
            } else {
                val zoom = rememberDeepZoomState()
                if (page == pagerState.currentPage) {
                    LaunchedEffect(zoom) {
                        snapshotFlow { (zoom.zoomableState.zoomFraction ?: 0f) > 0.01f }.collect { zoomed = it }
                    }
                }
                ZoomablePhoto(medium.uri, zoom, state.sharpPixels, onClick = { chrome = !chrome })
            }
        }

        AnimatedVisibility(
            visible = chrome,
            enter = fadeIn() + slideInVertically { -it / 3 },
            exit = fadeOut() + slideOutVertically { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            TopChrome(
                medium = current,
                infoOpen = info,
                panorama = panorama.available,
                panoramaOn = sphere != null,
                scrim = state.scrim,
                favorite = state.topFavorite,
                details = state.topDetails,
                onTogglePanorama = panorama.toggle,
                onBack = onBack,
                onToggleFavorite = { viewModel.toggleFavorite(current) },
                onToggleInfo = { info = !info },
            )
        }

        AnimatedVisibility(
            visible = chrome && info,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(
                bottom = if (current.type == MediaType.Video) {
                    bottomBarHeight + VIDEO_CONTROLS_HEIGHT + 12.dp
                } else {
                    bottomBarHeight + 12.dp
                },
            ),
        ) {
            DetailsPanel(current, state.details, onClose = { info = false })
        }

        AnimatedVisibility(
            visible = chrome,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter).onSizeChanged { size ->
                if (size.height > 0) bottomBarHeight = with(density) { size.height.toDp() }
            },
        ) {
            BottomChrome(
                scrim = state.scrim,
                layout = state.actions.only { it.fits(current.type) },
                onAction = { action ->
                    when (action) {
                        BarAction.Share -> share(listOf(current))
                        BarAction.Edit -> onEdit(current)
                        BarAction.SetAs -> runCatching { context.startActivity(setAsIntent(current)) }
                        BarAction.Delete -> moveToTrash(listOf(current))
                        BarAction.Copy -> fileAction = FileAction.Copy
                        BarAction.Move -> fileAction = FileAction.Move
                        BarAction.Rename -> fileAction = FileAction.Rename
                        BarAction.Metadata -> metadata = true
                        BarAction.Wallpaper -> wallpaper = true
                        BarAction.Private -> privateMove = true
                        BarAction.Frame -> clock.position?.let { at ->
                            viewModel.saveFrame(current, at) { place ->
                                val message = when (place) {
                                    null -> R.string.frame_save_failed
                                    CopyPlace.BesideOriginal -> R.string.frame_saved
                                    else -> R.string.editor_saved_to_pictures
                                }
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }
                        }
                        else -> Unit
                    }
                },
            )
        }
    }

    if (privateMove) {
        MoveToPrivate(
            media = remember { listOf(current) },
            onDone = {
                privateMove = false
                onBack()
            },
            onDismiss = { privateMove = false },
        )
    }

    if (wallpaper) {
        WallpaperSheet(
            onPick = { target ->
                wallpaper = false
                viewModel.setWallpaper(current, target) { done ->
                    val message = if (done) R.string.wallpaper_set else R.string.wallpaper_failed
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { wallpaper = false },
        )
    }

    MetadataEditor(
        medium = current.takeIf { metadata },
        onDismiss = { metadata = false },
        onSaved = { viewModel.loadDetails(current) },
    )

    FileActions(
        action = fileAction,
        media = listOf(current),
        onDone = {
            fileAction = null
            if (it == FileAction.Move) onBack()
        },
        onDismiss = { fileAction = null },
    )
}

@Composable
fun StandaloneViewer(uri: Uri, isVideo: Boolean, panoramaForAll: Boolean, scrim: Float, sharpPixels: Boolean, holdSpeed: HoldSpeed, startMuted: Boolean, centerPlayButton: Boolean, onBack: () -> Unit) {
    var chrome by remember { mutableStateOf(true) }
    var muted by rememberSaveable { mutableStateOf(startMuted) }
    val panorama = rememberPanoramaMode(uri, isVideo, panoramaForAll)
    val sphere = panorama.sphere
    SystemBars(visible = chrome)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!isVideo && sphere != null) {
            PanoramaPhoto(uri, sphere, onTap = { chrome = !chrome })
        } else if (isVideo) {
            VideoPlayer(
                uri = uri,
                title = uri.lastPathSegment.orEmpty(),
                controlsVisible = chrome,
                autoplayNext = false,
                muted = muted,
                onMutedChange = { muted = it },
                backgroundPlayback = false,
                holdSpeed = holdSpeed,
                centerPlayButton = centerPlayButton,
                onToggleChrome = { chrome = !chrome },
                onEnded = {},
                onZoomedChange = {},
                panorama = sphere,
                scrim = scrim,
            )
        } else {
            ZoomablePhoto(uri, rememberDeepZoomState(), sharpPixels, onClick = { chrome = !chrome })
        }
        AnimatedVisibility(
            visible = chrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(topScrim(scrim))
                    .windowInsetsPadding(TOP_INSETS)
                    .padding(8.dp),
            ) {
                BackAction(onClick = onBack, tint = CHROME_TEXT)
                Spacer(Modifier.weight(1f))
                if (panorama.available) PanoramaToggle(sphere != null, panorama.toggle)
            }
        }
    }
}

@Composable
private fun PanoramaToggle(on: Boolean, onToggle: () -> Unit) {
    IconAction(
        GalleryIcons.Panorama,
        onClick = onToggle,
        label = stringResource(R.string.action_panorama),
        tint = if (on) GalleryTheme.colors.accent else CHROME_TEXT,
    )
}

private const val TAP_EDGE = 0.25f
private const val MAX_ZOOM_OF_PIXELS = 2f
private const val MAX_ZOOM_OF_SCREEN = 6f
private const val DOUBLE_TAP_ZOOM_OF_SCREEN = 2f

@Composable
internal fun ZoomablePhoto(model: Any, state: ZoomableImageState, sharpPixels: Boolean, onClick: () -> Unit) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val doubleTap = remember { FillScreenOnDoubleTap { viewport } }
    val pixelArt = if (sharpPixels) rememberPixelArt(model) else null
    val coilSource = ZoomableImageSource.coil(model)
    ZoomableImage(
        image = pixelArt?.let { remember(it) { SharpPixelsSource(it) } } ?: coilSource,
        contentDescription = null,
        state = state,
        modifier = Modifier.fillMaxSize().onSizeChanged { viewport = it },
        onClick = { onClick() },
        onDoubleClick = doubleTap,
    )
}

private const val SHARP_PIXELS_MAX_SIDE = 2048

@Composable
private fun rememberPixelArt(model: Any): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, model) {
        val request = ImageRequest.Builder(context)
            .data(model)
            .size(SHARP_PIXELS_MAX_SIDE, SHARP_PIXELS_MAX_SIDE)
            .precision(Precision.INEXACT)
            .build()
        val image = (context.imageLoader.execute(request) as? SuccessResult)?.image
        value = image
            ?.takeIf { it.width < SHARP_PIXELS_MAX_SIDE && it.height < SHARP_PIXELS_MAX_SIDE }
            ?.toBitmap()
            ?.asImageBitmap()
    }
    return bitmap
}

private class SharpPixelsSource(private val bitmap: ImageBitmap) : ZoomableImageSource {
    @Composable
    override fun resolve(canvasSize: Flow<Size>): ZoomableImageSource.ResolveResult {
        val painter = remember(bitmap) { BitmapPainter(bitmap, filterQuality = FilterQuality.None) }
        return ZoomableImageSource.ResolveResult(delegate = ZoomableImageSource.PainterDelegate(painter))
    }
}

private class FillScreenOnDoubleTap(private val viewport: () -> IntSize) : DoubleClickToZoomListener {
    override suspend fun onDoubleClick(state: ZoomableState, centroid: Offset) {
        val content = state.contentTransformation.takeIf { it.isSpecified }?.contentSize ?: return
        val screen = viewport()
        if ((state.zoomFraction ?: 0f) > 0.01f || content.isEmpty() || screen == IntSize.Zero) {
            state.resetZoom()
            return
        }
        val widthScale = screen.width / content.width
        val heightScale = screen.height / content.height
        val fit = min(widthScale, heightScale)
        val fill = max(widthScale, heightScale)
        val target = max(fill, fit * DOUBLE_TAP_ZOOM_OF_SCREEN).coerceAtMost(state.zoomSpec.maximum.factor)
        state.zoomTo(target, centroid)
    }
}

@Composable
internal fun rememberDeepZoomState(): ZoomableImageState {
    var fitScale by remember { mutableFloatStateOf(0f) }
    val zoomable = rememberZoomableState(
        zoomSpec = ZoomSpec(maxZoomFactor = max(MAX_ZOOM_OF_PIXELS, fitScale * MAX_ZOOM_OF_SCREEN)),
    )
    LaunchedEffect(zoomable) {
        snapshotFlow {
            zoomable.contentTransformation.takeIf { it.isSpecified }
                ?.scaleMetadata?.initialScale?.takeIf { it != ScaleFactor.Unspecified }?.scaleX
        }.collect { if (it != null && it > 0f) fitScale = it }
    }
    return rememberZoomableImageState(zoomable)
}

private val SWIPE_THRESHOLD = 80.dp

@Composable
internal fun SystemBars(visible: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(visible) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (visible) controller.show(WindowInsetsCompat.Type.systemBars())
        else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(Unit) {
        val activity = context as? Activity
        val controller = activity?.let {
            WindowCompat.getInsetsController(it.window, it.window.decorView)
        }
        val wasLight = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (controller != null && wasLight != null) {
                controller.isAppearanceLightStatusBars = wasLight
                controller.isAppearanceLightNavigationBars = wasLight
            }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
internal fun VideoPoster(medium: Medium, onToggleChrome: () -> Unit) {
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onToggleChrome), contentAlignment = Alignment.Center) {
        AsyncImage(
            model = medium.uri,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
        Icon(GalleryIcons.Play, contentDescription = null, tint = CHROME_TEXT, modifier = Modifier.iconSize(40.dp))
    }
}

@Composable
private fun TopChrome(
    medium: Medium,
    infoOpen: Boolean,
    panorama: Boolean,
    panoramaOn: Boolean,
    scrim: Float,
    favorite: Boolean,
    details: Boolean,
    onTogglePanorama: () -> Unit,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleInfo: () -> Unit,
) {
    val accent = GalleryTheme.colors.accent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(topScrim(scrim))
            .windowInsetsPadding(TOP_INSETS)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackAction(onClick = onBack, tint = CHROME_TEXT)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                medium.name,
                style = GalleryTheme.type.meta,
                color = CHROME_TEXT,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val taken = medium.dateTaken.toZoned()
            Text(
                "${dateLabel(taken)} · ${timeLabel(taken)}",
                style = GalleryTheme.type.meta,
                color = CHROME_TEXT.copy(alpha = 0.72f),
            )
        }
        if (panorama) PanoramaToggle(panoramaOn, onTogglePanorama)
        if (favorite) {
            IconAction(
                GalleryIcons.Heart,
                onClick = onToggleFavorite,
                tint = if (medium.isFavorite) accent else CHROME_TEXT,
                label = stringResource(R.string.action_favorite),
            )
        }
        if (details) {
            IconAction(
                GalleryIcons.Info,
                onClick = onToggleInfo,
                tint = if (infoOpen) accent else CHROME_TEXT,
                label = stringResource(R.string.details_title),
            )
        }
    }
}

@Composable
private fun BottomChrome(scrim: Float, layout: BarLayout, onAction: (BarAction) -> Unit) {
    ActionBar(
        layout = layout,
        onAction = onAction,
        tint = CHROME_TEXT,
        modifier = Modifier
            .background(bottomScrim(scrim))
            .windowInsetsPadding(BOTTOM_INSETS)
            .padding(vertical = 12.dp),
    )
}

@Composable
private fun DetailsPanel(medium: Medium, details: MediaDetails, onClose: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Column(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .background(Color(0xD10B0B0C), shape)
            .border(1.dp, CHROME_TEXT.copy(alpha = 0.14f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.details_title),
                style = GalleryTheme.type.section,
                color = CHROME_TEXT.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(16.dp)
                    .wrapContentSize(unbounded = true)
                    .size(44.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClickLabel = stringResource(R.string.action_close), onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(GalleryIcons.Close, contentDescription = null, tint = CHROME_TEXT, modifier = Modifier.iconSize(16.dp))
            }
        }
        DetailRow(stringResource(R.string.details_size), formatSize(medium.size))
        details.dimensions?.let { DetailRow(stringResource(R.string.details_dimensions), it) }
        details.camera?.let { DetailRow(stringResource(R.string.details_camera), it) }
        details.exposure?.let { DetailRow(stringResource(R.string.details_exposure), it) }
        details.path?.let { DetailRow(stringResource(R.string.details_path), it) }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = GalleryTheme.type.body, color = CHROME_TEXT.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
        Text(value, style = GalleryTheme.type.meta, color = CHROME_TEXT, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun mimeOf(medium: Medium) = if (medium.type == MediaType.Video) "video/*" else "image/*"

private fun setAsIntent(medium: Medium) = Intent(Intent.ACTION_ATTACH_DATA).apply {
    setDataAndType(medium.uri, mimeOf(medium))
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
