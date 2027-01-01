package app.simplifymy.gallery.feature.vault

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.feature.viewer.BOTTOM_INSETS
import app.simplifymy.gallery.feature.viewer.CHROME_TEXT
import app.simplifymy.gallery.feature.viewer.SystemBars
import app.simplifymy.gallery.feature.viewer.TOP_INSETS
import app.simplifymy.gallery.feature.viewer.VideoPlayer
import app.simplifymy.gallery.feature.viewer.VideoPoster
import app.simplifymy.gallery.feature.viewer.ZoomablePhoto
import app.simplifymy.gallery.feature.viewer.bottomScrim
import app.simplifymy.gallery.feature.viewer.rememberDeepZoomState
import app.simplifymy.gallery.feature.viewer.topScrim
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.theme.GalleryTheme

@Composable
fun VaultViewerScreen(onBack: () -> Unit, viewModel: VaultFolderViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var chrome by remember { mutableStateOf(true) }
    var videoMuted by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var deleting by remember { mutableStateOf<Set<Long>?>(null) }
    val restore = rememberRestore(viewModel)
    val scrim = state.settings.viewerScrim

    if (state.items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        if (state.loaded) LaunchedEffect(Unit) { onBack() }
        return
    }

    val start = remember { state.items.indexOfFirst { it.id == viewModel.startId }.coerceAtLeast(0) }
    val pager = rememberPagerState(initialPage = start) { state.items.size }
    val current = state.items.getOrNull(pager.currentPage) ?: return
    val toggleChrome = { chrome = !chrome }
    SystemBars(visible = chrome)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pager, key = { state.items[it].id }, modifier = Modifier.fillMaxSize()) { page ->
            val medium = state.items[page]
            when {
                medium.type != MediaType.Video -> ZoomablePhoto(medium.uri, rememberDeepZoomState(), state.settings.sharpPixels, onClick = toggleChrome)
                page == pager.currentPage -> VideoPlayer(
                    uri = medium.uri,
                    title = medium.name,
                    controlsVisible = chrome,
                    autoplayNext = false,
                    muted = videoMuted ?: state.settings.startVideosMuted,
                    onMutedChange = { videoMuted = it },
                    backgroundPlayback = false,
                    holdSpeed = state.settings.holdSpeed,
                    centerPlayButton = state.settings.centerPlayButton,
                    onToggleChrome = toggleChrome,
                    onEnded = {},
                    onZoomedChange = {},
                    scrim = scrim,
                )
                else -> VideoPoster(medium, toggleChrome)
            }
        }

        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(topScrim(scrim)).windowInsetsPadding(TOP_INSETS).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackAction(onClick = onBack, tint = CHROME_TEXT)
                Text(
                    current.name,
                    style = GalleryTheme.type.meta,
                    color = CHROME_TEXT,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
            }
        }

        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Row(
                modifier = Modifier.fillMaxWidth().background(bottomScrim(scrim)).windowInsetsPadding(BOTTOM_INSETS).padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconAction(GalleryIcons.Undo, label = stringResource(R.string.action_restore), tint = CHROME_TEXT, onClick = { restore(setOf(current.id)) })
                IconAction(GalleryIcons.Trash, label = stringResource(R.string.action_delete_forever), tint = CHROME_TEXT, onClick = { deleting = setOf(current.id) })
            }
        }
    }

    deleting?.let { ids ->
        DeleteForever(onConfirm = { viewModel.delete(ids) }, onDismiss = { deleting = null })
    }
}
