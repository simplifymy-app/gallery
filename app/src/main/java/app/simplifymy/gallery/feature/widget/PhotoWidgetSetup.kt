package app.simplifymy.gallery.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.runComposition
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.AppTheme
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.settings.storedLanguage
import app.simplifymy.gallery.core.settings.withLanguage
import app.simplifymy.gallery.feature.permission.MediaAccess
import app.simplifymy.gallery.feature.permission.MediaPermissionGate
import app.simplifymy.gallery.feature.permission.mediaAccess
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.CheckBox
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.MediaThumbnail
import app.simplifymy.gallery.ui.component.PickerRow
import app.simplifymy.gallery.ui.component.Section
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.component.ToggleRow
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class PhotoWidgetSetupActivity : ComponentActivity() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withLanguage(base.storedLanguage()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(RESULT_CANCELED, result)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        setContent {
            AppTheme {
                MediaPermissionGate {
                    PhotoWidgetSetupScreen(
                        onBack = ::finish,
                        onSaved = {
                            setResult(RESULT_OK, result)
                            finish()
                        },
                    )
                }
            }
        }
    }
}

@HiltViewModel
class PhotoWidgetSetupViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedState: SavedStateHandle,
    private val repository: MediaRepository,
) : ViewModel() {

    private val appWidgetId: Int = checkNotNull(savedState[AppWidgetManager.EXTRA_APPWIDGET_ID])
    private val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)

    private val _config = MutableStateFlow(PhotoWidgetConfig())
    val config: StateFlow<PhotoWidgetConfig> = _config

    val previewSize: DpSize = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId).let { options ->
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (width > 0 && height > 0) DpSize(width.dp, height.dp) else DefaultPreviewSize
    }

    private val stored = viewModelScope.async { getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) }

    @OptIn(ExperimentalCoroutinesApi::class, ExperimentalGlanceApi::class)
    val preview: StateFlow<RemoteViews?> = _config
        .mapLatest { config ->
            val state = loadPhotos(context, config, stored.await().turn, context.pixels(previewSize))
            PhotoWidgetPreview(state, config).runComposition(context, glanceId, sizes = listOf(previewSize)).first()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _favoriteCount = MutableStateFlow(0)
    val favoriteCount: StateFlow<Int> = _favoriteCount

    val folders: StateFlow<List<Folder>> = repository.folders(MediaFilter.All)
        .map { folders -> folders.sortedByDescending(Folder::dateTaken) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            if (context.mediaAccess() != MediaAccess.Denied) repository.sync()
        }
        viewModelScope.launch {
            val provider = AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId)?.provider
            _config.value = stored.await().toConfig(PhotoWidgetConfig(layout = defaultLayout(provider)))
            _favoriteCount.value = repository.favorites().size
        }
    }

    fun update(change: (PhotoWidgetConfig) -> PhotoWidgetConfig) = _config.update(change)

    fun toggleFolder(bucketId: Long) = update {
        it.copy(folders = if (bucketId in it.folders) it.folders - bucketId else it.folders + bucketId)
    }

    fun save(onSaved: () -> Unit) {
        viewModelScope.launch {
            val config = _config.value
            updateAppWidgetState(context, glanceId) { it.store(config) }
            PhotoWidget().update(context, glanceId)
            scheduleRefresh(context, appWidgetId, config.refresh)
            onSaved()
        }
    }
}

private val DefaultPreviewSize = DpSize(180.dp, 180.dp)

@Composable
fun PhotoWidgetSetupScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: PhotoWidgetSetupViewModel = hiltViewModel(),
) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    val colors = GalleryTheme.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackAction(onClick = onBack)
            Text(stringResource(R.string.widget_title), style = GalleryTheme.type.title, color = colors.text)
        }

        WidgetPreview(preview, viewModel.previewSize)

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Section(stringResource(R.string.widget_sources)) {
                SourceRow(
                    name = stringResource(R.string.widget_favorites),
                    count = favoriteCount,
                    checked = config.favorites,
                    onClick = { viewModel.update { it.copy(favorites = !it.favorites) } },
                ) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(ControlRadius)).background(colors.surfaceAlt),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(GalleryIcons.Heart, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
                    }
                }
                folders.forEach { folder ->
                    SourceRow(
                        name = folder.name,
                        count = folder.itemCount,
                        checked = folder.bucketId in config.folders,
                        onClick = { viewModel.toggleFolder(folder.bucketId) },
                    ) {
                        MediaThumbnail(model = folder.coverUri, modifier = Modifier.size(36.dp))
                    }
                }
                if (config.favorites && config.folders.isNotEmpty()) {
                    ToggleRow(
                        label = stringResource(R.string.widget_boost),
                        hint = stringResource(R.string.widget_boost_hint),
                        checked = config.boostFavorites,
                        onChange = { on -> viewModel.update { it.copy(boostFavorites = on) } },
                    )
                }
            }

            Section(stringResource(R.string.widget_display)) {
                PickerRow(stringResource(R.string.widget_order)) {
                    SegmentedPicker(PhotoOrder.entries, config.order, { order -> viewModel.update { it.copy(order = order) } }) {
                        stringResource(it.labelRes)
                    }
                }
                PickerRow(stringResource(R.string.widget_layout)) {
                    SegmentedPicker(PhotoLayout.entries, config.layout, { layout -> viewModel.update { it.copy(layout = layout) } }) {
                        stringResource(it.labelRes)
                    }
                }
                PickerRow(stringResource(R.string.widget_refresh)) {
                    SegmentedPicker(PhotoRefresh.entries, config.refresh, { refresh -> viewModel.update { it.copy(refresh = refresh) } }) {
                        stringResource(it.labelRes)
                    }
                }
                PickerRow(stringResource(R.string.widget_tap)) {
                    SegmentedPicker(PhotoTap.entries, config.tap, { tap -> viewModel.update { it.copy(tap = tap) } }) {
                        stringResource(it.labelRes)
                    }
                }
            }

            Section(stringResource(R.string.widget_appearance)) {
                PickerRow(stringResource(R.string.setting_corner_radius)) {
                    SegmentedPicker(WidgetCorners.entries, config.corners, { corners -> viewModel.update { it.copy(corners = corners) } }) {
                        it.radius?.value?.toInt()?.toString() ?: stringResource(R.string.follow_system)
                    }
                }
            }

            Section(stringResource(R.string.widget_captions)) {
                ToggleRow(stringResource(R.string.widget_show_name), null, config.showName) { on ->
                    viewModel.update { it.copy(showName = on) }
                }
                ToggleRow(stringResource(R.string.widget_show_date), null, config.showDate) { on ->
                    viewModel.update { it.copy(showDate = on) }
                }
                ToggleRow(stringResource(R.string.widget_photos_only), stringResource(R.string.widget_photos_only_hint), config.photosOnly) { on ->
                    viewModel.update { it.copy(photosOnly = on) }
                }
            }
        }

        Box(
            modifier = Modifier
                .padding(Spacing.screen)
                .fillMaxWidth()
                .heightIn(min = Spacing.hitTarget)
                .clip(RoundedCornerShape(ControlRadius))
                .background(colors.accent)
                .clickable { viewModel.save(onSaved) },
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.widget_save), style = GalleryTheme.type.label, color = colors.onAccent)
        }
    }
}

@Composable
private fun SourceRow(name: String, count: Int, checked: Boolean, onClick: () -> Unit, leading: @Composable () -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.screen, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CheckBox(checked)
        leading()
        Column(Modifier.weight(1f)) {
            Text(name, style = GalleryTheme.type.body, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatCount(count), style = GalleryTheme.type.meta, color = colors.textFaint)
        }
    }
}

@Composable
private fun WidgetPreview(views: RemoteViews?, size: DpSize) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(size.height.coerceAtMost(240.dp) + 24.dp)
            .background(GalleryTheme.colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { FrameLayout(it) },
            update = { frame ->
                frame.removeAllViews()
                views?.let { frame.addView(it.apply(frame.context, frame)) }
            },
            modifier = Modifier.size(size.width.coerceAtMost(360.dp), size.height.coerceAtMost(240.dp)),
        )
    }
}
