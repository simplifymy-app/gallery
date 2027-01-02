package app.simplifymy.gallery.core.settings

import app.simplifymy.gallery.core.model.PhotoPaging
import app.simplifymy.gallery.ui.theme.Accent
import androidx.compose.ui.graphics.toArgb
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import app.simplifymy.gallery.core.model.BarAction
import app.simplifymy.gallery.core.model.BarLayout
import app.simplifymy.gallery.core.model.DateFormat
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSorting
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.model.HoldSpeed
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.ScrollDirection
import app.simplifymy.gallery.core.model.Sorting
import app.simplifymy.gallery.core.model.asFolderSorting
import app.simplifymy.gallery.ui.theme.AppIcon
import app.simplifymy.gallery.ui.theme.Contrast
import app.simplifymy.gallery.ui.theme.CornerStyle
import app.simplifymy.gallery.ui.theme.DetailsPlacement
import app.simplifymy.gallery.ui.theme.RowDensity
import app.simplifymy.gallery.ui.theme.ThumbnailSpacing
import app.simplifymy.gallery.ui.theme.GalleryFont
import app.simplifymy.gallery.ui.theme.TextScale
import app.simplifymy.gallery.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class GallerySettings(
    val themeMode: ThemeMode = ThemeMode.System,
    val contrast: Contrast = Contrast.Normal,
    val font: GalleryFont = GalleryFont.System,
    val textScale: TextScale = TextScale.Default,
    val corners: CornerStyle = CornerStyle.Default,
    val accentArgb: Int = Accent.Indigo.color.toArgb(),
    val touchFeedback: Boolean = true,
    val density: RowDensity = RowDensity.Comfortable,
    val appIcon: AppIcon = AppIcon.Carbon,
    val folderLayout: FolderLayout = FolderLayout.Grid,
    val folderColumns: Int = 3,
    val folderListColumns: Int = 1,
    val mediaColumns: Int = 3,
    val sorting: Sorting = Sorting(),
    val folderSorting: FolderSorting = FolderSorting(),
    val grouping: Grouping = Grouping.Day,
    val mediaFilter: MediaFilter = MediaFilter.All,
    val scrollDirection: ScrollDirection = ScrollDirection.Down,
    val overlayUi: Boolean = false,
    val fastScroll: Boolean = true,
    val cropThumbnails: Boolean = true,
    val showFolderNames: Boolean = true,
    val showFolderDetails: Boolean = false,
    val showRecent: Boolean = false,
    val detailsPlacement: DetailsPlacement = DetailsPlacement.Below,
    val thumbnailSpacing: ThumbnailSpacing = ThumbnailSpacing.Small,
    val showVideoDuration: Boolean = true,
    val autoplayNextVideo: Boolean = false,
    val startVideosMuted: Boolean = false,
    val centerPlayButton: Boolean = false,
    val backgroundPlayback: Boolean = false,
    val holdSpeed: HoldSpeed = HoldSpeed.Twice,
    val panoramaForAll: Boolean = false,
    val viewerScrim: Float = 0f,
    val sharpPixels: Boolean = false,
    val photoPaging: PhotoPaging = PhotoPaging.Swipe,
    val barsOnPhotos: Boolean = true,
    val barsOnVideos: Boolean = true,
    val topFavorite: Boolean = true,
    val topDetails: Boolean = true,
    val selectionBar: BarLayout = BarLayout.Selection,
    val viewerBar: BarLayout = BarLayout.Viewer,
    val language: Language = Language.System,
    val dateFormat: DateFormat = DateFormat.Device,
    val startFolder: Long? = null,
    val cleanShares: Boolean = true,
) {
    val shownFolderColumns: Int
        get() = when (folderLayout) {
            FolderLayout.Grid -> folderColumns
            FolderLayout.List -> folderListColumns
        }
}

@Serializable
data class SettingsSnapshot(
    val strings: Map<String, String> = emptyMap(),
    val ints: Map<String, Int> = emptyMap(),
    val longs: Map<String, Long> = emptyMap(),
    val floats: Map<String, Float> = emptyMap(),
    val booleans: Map<String, Boolean> = emptyMap(),
)

private const val BOOTSTRAP_PREFS = "bootstrap"
private const val BOOTSTRAP_LANGUAGE = "language"

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

private object Keys {
    val themeMode = stringPreferencesKey("theme_mode")
    val contrast = stringPreferencesKey("contrast")
    val font = stringPreferencesKey("font")
    val textScale = stringPreferencesKey("text_scale")
    val corners = stringPreferencesKey("corners")
    val accentArgb = intPreferencesKey("accent_argb")
    val touchFeedback = booleanPreferencesKey("touch_feedback")
    val density = stringPreferencesKey("row_density")
    val appIcon = stringPreferencesKey("app_icon")
    val folderLayout = stringPreferencesKey("folder_layout")
    val folderListColumns = intPreferencesKey("folder_list_columns")
    val folderColumns = intPreferencesKey("folder_columns")
    val mediaColumns = intPreferencesKey("media_columns")
    val sortKey = stringPreferencesKey("sort_key")
    val sortDesc = booleanPreferencesKey("sort_desc")
    val folderSortKey = stringPreferencesKey("folder_sort_key")
    val folderSortDesc = booleanPreferencesKey("folder_sort_desc")
    val grouping = stringPreferencesKey("grouping")
    val mediaFilter = stringPreferencesKey("media_filter")
    val scrollDirection = stringPreferencesKey("scroll_direction")
    val overlayUi = booleanPreferencesKey("overlay_ui")
    val fastScroll = booleanPreferencesKey("fast_scroll")
    val cropThumbnails = booleanPreferencesKey("crop_thumbnails")
    val showFolderNames = booleanPreferencesKey("show_folder_names")
    val showFolderDetails = booleanPreferencesKey("show_folder_details")
    val showRecent = booleanPreferencesKey("show_recent")
    val detailsPlacement = stringPreferencesKey("details_placement")
    val thumbnailSpacing = stringPreferencesKey("thumbnail_spacing")
    val showVideoDuration = booleanPreferencesKey("show_video_duration")
    val autoplayNextVideo = booleanPreferencesKey("autoplay_next_video")
    val centerPlayButton = booleanPreferencesKey("center_play_button")
    val startVideosMuted = booleanPreferencesKey("start_videos_muted")
    val backgroundPlayback = booleanPreferencesKey("background_playback")
    val holdSpeed = stringPreferencesKey("hold_speed")
    val copyPathAction = booleanPreferencesKey("copy_path_action")
    val panoramaForAll = booleanPreferencesKey("panorama_for_all")
    val viewerScrim = floatPreferencesKey("viewer_scrim")
    val sharpPixels = booleanPreferencesKey("sharp_pixels")
    val photoPaging = stringPreferencesKey("photo_paging")
    val barsOnPhotos = booleanPreferencesKey("bars_on_photos")
    val barsOnVideos = booleanPreferencesKey("bars_on_videos")
    val topFavorite = booleanPreferencesKey("top_favorite")
    val topDetails = booleanPreferencesKey("top_details")
    val selectionBar = stringPreferencesKey("selection_bar")
    val viewerBar = stringPreferencesKey("viewer_bar")
    val language = stringPreferencesKey("language")
    val dateFormat = stringPreferencesKey("date_format")
    val startFolder = longPreferencesKey("start_folder")
    val cleanShares = booleanPreferencesKey("clean_shares")
}

inline fun <reified T : Enum<T>> Preferences.enum(key: Preferences.Key<String>, fallback: T): T =
    this[key]?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: fallback

private inline fun <reified T> Map<String, Any>.only(): Map<String, T> =
    entries.mapNotNull { (name, value) -> (value as? T)?.let { name to it } }.toMap()

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    val settings: Flow<GallerySettings> = context.dataStore.data.map { p ->
        val defaults = GallerySettings()
        val sorting = Sorting(
            p.enum(Keys.sortKey, defaults.sorting.key),
            p[Keys.sortDesc] ?: defaults.sorting.descending,
        )
        val inheritedFolderSorting = sorting.asFolderSorting()
        GallerySettings(
            themeMode = p.enum(Keys.themeMode, defaults.themeMode),
            contrast = p.enum(Keys.contrast, defaults.contrast),
            font = p.enum(Keys.font, defaults.font),
            textScale = p.enum(Keys.textScale, defaults.textScale),
            corners = p.enum(Keys.corners, defaults.corners),
            accentArgb = p[Keys.accentArgb] ?: defaults.accentArgb,
            touchFeedback = p[Keys.touchFeedback] ?: defaults.touchFeedback,
            density = p.enum(Keys.density, defaults.density),
            appIcon = p.enum(Keys.appIcon, defaults.appIcon),
            folderLayout = p.enum(Keys.folderLayout, defaults.folderLayout),
            folderListColumns = p[Keys.folderListColumns] ?: defaults.folderListColumns,
            folderColumns = p[Keys.folderColumns] ?: defaults.folderColumns,
            mediaColumns = p[Keys.mediaColumns] ?: defaults.mediaColumns,
            sorting = sorting,
            folderSorting = FolderSorting(
                p.enum(Keys.folderSortKey, inheritedFolderSorting.key),
                p[Keys.folderSortDesc] ?: inheritedFolderSorting.descending,
            ),
            grouping = p.enum(Keys.grouping, defaults.grouping),
            mediaFilter = p.enum(Keys.mediaFilter, defaults.mediaFilter),
            scrollDirection = p.enum(Keys.scrollDirection, defaults.scrollDirection),
            overlayUi = p[Keys.overlayUi] ?: defaults.overlayUi,
            fastScroll = p[Keys.fastScroll] ?: defaults.fastScroll,
            cropThumbnails = p[Keys.cropThumbnails] ?: defaults.cropThumbnails,
            showFolderNames = p[Keys.showFolderNames] ?: defaults.showFolderNames,
            showFolderDetails = p[Keys.showFolderDetails] ?: defaults.showFolderDetails,
            showRecent = p[Keys.showRecent] ?: defaults.showRecent,
            detailsPlacement = p.enum(Keys.detailsPlacement, defaults.detailsPlacement),
            thumbnailSpacing = p.enum(Keys.thumbnailSpacing, defaults.thumbnailSpacing),
            showVideoDuration = p[Keys.showVideoDuration] ?: defaults.showVideoDuration,
            autoplayNextVideo = p[Keys.autoplayNextVideo] ?: defaults.autoplayNextVideo,
            centerPlayButton = p[Keys.centerPlayButton] ?: defaults.centerPlayButton,
            startVideosMuted = p[Keys.startVideosMuted] ?: defaults.startVideosMuted,
            backgroundPlayback = p[Keys.backgroundPlayback] ?: defaults.backgroundPlayback,
            holdSpeed = p.enum(Keys.holdSpeed, defaults.holdSpeed),
            panoramaForAll = p[Keys.panoramaForAll] ?: defaults.panoramaForAll,
            viewerScrim = (p[Keys.viewerScrim] ?: defaults.viewerScrim).coerceIn(0f, 1f),
            sharpPixels = p[Keys.sharpPixels] ?: defaults.sharpPixels,
            photoPaging = p.enum(Keys.photoPaging, defaults.photoPaging),
            barsOnPhotos = p[Keys.barsOnPhotos] ?: defaults.barsOnPhotos,
            barsOnVideos = p[Keys.barsOnVideos] ?: defaults.barsOnVideos,
            topFavorite = p[Keys.topFavorite] ?: defaults.topFavorite,
            topDetails = p[Keys.topDetails] ?: defaults.topDetails,
            selectionBar = BarLayout.decode(
                p[Keys.selectionBar],
                defaults.selectionBar.shown(BarAction.CopyPath, p[Keys.copyPathAction] == true),
            ),
            viewerBar = BarLayout.decode(p[Keys.viewerBar], defaults.viewerBar),
            language = p.enum(Keys.language, defaults.language),
            dateFormat = p.enum(Keys.dateFormat, defaults.dateFormat),
            startFolder = p[Keys.startFolder],
            cleanShares = p[Keys.cleanShares] ?: defaults.cleanShares,
        )
    }

    suspend fun setThemeMode(value: ThemeMode) = put(Keys.themeMode, value.name)
    suspend fun setContrast(value: Contrast) = put(Keys.contrast, value.name)
    suspend fun setFont(value: GalleryFont) = put(Keys.font, value.name)
    suspend fun setTextScale(value: TextScale) = put(Keys.textScale, value.name)
    suspend fun setCorners(value: CornerStyle) = put(Keys.corners, value.name)
    suspend fun setAccent(argb: Int) = put(Keys.accentArgb, argb)
    suspend fun setTouchFeedback(value: Boolean) = put(Keys.touchFeedback, value)
    suspend fun setDensity(value: RowDensity) = put(Keys.density, value.name)
    suspend fun setAppIcon(value: AppIcon) = put(Keys.appIcon, value.name)
    suspend fun setFolderLayout(value: FolderLayout) = put(Keys.folderLayout, value.name)
    suspend fun setFolderColumns(layout: FolderLayout, value: Int) = put(
        when (layout) {
            FolderLayout.Grid -> Keys.folderColumns
            FolderLayout.List -> Keys.folderListColumns
        },
        value,
    )
    suspend fun setMediaColumns(value: Int) = put(Keys.mediaColumns, value)
    suspend fun setGrouping(value: Grouping) = put(Keys.grouping, value.name)
    suspend fun setCropThumbnails(value: Boolean) = put(Keys.cropThumbnails, value)
    suspend fun setMediaFilter(value: MediaFilter) = put(Keys.mediaFilter, value.name)
    suspend fun setScrollDirection(value: ScrollDirection) = put(Keys.scrollDirection, value.name)
    suspend fun setOverlayUi(value: Boolean) = put(Keys.overlayUi, value)
    suspend fun setFastScroll(value: Boolean) = put(Keys.fastScroll, value)
    suspend fun setShowFolderNames(value: Boolean) = put(Keys.showFolderNames, value)
    suspend fun setShowFolderDetails(value: Boolean) = put(Keys.showFolderDetails, value)
    suspend fun setShowRecent(value: Boolean) = put(Keys.showRecent, value)
    suspend fun setDetailsPlacement(value: DetailsPlacement) = put(Keys.detailsPlacement, value.name)
    suspend fun setThumbnailSpacing(value: ThumbnailSpacing) = put(Keys.thumbnailSpacing, value.name)
    suspend fun setShowVideoDuration(value: Boolean) = put(Keys.showVideoDuration, value)
    suspend fun setAutoplayNextVideo(value: Boolean) = put(Keys.autoplayNextVideo, value)
    suspend fun setCenterPlayButton(value: Boolean) = put(Keys.centerPlayButton, value)
    suspend fun setStartVideosMuted(value: Boolean) = put(Keys.startVideosMuted, value)
    suspend fun setBackgroundPlayback(value: Boolean) = put(Keys.backgroundPlayback, value)
    suspend fun setHoldSpeed(value: HoldSpeed) = put(Keys.holdSpeed, value.name)
    suspend fun setPanoramaForAll(value: Boolean) = put(Keys.panoramaForAll, value)
    suspend fun setViewerScrim(value: Float) = put(Keys.viewerScrim, value.coerceIn(0f, 1f))
    suspend fun setSharpPixels(value: Boolean) = put(Keys.sharpPixels, value)
    suspend fun setPhotoPaging(value: PhotoPaging) = put(Keys.photoPaging, value.name)
    suspend fun setBarsOnPhotos(value: Boolean) = put(Keys.barsOnPhotos, value)
    suspend fun setBarsOnVideos(value: Boolean) = put(Keys.barsOnVideos, value)
    suspend fun setTopFavorite(value: Boolean) = put(Keys.topFavorite, value)
    suspend fun setTopDetails(value: Boolean) = put(Keys.topDetails, value)
    suspend fun setSelectionBar(value: BarLayout) = put(Keys.selectionBar, value.encode())
    suspend fun setViewerBar(value: BarLayout) = put(Keys.viewerBar, value.encode())
    suspend fun setDateFormat(value: DateFormat) = put(Keys.dateFormat, value.name)
    suspend fun setCleanShares(value: Boolean) = put(Keys.cleanShares, value)
    suspend fun setStartFolder(bucketId: Long?) {
        context.dataStore.edit { if (bucketId == null) it.remove(Keys.startFolder) else it[Keys.startFolder] = bucketId }
    }

    suspend fun setLanguage(value: Language) {
        context.getSharedPreferences(BOOTSTRAP_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(BOOTSTRAP_LANGUAGE, value.name)
            .apply()
        put(Keys.language, value.name)
    }

    suspend fun setSorting(value: Sorting) {
        context.dataStore.edit {
            it[Keys.sortKey] = value.key.name
            it[Keys.sortDesc] = value.descending
        }
    }

    suspend fun setFolderSorting(value: FolderSorting) {
        context.dataStore.edit {
            it[Keys.folderSortKey] = value.key.name
            it[Keys.folderSortDesc] = value.descending
        }
    }

    suspend fun snapshot(): SettingsSnapshot {
        val values = context.dataStore.data.first().asMap().mapKeys { it.key.name }
        return SettingsSnapshot(
            strings = values.only(),
            ints = values.only(),
            longs = values.only(),
            floats = values.only(),
            booleans = values.only(),
        )
    }

    suspend fun restore(snapshot: SettingsSnapshot) {
        context.dataStore.edit { prefs ->
            prefs.clear()
            snapshot.strings.forEach { (name, value) -> prefs[stringPreferencesKey(name)] = value }
            snapshot.ints.forEach { (name, value) -> prefs[intPreferencesKey(name)] = value }
            snapshot.longs.forEach { (name, value) -> prefs[longPreferencesKey(name)] = value }
            snapshot.floats.forEach { (name, value) -> prefs[floatPreferencesKey(name)] = value }
            snapshot.booleans.forEach { (name, value) -> prefs[booleanPreferencesKey(name)] = value }
        }
        val restored = settings.first()
        context.getSharedPreferences(BOOTSTRAP_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(BOOTSTRAP_LANGUAGE, restored.language.name)
            .apply()
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}

fun Context.storedLanguage(): Language =
    getSharedPreferences(BOOTSTRAP_PREFS, Context.MODE_PRIVATE)
        .getString(BOOTSTRAP_LANGUAGE, null)
        ?.let { stored -> Language.entries.firstOrNull { it.name == stored } }
        ?: Language.System

fun Context.withLanguage(language: Language): Context {
    if (language == Language.System) return this
    val configuration = Configuration(resources.configuration).apply {
        setLocales(LocaleList(Locale.forLanguageTag(language.tag)))
    }
    return createConfigurationContext(configuration)
}
