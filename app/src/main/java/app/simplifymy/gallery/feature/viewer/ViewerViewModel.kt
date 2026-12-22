package app.simplifymy.gallery.feature.viewer

import app.simplifymy.gallery.core.model.PhotoPaging
import kotlinx.coroutines.NonCancellable
import app.simplifymy.gallery.core.model.HoldSpeed
import android.content.IntentSender
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.data.MediaWriter
import app.simplifymy.gallery.core.data.PlaybackPositions
import app.simplifymy.gallery.core.data.WallpaperSetter
import app.simplifymy.gallery.core.data.WallpaperTarget
import app.simplifymy.gallery.core.media.MediaDetails
import app.simplifymy.gallery.core.media.MediaDetailsLoader
import app.simplifymy.gallery.core.model.BarLayout
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.model.sortedBy
import app.simplifymy.gallery.core.model.with
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.navigation.Viewer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ViewerUiState(
    val media: List<Medium> = emptyList(),
    val startIndex: Int = 0,
    val details: MediaDetails = MediaDetails(),
    val autoplayNextVideo: Boolean = false,
    val startVideosMuted: Boolean = false,
    val backgroundPlayback: Boolean = false,
    val holdSpeed: HoldSpeed = HoldSpeed.Off,
    val panoramaForAll: Boolean = false,
    val scrim: Float = 0f,
    val sharpPixels: Boolean = false,
    val paging: PhotoPaging = PhotoPaging.Swipe,
    val barsOnPhotos: Boolean = true,
    val barsOnVideos: Boolean = true,
    val topFavorite: Boolean = true,
    val topDetails: Boolean = true,
    val actions: BarLayout = BarLayout.Viewer,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ViewerViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val writer: MediaWriter,
    private val detailsLoader: MediaDetailsLoader,
    private val settings: SettingsRepository,
    private val wallpapers: WallpaperSetter,
    private val positions: PlaybackPositions,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<Viewer>()
    private val details = MutableStateFlow(MediaDetails())

    private val library = combine(settings.settings, repository.folderView(route.bucketId), GallerySettings::with).flatMapLatest { config ->
        repository.mediaIn(route.bucketId, config.mediaFilter).map { media ->
            val sorted = media.sortedBy(config.sorting)
            ViewerUiState(
                media = sorted,
                startIndex = sorted.indexOfFirst { it.id == route.mediumId }.coerceAtLeast(0),
                autoplayNextVideo = config.autoplayNextVideo,
                startVideosMuted = config.startVideosMuted,
                backgroundPlayback = config.backgroundPlayback,
                holdSpeed = config.holdSpeed,
                panoramaForAll = config.panoramaForAll,
                scrim = config.viewerScrim,
                sharpPixels = config.sharpPixels,
                paging = config.photoPaging,
                barsOnPhotos = config.barsOnPhotos,
                barsOnVideos = config.barsOnVideos,
                topFavorite = config.topFavorite,
                topDetails = config.topDetails,
                actions = config.viewerBar,
            )
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<ViewerUiState> =
        combine(library, details) { viewer, info -> viewer.copy(details = info) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewerUiState())

    fun loadDetails(medium: Medium) = viewModelScope.launch {
        details.value = detailsLoader.load(medium.id, medium.type)
    }

    fun toggleFavorite(medium: Medium) = viewModelScope.launch {
        repository.setFavorite(medium, !medium.isFavorite)
    }

    fun setWallpaper(medium: Medium, target: WallpaperTarget, onDone: (Boolean) -> Unit) = viewModelScope.launch {
        onDone(wallpapers.set(medium, target))
    }

    fun resumeAt(medium: Medium): Long = positions.get(medium.id)

    fun savePosition(medium: Medium, position: Long, duration: Long) = positions.save(medium.id, position, duration)

    private var trashing: Medium? = null

    fun trash(medium: Medium): IntentSender {
        trashing = medium
        return writer.trashRequest(listOf(medium), trashed = true)
    }

    fun onTrashed() {
        val gone = listOfNotNull(trashing)
        trashing = null
        viewModelScope.launch(NonCancellable) { repository.forget(gone) }
    }
}
