package app.simplifymy.gallery.feature.settings

import app.simplifymy.gallery.core.model.PhotoPaging
import app.simplifymy.gallery.core.model.HoldSpeed
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.simplifymy.gallery.core.backup.BackupRepository
import app.simplifymy.gallery.core.model.BarLayout
import app.simplifymy.gallery.core.model.DateFormat
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSorting
import app.simplifymy.gallery.core.model.Sorting
import app.simplifymy.gallery.core.settings.AppIconManager
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.ScrollDirection
import app.simplifymy.gallery.core.settings.Language
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.ui.theme.AppIcon
import app.simplifymy.gallery.ui.theme.Contrast
import app.simplifymy.gallery.ui.theme.CornerStyle
import app.simplifymy.gallery.ui.theme.DetailsPlacement
import app.simplifymy.gallery.ui.theme.RowDensity
import app.simplifymy.gallery.ui.theme.ThumbnailSpacing
import app.simplifymy.gallery.ui.theme.GalleryFont
import app.simplifymy.gallery.ui.theme.TextScale
import app.simplifymy.gallery.ui.theme.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val appIcons: AppIconManager,
    private val backup: BackupRepository,
    media: MediaRepository,
) : ViewModel() {

    val folders: StateFlow<List<Folder>> = media.folders(MediaFilter.All)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ignoredCount: StateFlow<Int> = media.ignoredFolders.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val settings: StateFlow<GallerySettings> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GallerySettings())

    fun setThemeMode(value: ThemeMode) = update { repository.setThemeMode(value) }
    fun setContrast(value: Contrast) = update { repository.setContrast(value) }
    fun setFont(value: GalleryFont) = update { repository.setFont(value) }
    fun setTextScale(value: TextScale) = update { repository.setTextScale(value) }
    fun setCorners(value: CornerStyle) = update { repository.setCorners(value) }
    fun setAccent(argb: Int) = update { repository.setAccent(argb) }
    fun setDensity(value: RowDensity) = update { repository.setDensity(value) }
    fun setTouchFeedback(value: Boolean) = update { repository.setTouchFeedback(value) }

    fun setAppIcon(value: AppIcon) = update {
        repository.setAppIcon(value)
        appIcons.request(value)
    }

    fun setGrouping(value: Grouping) = update { repository.setGrouping(value) }
    fun setSorting(value: Sorting) = update { repository.setSorting(value) }
    fun setFolderSorting(value: FolderSorting) = update { repository.setFolderSorting(value) }
    fun setFolderLayout(value: FolderLayout) = update { repository.setFolderLayout(value) }
    fun setFolderColumns(value: Int) = update { repository.setFolderColumns(settings.value.folderLayout, value) }
    fun setMediaColumns(value: Int) = update { repository.setMediaColumns(value) }
    fun setScrollDirection(value: ScrollDirection) = update { repository.setScrollDirection(value) }
    fun setOverlayUi(value: Boolean) = update { repository.setOverlayUi(value) }
    fun setFastScroll(value: Boolean) = update { repository.setFastScroll(value) }
    fun setCropThumbnails(value: Boolean) = update { repository.setCropThumbnails(value) }
    fun setShowFolderNames(value: Boolean) = update { repository.setShowFolderNames(value) }
    fun setShowFolderDetails(value: Boolean) = update { repository.setShowFolderDetails(value) }
    fun setShowRecent(value: Boolean) = update { repository.setShowRecent(value) }
    fun setStartFolder(bucketId: Long?) = update { repository.setStartFolder(bucketId) }
    fun setDetailsPlacement(value: DetailsPlacement) = update { repository.setDetailsPlacement(value) }
    fun setThumbnailSpacing(value: ThumbnailSpacing) = update { repository.setThumbnailSpacing(value) }
    fun setShowVideoDuration(value: Boolean) = update { repository.setShowVideoDuration(value) }
    fun setAutoplayNextVideo(value: Boolean) = update { repository.setAutoplayNextVideo(value) }
    fun setCenterPlayButton(value: Boolean) = update { repository.setCenterPlayButton(value) }
    fun setStartVideosMuted(value: Boolean) = update { repository.setStartVideosMuted(value) }
    fun setBackgroundPlayback(value: Boolean) = update { repository.setBackgroundPlayback(value) }
    fun setHoldSpeed(value: HoldSpeed) = update { repository.setHoldSpeed(value) }
    fun setPanoramaForAll(value: Boolean) = update { repository.setPanoramaForAll(value) }
    fun setViewerScrim(value: Float) = update { repository.setViewerScrim(value) }
    fun setPhotoPaging(value: PhotoPaging) = update { repository.setPhotoPaging(value) }
    fun setBarsOnPhotos(value: Boolean) = update { repository.setBarsOnPhotos(value) }
    fun setBarsOnVideos(value: Boolean) = update { repository.setBarsOnVideos(value) }
    fun setTopFavorite(value: Boolean) = update { repository.setTopFavorite(value) }
    fun setTopDetails(value: Boolean) = update { repository.setTopDetails(value) }
    fun setSharpPixels(value: Boolean) = update { repository.setSharpPixels(value) }
    fun setSelectionBar(value: BarLayout) = update { repository.setSelectionBar(value) }
    fun setViewerBar(value: BarLayout) = update { repository.setViewerBar(value) }
    fun setCleanShares(value: Boolean) = update { repository.setCleanShares(value) }
    fun setDateFormat(value: DateFormat) = update { repository.setDateFormat(value) }
    fun setLanguage(value: Language, onApplied: () -> Unit) = viewModelScope.launch {
        repository.setLanguage(value)
        onApplied()
    }

    fun exportBackup(uri: Uri, onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(backup.export(uri)) }
    fun importBackup(uri: Uri, onDone: (Boolean) -> Unit) = viewModelScope.launch { onDone(backup.import(uri)) }

    private fun update(block: suspend () -> Unit) = viewModelScope.launch { block() }
}
