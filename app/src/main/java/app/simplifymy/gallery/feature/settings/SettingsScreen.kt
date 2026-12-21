package app.simplifymy.gallery.feature.settings

import app.simplifymy.gallery.feature.viewer.speedLabel
import app.simplifymy.gallery.core.model.HoldSpeed
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.ui.platform.LocalContext
import app.simplifymy.gallery.ui.component.ConfirmDialog
import java.time.LocalDate
import java.util.Locale
import app.simplifymy.gallery.core.settings.Language
import app.simplifymy.gallery.core.settings.storedLanguage
import app.simplifymy.gallery.core.settings.withLanguage
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.ui.theme.captionShade
import app.simplifymy.gallery.core.model.RECENT_BUCKET_ID
import app.simplifymy.gallery.ui.component.GallerySheet
import app.simplifymy.gallery.ui.component.SheetRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.simplifymy.gallery.core.model.DateFormat
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.model.ScrollDirection
import app.simplifymy.gallery.core.model.FOLDER_COLUMN_RANGE
import app.simplifymy.gallery.core.model.MEDIA_COLUMN_RANGE
import app.simplifymy.gallery.core.model.FolderSortKey
import app.simplifymy.gallery.core.model.SortKey
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.feature.editor.ValueSlider
import app.simplifymy.gallery.feature.permission.SkipMediaPromptsRow
import app.simplifymy.gallery.ui.component.AccentPicker
import app.simplifymy.gallery.ui.component.DropdownSetting
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.BackAction
import app.simplifymy.gallery.ui.component.IconAction
import app.simplifymy.gallery.ui.component.MediaThumbnail
import app.simplifymy.gallery.ui.component.MenuStepper
import app.simplifymy.gallery.ui.component.PickerRow
import app.simplifymy.gallery.ui.component.Section
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.component.ToggleRow
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.formatSize
import app.simplifymy.gallery.ui.theme.Accent
import app.simplifymy.gallery.ui.theme.AppIcon
import app.simplifymy.gallery.ui.theme.Contrast
import app.simplifymy.gallery.ui.theme.CornerStyle
import app.simplifymy.gallery.ui.theme.DetailsPlacement
import app.simplifymy.gallery.ui.theme.GalleryFont
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import app.simplifymy.gallery.ui.theme.TextScale
import app.simplifymy.gallery.ui.theme.ThemeMode
import app.simplifymy.gallery.ui.theme.ThumbnailSpacing
import kotlin.math.roundToInt

private const val CONTACT_URL = "https://www.simplifymy.app/contact/"
private val SAMPLE_DATE = LocalDate.of(1981, 1, 31)
private const val BACKUP_MIME = "application/json"
private val BACKUP_OPEN_TYPES = arrayOf(BACKUP_MIME, "application/octet-stream", "text/plain")

private fun backupFileName() = "simplify-gallery-${LocalDate.now()}.json"

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenIgnored: () -> Unit,
    onOpenActionBars: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var pickStartFolder by remember { mutableStateOf(false) }
    val colors = GalleryTheme.colors
    var customAccent by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    val activity = LocalActivity.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(CreateDocument(BACKUP_MIME)) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.exportBackup(uri) { saved ->
            Toast.makeText(context, if (saved) R.string.backup_exported else R.string.backup_export_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val importLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        viewModel.importBackup(uri) { restored ->
            val localized = context.withLanguage(context.storedLanguage())
            Toast.makeText(localized, if (restored) R.string.backup_imported else R.string.backup_import_failed, Toast.LENGTH_SHORT).show()
            if (restored) activity?.recreate()
        }
    }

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
            Text(stringResource(R.string.settings_title), style = GalleryTheme.type.title, color = colors.text)
        }

        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.screen),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Section(stringResource(R.string.section_theme)) {
                DropdownSetting(
                    label = stringResource(R.string.setting_mode),
                    options = ThemeMode.entries,
                    selected = settings.themeMode,
                    onSelect = viewModel::setThemeMode,
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { stringResource(it.labelRes) }
                AccentRow(
                    argb = settings.accentArgb,
                    custom = customAccent,
                    onSelect = { viewModel.setAccent(it) },
                    onToggleCustom = { customAccent = !customAccent },
                )
                if (customAccent) {
                    Box(Modifier.padding(horizontal = Spacing.screen)) {
                        AccentPicker(settings.accentArgb, viewModel::setAccent)
                    }
                }
                PickerRow(stringResource(R.string.setting_contrast)) {
                    SegmentedPicker(Contrast.entries, settings.contrast, viewModel::setContrast) { stringResource(it.labelRes) }
                }
                PickerRow(stringResource(R.string.setting_corner_radius)) {
                    SegmentedPicker(CornerStyle.entries, settings.corners, viewModel::setCorners) { it.label }
                }
                ToggleRow(
                    stringResource(R.string.setting_touch_feedback),
                    hint = null,
                    settings.touchFeedback,
                    viewModel::setTouchFeedback,
                )
            }

            Section(stringResource(R.string.setting_app_icon)) {
                AppIconRow(settings.appIcon, viewModel::setAppIcon)
            }

            Section(stringResource(R.string.section_typography)) {
                DropdownSetting(
                    label = stringResource(R.string.setting_font),
                    options = GalleryFont.entries,
                    selected = settings.font,
                    onSelect = viewModel::setFont,
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { font -> font.labelRes?.let { stringResource(it) } ?: font.label }
                DropdownSetting(
                    label = stringResource(R.string.setting_language),
                    options = Language.entries,
                    selected = settings.language,
                    onSelect = { language ->
                        viewModel.setLanguage(language) { activity?.recreate() }
                    },
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { if (it == Language.System) stringResource(R.string.follow_system) else it.label }
                DropdownSetting(
                    label = stringResource(R.string.setting_date_format),
                    options = DateFormat.entries,
                    selected = settings.dateFormat,
                    onSelect = viewModel::setDateFormat,
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { if (it == DateFormat.Device) stringResource(R.string.date_format_device) else it.format(SAMPLE_DATE, Locale.ROOT) }
                PickerRow(stringResource(R.string.setting_interface_size)) {
                    SegmentedPicker(TextScale.entries, settings.textScale, viewModel::setTextScale) { it.label }
                }
            }

            Section(stringResource(R.string.section_sorting)) {
                DropdownSetting(
                    label = stringResource(R.string.setting_sort_all),
                    options = SortKey.entries,
                    selected = settings.sorting.key,
                    onSelect = { viewModel.setSorting(settings.sorting.copy(key = it)) },
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { stringResource(it.labelRes) }
                PickerRow(stringResource(R.string.setting_sort_direction)) {
                    SegmentedPicker(
                        options = listOf(false, true),
                        selected = settings.sorting.descending,
                        onSelect = { viewModel.setSorting(settings.sorting.copy(descending = it)) },
                    ) { stringResource(settings.sorting.key.directionRes(it)) }
                }
                DropdownSetting(
                    label = stringResource(R.string.setting_sort_folders),
                    options = FolderSortKey.entries,
                    selected = settings.folderSorting.key,
                    onSelect = { viewModel.setFolderSorting(settings.folderSorting.copy(key = it)) },
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { stringResource(it.labelRes) }
                settings.folderSorting.key.directions?.let { directions ->
                    PickerRow(stringResource(R.string.setting_folder_sort_direction)) {
                        SegmentedPicker(
                            options = listOf(false, true),
                            selected = settings.folderSorting.descending,
                            onSelect = { viewModel.setFolderSorting(settings.folderSorting.copy(descending = it)) },
                        ) { stringResource(directions.directionRes(it)) }
                    }
                }
            }

            Section(stringResource(R.string.section_grid)) {
                MenuStepper(
                    label = stringResource(R.string.setting_folder_columns),
                    value = settings.folderColumns,
                    range = FOLDER_COLUMN_RANGE,
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                    onChange = viewModel::setFolderColumns,
                )
                MenuStepper(
                    label = stringResource(R.string.setting_media_columns),
                    value = settings.mediaColumns,
                    range = MEDIA_COLUMN_RANGE,
                    modifier = Modifier.padding(horizontal = Spacing.screen),
                    onChange = viewModel::setMediaColumns,
                )
                PickerRow(stringResource(R.string.setting_group_media)) {
                    SegmentedPicker(Grouping.entries, settings.grouping, viewModel::setGrouping) { stringResource(it.labelRes) }
                }
                PickerRow(stringResource(R.string.setting_scroll_direction)) {
                    SegmentedPicker(
                        ScrollDirection.entries,
                        settings.scrollDirection,
                        viewModel::setScrollDirection,
                    ) { stringResource(it.labelRes) }
                }
                ToggleRow(
                    stringResource(R.string.setting_overlay_ui),
                    stringResource(R.string.setting_overlay_ui_hint),
                    settings.overlayUi,
                    viewModel::setOverlayUi,
                )
                ToggleRow(
                    stringResource(R.string.setting_fast_scroll),
                    stringResource(R.string.setting_fast_scroll_hint),
                    settings.fastScroll,
                    viewModel::setFastScroll,
                )
            }

            Section(stringResource(R.string.section_folders)) {
                FolderPreview(settings, folders.take(6))
                SliderRow(
                    stringResource(R.string.setting_viewer_scrim),
                    stringResource(R.string.setting_viewer_scrim_hint),
                    (settings.viewerScrim * 100).roundToInt(),
                ) { viewModel.setViewerScrim(it / 100f) }
                ToggleRow(
                    stringResource(R.string.setting_show_details),
                    stringResource(R.string.setting_show_details_hint),
                    settings.showFolderNames,
                    viewModel::setShowFolderNames,
                )
                ToggleRow(
                    stringResource(R.string.setting_folder_size),
                    stringResource(R.string.setting_folder_size_hint),
                    settings.showFolderDetails,
                    viewModel::setShowFolderDetails,
                )
                DropdownSetting(
                    label = stringResource(R.string.setting_details_position),
                    options = DetailsPlacement.entries,
                    selected = settings.detailsPlacement,
                    onSelect = viewModel::setDetailsPlacement,
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = 6.dp),
                ) { stringResource(it.labelRes) }
                LinkRow(
                    stringResource(R.string.setting_start_folder),
                    startFolderLabel(settings.startFolder, folders),
                    onClick = { pickStartFolder = true },
                )
                ToggleRow(
                    stringResource(R.string.setting_show_recent),
                    stringResource(R.string.setting_show_recent_hint),
                    settings.showRecent,
                    viewModel::setShowRecent,
                )
                LinkRow(
                    stringResource(R.string.setting_ignored),
                    stringResource(R.string.setting_ignored_hint),
                    onOpenIgnored,
                )
            }

            Section(stringResource(R.string.section_thumbnails)) {
                PickerRow(stringResource(R.string.setting_preview_spacing)) {
                    SegmentedPicker(
                        ThumbnailSpacing.entries,
                        settings.thumbnailSpacing,
                        viewModel::setThumbnailSpacing,
                    ) { stringResource(it.labelRes) }
                }
                ToggleRow(
                    stringResource(R.string.setting_crop),
                    stringResource(R.string.setting_crop_hint),
                    settings.cropThumbnails,
                    viewModel::setCropThumbnails,
                )
                ToggleRow(
                    stringResource(R.string.setting_video_duration),
                    stringResource(R.string.setting_video_duration_hint),
                    settings.showVideoDuration,
                    viewModel::setShowVideoDuration,
                )
            }

            Section(stringResource(R.string.section_video)) {
                ToggleRow(
                    stringResource(R.string.setting_autoplay),
                    stringResource(R.string.setting_autoplay_hint),
                    settings.autoplayNextVideo,
                    viewModel::setAutoplayNextVideo,
                )
                ToggleRow(
                    stringResource(R.string.setting_start_muted),
                    stringResource(R.string.setting_start_muted_hint),
                    settings.startVideosMuted,
                    viewModel::setStartVideosMuted,
                )
                ToggleRow(
                    stringResource(R.string.setting_background_playback),
                    stringResource(R.string.setting_background_playback_hint),
                    settings.backgroundPlayback,
                    viewModel::setBackgroundPlayback,
                )
                PickerRow(stringResource(R.string.setting_hold_speed)) {
                    SegmentedPicker(
                        HoldSpeed.entries,
                        settings.holdSpeed,
                        viewModel::setHoldSpeed,
                    ) { if (it == HoldSpeed.Off) stringResource(R.string.hold_speed_off) else it.speed.speedLabel() }
                }
            }

            Section(stringResource(R.string.section_advanced)) {
                LinkRow(
                    stringResource(R.string.section_actions),
                    stringResource(R.string.setting_actions_hint),
                    onOpenActionBars,
                )
                SkipMediaPromptsRow()
                ToggleRow(
                    stringResource(R.string.setting_panorama_all),
                    stringResource(R.string.setting_panorama_all_hint),
                    settings.panoramaForAll,
                    viewModel::setPanoramaForAll,
                )
                ToggleRow(
                    stringResource(R.string.setting_sharp_pixels),
                    stringResource(R.string.setting_sharp_pixels_hint),
                    settings.sharpPixels,
                    viewModel::setSharpPixels,
                )
            }

            Section(stringResource(R.string.section_backup)) {
                LinkRow(
                    stringResource(R.string.setting_export),
                    stringResource(R.string.setting_export_hint),
                    { exportLauncher.launch(backupFileName()) },
                )
                LinkRow(
                    stringResource(R.string.setting_import),
                    stringResource(R.string.setting_import_hint),
                    { confirmImport = true },
                )
            }

            Section(stringResource(R.string.section_support)) {
                LinkRow(
                    stringResource(R.string.setting_contact),
                    stringResource(R.string.setting_contact_hint),
                    { uriHandler.openUri(CONTACT_URL) },
                )
                LinkRow(
                    stringResource(R.string.setting_about),
                    stringResource(R.string.setting_about_hint),
                    onOpenAbout,
                )
            }
        }
    }

    if (confirmImport) {
        ConfirmDialog(
            title = stringResource(R.string.setting_import),
            message = stringResource(R.string.backup_import_confirm),
            confirmLabel = stringResource(R.string.backup_import_action),
            onConfirm = {
                confirmImport = false
                importLauncher.launch(BACKUP_OPEN_TYPES)
            },
            onDismiss = { confirmImport = false },
        )
    }

    if (pickStartFolder) {
        StartFolderSheet(
            folders = folders,
            onSelect = {
                viewModel.setStartFolder(it)
                pickStartFolder = false
            },
            onDismiss = { pickStartFolder = false },
        )
    }
}

@Composable
private fun startFolderLabel(bucketId: Long?, folders: List<Folder>): String = when (bucketId) {
    null -> stringResource(R.string.start_folder_all)
    RECENT_BUCKET_ID -> stringResource(R.string.folder_recent)
    else -> folders.firstOrNull { it.bucketId == bucketId }?.name ?: stringResource(R.string.start_folder_all)
}

@Composable
private fun StartFolderSheet(folders: List<Folder>, onSelect: (Long?) -> Unit, onDismiss: () -> Unit) {
    GallerySheet(stringResource(R.string.setting_start_folder), onDismiss) {
        LazyColumn {
            item { SheetRow(stringResource(R.string.start_folder_all), onClick = { onSelect(null) }) }
            item { SheetRow(stringResource(R.string.folder_recent), onClick = { onSelect(RECENT_BUCKET_ID) }) }
            items(folders, key = { it.bucketId }) { folder ->
                SheetRow(folder.name, onClick = { onSelect(folder.bucketId) }, trailing = formatCount(folder.itemCount))
            }
        }
    }
}

@Composable
private fun LinkRow(label: String, hint: String, onClick: () -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.screen, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = GalleryTheme.type.body, color = colors.text)
            Text(hint, style = GalleryTheme.type.meta, color = colors.textFaint)
        }
        Icon(
            GalleryIcons.Chevron,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.iconSize(16.dp).rotate(-90f),
        )
    }
}

@Composable
private fun AccentRow(argb: Int, custom: Boolean, onSelect: (Int) -> Unit, onToggleCustom: () -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.setting_accent), style = GalleryTheme.type.body, color = colors.text, modifier = Modifier.weight(1f))
        Accent.entries.forEach { preset ->
            val selected = preset.color.toArgb() == argb
            Box(
                modifier = Modifier
                    .size(if (selected) 26.dp else 22.dp)
                    .clip(CircleShape)
                    .background(preset.color)
                    .clickable { onSelect(preset.color.toArgb()) }
            )
        }
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (custom) Color(argb) else colors.surfaceAlt)
                .clickable(onClick = onToggleCustom),
            contentAlignment = Alignment.Center,
        ) {
            Text("+", style = GalleryTheme.type.label, color = if (custom) colors.onAccent else colors.textMuted)
        }
    }
}

@Composable
private fun AppIconRow(selected: AppIcon, onSelect: (AppIcon) -> Unit) {
    val colors = GalleryTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AppIconPreview(selected)
            Column(Modifier.weight(1f)) {
                Text(stringResource(selected.labelRes), style = GalleryTheme.type.body, color = colors.text)
                Text(
                    stringResource(R.string.setting_app_icon_hint),
                    style = GalleryTheme.type.meta,
                    color = colors.textFaint,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon.entries.forEach { icon ->
                val chosen = icon == selected
                Box(
                    modifier = Modifier
                        .size(if (chosen) 26.dp else 22.dp)
                        .clip(CircleShape)
                        .background(icon.background)
                        .border(1.dp, colors.hairline, CircleShape)
                        .clickable { onSelect(icon) }
                )
            }
        }
    }
}

@Composable
private fun AppIconPreview(icon: AppIcon) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(icon.background)
            .border(1.dp, GalleryTheme.colors.hairline, RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(78.dp).aspectRatio(1f),
        )
    }
}

@Composable
private fun FolderPreview(settings: GallerySettings, folders: List<Folder>) {
    val colors = GalleryTheme.colors
    val below = settings.detailsPlacement == DetailsPlacement.Below
    val captioned = settings.showFolderNames || settings.showFolderDetails

    Column(
        modifier = Modifier
            .padding(horizontal = Spacing.screen, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(6.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.preview_label),
                style = GalleryTheme.type.section,
                color = colors.textFaint,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(
                    R.string.preview_summary,
                    settings.folderColumns,
                    stringResource(settings.thumbnailSpacing.labelRes).lowercase(),
                ),
                style = GalleryTheme.type.meta,
                color = colors.textFaint,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(settings.thumbnailSpacing.gap)) {
            repeat(settings.folderColumns) { index ->
                PreviewTile(
                    folder = folders.getOrNull(index % folders.size.coerceAtLeast(1)),
                    settings = settings,
                    below = below,
                    captioned = captioned,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun PreviewTile(
    folder: Folder?,
    settings: GallerySettings,
    below: Boolean,
    captioned: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = GalleryTheme.colors
    val shape = RoundedCornerShape(settings.corners.radius)
    val name = folder?.name ?: stringResource(R.string.preview_folder)
    val detail = folder?.let { "${formatCount(it.itemCount)} · ${formatSize(it.size)}" } ?: "0 · 0 B"

    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box {
            if (folder != null) {
                MediaThumbnail(
                    model = folder.coverUri,
                    crop = settings.cropThumbnails,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(colors.surfaceAlt))
            }
            if (captioned && !below) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .clip(shape)
                        .background(captionShade(settings.viewerScrim))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                ) {
                    PreviewCaption(name, detail, settings, Color(0xFFEDEDEF), Color(0xB3EDEDEF))
                }
            }
        }
        if (captioned && below) {
            PreviewCaption(name, detail, settings, colors.text, colors.textMuted)
        }
    }
}

@Composable
private fun PreviewCaption(
    name: String,
    detail: String,
    settings: GallerySettings,
    primary: Color,
    secondary: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        if (settings.showFolderNames) {
            Text(
                name,
                style = GalleryTheme.type.meta,
                color = primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (settings.showFolderDetails) {
            Text(
                detail,
                style = GalleryTheme.type.meta,
                color = secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SliderRow(label: String, hint: String, percent: Int, onChange: (Int) -> Unit) {
    val colors = GalleryTheme.colors
    Column(Modifier.fillMaxWidth().padding(start = Spacing.screen, end = Spacing.screen, top = 9.dp)) {
        Text(label, style = GalleryTheme.type.body, color = colors.text)
        Text(hint, style = GalleryTheme.type.meta, color = colors.textFaint)
        ValueSlider(
            label = label,
            value = percent,
            range = 0..100,
            onChange = onChange,
            onStart = {},
            onEnd = {},
            labelWidth = 0.dp,
        )
    }
}
