package app.simplifymy.gallery.feature.settings

import app.simplifymy.gallery.core.model.PhotoPaging
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.simplifymy.gallery.ui.theme.Accent
import app.simplifymy.gallery.ui.component.AccentPicker
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.FolderLayout
import app.simplifymy.gallery.core.model.FolderSortKey
import app.simplifymy.gallery.core.model.Grouping
import app.simplifymy.gallery.core.model.HoldSpeed
import app.simplifymy.gallery.core.model.MEDIA_COLUMN_RANGE
import app.simplifymy.gallery.core.model.ScrollDirection
import app.simplifymy.gallery.core.model.SortKey
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.feature.editor.ValueSlider
import app.simplifymy.gallery.feature.viewer.speedLabel
import app.simplifymy.gallery.ui.component.DropdownField
import app.simplifymy.gallery.ui.component.DropdownSetting
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.LinkRow
import app.simplifymy.gallery.ui.component.PickerRow
import app.simplifymy.gallery.ui.component.ScreenHeader
import app.simplifymy.gallery.ui.component.Section
import app.simplifymy.gallery.ui.component.SegmentedPicker
import app.simplifymy.gallery.ui.component.ToggleRow
import app.simplifymy.gallery.ui.component.coverRatio
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.component.settingHint
import app.simplifymy.gallery.ui.component.settingLabel
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.formatSize
import app.simplifymy.gallery.ui.theme.AppIcon
import app.simplifymy.gallery.ui.theme.Contrast
import app.simplifymy.gallery.ui.theme.CornerStyle
import app.simplifymy.gallery.ui.theme.DetailsPlacement
import app.simplifymy.gallery.ui.theme.GalleryFont
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.RowDensity
import app.simplifymy.gallery.ui.theme.Spacing
import app.simplifymy.gallery.ui.theme.TextScale
import app.simplifymy.gallery.ui.theme.ThemeMode
import app.simplifymy.gallery.ui.theme.ThumbnailSpacing
import app.simplifymy.gallery.ui.theme.captionShade
import kotlin.math.roundToInt

private val CHROME = Color(0xFFEDEDEF)
private val PreviewShape = RoundedCornerShape(6.dp)

@Composable
private fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    pinned: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = GalleryTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        ScreenHeader(title, onBack)
        if (pinned != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .bottomHairline(colors.hairline)
                    .padding(start = Spacing.screen, end = Spacing.screen, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = pinned,
            )
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp), content = content)
    }
}

private fun Modifier.bottomHairline(color: Color) = drawWithContent {
    drawContent()
    drawRect(color, topLeft = Offset(0f, size.height - 1.dp.toPx()), size = Size(size.width, 1.dp.toPx()))
}

@Composable
fun AppearanceScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val presetAccent = Accent.entries.any { it.color.toArgb() == settings.accentArgb }
    var picking by rememberSaveable { mutableStateOf(false) }

    SettingsPageScaffold(
        title = stringResource(R.string.settings_appearance),
        onBack = onBack,
    ) {
        Section(stringResource(R.string.section_theme)) {
            DropdownSetting(
                label = stringResource(R.string.setting_mode),
                options = ThemeMode.entries,
                selected = settings.themeMode,
                onSelect = viewModel::setThemeMode,
            ) { stringResource(it.labelRes) }
            AccentRow(
                argb = settings.accentArgb,
                custom = !presetAccent,
                onSelect = {
                    picking = false
                    viewModel.setAccent(it)
                },
                onToggleCustom = { picking = !picking },
            )
            if (picking) {
                AccentPicker(
                    settings.accentArgb,
                    viewModel::setAccent,
                    Modifier.padding(start = Spacing.screen, end = Spacing.screen, bottom = 8.dp),
                )
            }
            PickerRow(stringResource(R.string.setting_contrast)) {
                SegmentedPicker(Contrast.entries, settings.contrast, viewModel::setContrast) { stringResource(it.labelRes) }
            }
            PickerRow(stringResource(R.string.setting_corner_radius)) {
                SegmentedPicker(CornerStyle.entries, settings.corners, viewModel::setCorners) { it.label }
            }
            PickerRow(stringResource(R.string.setting_density)) {
                SegmentedPicker(RowDensity.entries, settings.density, viewModel::setDensity) { stringResource(it.labelRes) }
            }
            ToggleRow(stringResource(R.string.setting_touch_feedback), null, settings.touchFeedback, viewModel::setTouchFeedback)
        }
        Section(stringResource(R.string.setting_app_icon)) {
            AppIconRow(settings.appIcon, viewModel::setAppIcon)
        }
        Section(stringResource(R.string.section_text)) {
            DropdownSetting(
                label = stringResource(R.string.setting_font),
                options = GalleryFont.entries,
                selected = settings.font,
                onSelect = viewModel::setFont,
            ) { font -> font.labelRes?.let { stringResource(it) } ?: font.label }
            PickerRow(stringResource(R.string.setting_interface_size)) {
                SegmentedPicker(TextScale.entries, settings.textScale, viewModel::setTextScale) { it.label }
            }
        }
    }
}

@Composable
private fun AccentRow(argb: Int, custom: Boolean, onSelect: (Int) -> Unit, onToggleCustom: () -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = GalleryTheme.density.rowHeight).padding(start = Spacing.screen, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.setting_accent), style = settingLabel, color = colors.text, modifier = Modifier.weight(1f))
        Accent.entries.forEach { accent ->
            AccentDot(accent.color, selected = accent.color.toArgb() == argb, label = accent.name) { onSelect(accent.color.toArgb()) }
        }
        AccentDot(
            color = if (custom) Color(argb) else colors.surfaceAlt,
            selected = custom,
            label = stringResource(R.string.setting_custom_accent),
            plus = !custom,
            onClick = onToggleCustom,
        )
    }
}

@Composable
private fun AccentDot(color: Color, selected: Boolean, label: String, plus: Boolean = false, onClick: () -> Unit) {
    val colors = GalleryTheme.colors
    Box(
        Modifier
            .size(width = 36.dp, height = Spacing.hitTarget)
            .clip(RoundedCornerShape(4.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(36.dp)) {
            val radius = 12.dp.toPx()
            drawCircle(color, radius = radius)
            drawCircle(colors.text.copy(alpha = 0.22f), radius = radius, style = Stroke(width = 1.dp.toPx()))
            if (selected) drawCircle(colors.text, radius = radius + 4.dp.toPx(), style = Stroke(width = 2.dp.toPx()))
        }
        if (plus) Icon(GalleryIcons.Add, contentDescription = null, tint = colors.textMuted, modifier = Modifier.iconSize(14.dp))
    }
}

@Composable
private fun AppIconRow(selected: AppIcon, onSelect: (AppIcon) -> Unit) {
    val colors = GalleryTheme.colors
    val shape = RoundedCornerShape(15.dp)
    SettingRowLeading(
        label = stringResource(selected.labelRes),
        hint = stringResource(R.string.setting_app_icon_hint),
    ) {
        Box(
            Modifier.size(52.dp).clip(shape).background(selected.background).border(1.dp, colors.hairline, shape),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.requiredSize(78.dp),
            )
        }
    }
    Row(Modifier.padding(horizontal = 14.dp)) {
        AppIcon.entries.forEach { icon ->
            AccentDot(icon.background, selected = icon == selected, label = stringResource(icon.labelRes)) { onSelect(icon) }
        }
    }
}

@Composable
private fun SettingRowLeading(label: String, hint: String, leading: @Composable () -> Unit) {
    val colors = GalleryTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(label, style = settingLabel, color = colors.text)
            Text(hint, style = settingHint, color = colors.textMuted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
fun LibrarySettingsScreen(onBack: () -> Unit, onOpenIgnored: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val ignored by viewModel.ignoredCount.collectAsStateWithLifecycle()
    var photos by rememberSaveable { mutableStateOf(false) }
    var pickStartFolder by remember { mutableStateOf(false) }
    val captioned = settings.showFolderNames || settings.showFolderDetails
    val overlaid = settings.detailsPlacement == DetailsPlacement.Overlay

    val listed = settings.folderLayout == FolderLayout.List

    val spacingAndCrop: @Composable (cropLabel: Int) -> Unit = { cropLabel ->
        PickerRow(stringResource(R.string.setting_spacing)) {
            SegmentedPicker(ThumbnailSpacing.entries, settings.thumbnailSpacing, viewModel::setThumbnailSpacing) { stringResource(it.labelRes) }
        }
        ToggleRow(
            stringResource(cropLabel),
            stringResource(R.string.setting_crop_hint),
            settings.cropThumbnails,
            viewModel::setCropThumbnails,
        )
    }

    SettingsPageScaffold(
        title = stringResource(R.string.settings_library),
        onBack = onBack,
        pinned = {
            SegmentedPicker(listOf(false, true), photos, { photos = it }, Modifier.fillMaxWidth(), fill = true) {
                stringResource(if (it) R.string.tab_photos else R.string.section_folders)
            }
            LibraryPreview(settings, photos)
        },
    ) {
        if (!photos) {
            Section(stringResource(R.string.widget_layout)) {
                PickerRow(stringResource(R.string.setting_folder_layout)) {
                    SegmentedPicker(FolderLayout.entries, settings.folderLayout, viewModel::setFolderLayout) { stringResource(it.labelRes) }
                }
                PickerRow(stringResource(R.string.setting_columns)) {
                    SegmentedPicker(settings.folderLayout.columnRange.toList(), settings.shownFolderColumns, viewModel::setFolderColumns)
                }
                if (!listed) spacingAndCrop(R.string.setting_crop_covers)
            }
            Section(stringResource(R.string.section_labels)) {
                if (!listed) {
                    ToggleRow(stringResource(R.string.setting_folder_names), null, settings.showFolderNames, viewModel::setShowFolderNames)
                }
                ToggleRow(stringResource(R.string.setting_size_count), null, settings.showFolderDetails, viewModel::setShowFolderDetails)
                if (captioned && !listed) {
                    PickerRow(stringResource(R.string.setting_position)) {
                        SegmentedPicker(DetailsPlacement.entries, settings.detailsPlacement, viewModel::setDetailsPlacement) {
                            stringResource(it.labelRes)
                        }
                    }
                }
                if (captioned && overlaid && !listed) {
                    ShadeSlider(stringResource(R.string.setting_shade_labels), null, settings.viewerScrim, viewModel::setViewerScrim)
                }
            }
            Section(stringResource(R.string.section_sorting)) {
                DropdownSetting(
                    label = stringResource(R.string.setting_sort_by),
                    options = FolderSortKey.entries,
                    selected = settings.folderSorting.key,
                    onSelect = { viewModel.setFolderSorting(settings.folderSorting.copy(key = it)) },
                ) { stringResource(it.labelRes) }
                settings.folderSorting.key.directions?.let { directions ->
                    PickerRow(stringResource(R.string.setting_order)) {
                        SegmentedPicker(
                            options = listOf(true, false),
                            selected = settings.folderSorting.descending,
                            onSelect = { viewModel.setFolderSorting(settings.folderSorting.copy(descending = it)) },
                        ) { stringResource(directions.directionRes(it)) }
                    }
                }
            }
            Section(stringResource(R.string.section_start)) {
                LinkRow(
                    stringResource(R.string.setting_start_folder),
                    onClick = { pickStartFolder = true },
                    value = startFolderLabel(settings.startFolder, folders),
                )
                ToggleRow(
                    stringResource(R.string.setting_show_recent),
                    stringResource(R.string.setting_show_recent_hint),
                    settings.showRecent,
                    viewModel::setShowRecent,
                )
                LinkRow(stringResource(R.string.setting_ignored), onClick = onOpenIgnored, value = formatCount(ignored))
            }
        } else {
            Section(stringResource(R.string.section_grid)) {
                DropdownSetting(
                    label = stringResource(R.string.setting_columns),
                    options = MEDIA_COLUMN_RANGE.toList(),
                    selected = settings.mediaColumns,
                    onSelect = viewModel::setMediaColumns,
                )
                spacingAndCrop(R.string.setting_crop)
                ToggleRow(stringResource(R.string.setting_video_duration), null, settings.showVideoDuration, viewModel::setShowVideoDuration)
            }
            Section(stringResource(R.string.section_sorting)) {
                PickerRow(stringResource(R.string.setting_group_by)) {
                    SegmentedPicker(Grouping.entries, settings.grouping, viewModel::setGrouping) { stringResource(it.labelRes) }
                }
                DropdownSetting(
                    label = stringResource(R.string.setting_sort_by),
                    options = SortKey.entries,
                    selected = settings.sorting.key,
                    onSelect = { viewModel.setSorting(settings.sorting.copy(key = it)) },
                ) { stringResource(it.labelRes) }
                PickerRow(stringResource(R.string.setting_order)) {
                    SegmentedPicker(
                        options = listOf(true, false),
                        selected = settings.sorting.descending,
                        onSelect = { viewModel.setSorting(settings.sorting.copy(descending = it)) },
                    ) { stringResource(settings.sorting.key.directionRes(it)) }
                }
                PickerRow(stringResource(R.string.setting_scroll_direction)) {
                    SegmentedPicker(ScrollDirection.entries, settings.scrollDirection, viewModel::setScrollDirection) {
                        stringResource(it.labelRes)
                    }
                }
            }
            Section(stringResource(R.string.section_scrolling)) {
                ToggleRow(
                    stringResource(R.string.setting_fast_scroll),
                    stringResource(R.string.setting_fast_scroll_hint),
                    settings.fastScroll,
                    viewModel::setFastScroll,
                )
                ToggleRow(
                    stringResource(R.string.setting_overlay_ui),
                    stringResource(R.string.setting_overlay_ui_hint),
                    settings.overlayUi,
                    viewModel::setOverlayUi,
                )
            }
        }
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
private fun LibraryPreview(settings: GallerySettings, photos: Boolean) {
    val colors = GalleryTheme.colors
    val columns = if (photos) settings.mediaColumns else settings.folderColumns
    val captioned = !photos && (settings.showFolderNames || settings.showFolderDetails)
    val below = settings.detailsPlacement == DetailsPlacement.Below
    val gap = settings.thumbnailSpacing.gap
    val rows = if (photos && columns > 3) 2 else 1
    val listed = !photos && settings.folderLayout == FolderLayout.List
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PreviewShape)
            .background(colors.surface)
            .border(1.dp, colors.hairline, PreviewShape)
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
    ) {
        val tile: Dp = if (columns == 1) maxWidth / coverRatio(columns) else minOf((maxWidth - gap * (columns - 1)) / columns, 84.dp)
        Column {
            Row(Modifier.padding(bottom = 6.dp)) {
                Text(stringResource(R.string.preview_label), style = GalleryTheme.type.section, color = colors.textMuted, modifier = Modifier.weight(1f))
                Text(
                    if (photos) pluralStringResource(R.plurals.preview_columns, columns, columns) else folderLayoutLabel(settings),
                    style = GalleryTheme.type.meta,
                    color = colors.textMuted,
                )
            }
            if (listed) PreviewRows(settings)
            else Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                repeat(rows) { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(columns) { column ->
                            val index = row * columns + column
                            val sample = SAMPLE_FOLDERS[index % SAMPLE_FOLDERS.size]
                            Column(Modifier.weight(1f)) {
                                Box(Modifier.fillMaxWidth().height(tile), contentAlignment = Alignment.Center) {
                                    SamplePicture(
                                        index,
                                        Modifier
                                            .fillMaxWidth()
                                            .fillMaxHeight(if (settings.cropThumbnails) 1f else UNCROPPED[index % UNCROPPED.size])
                                            .clip(RoundedCornerShape(4.dp)),
                                    )
                                    if (captioned && !below) {
                                        Column(
                                            Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp))
                                                .background(captionShade(settings.viewerScrim))
                                                .padding(horizontal = 6.dp, vertical = 5.dp),
                                        ) { PreviewCaption(sample, settings, CHROME, Color(0xFFC9C9CE)) }
                                    }
                                }
                                if (captioned && below) {
                                    Column(Modifier.padding(top = 5.dp)) { PreviewCaption(sample, settings, colors.text, colors.textMuted) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun folderLayoutLabel(settings: GallerySettings): String =
    settings.shownFolderColumns.let { columns ->
        val count = pluralStringResource(R.plurals.preview_columns, columns, columns)
        if (settings.folderLayout == FolderLayout.List) "${stringResource(FolderLayout.List.labelRes)} · $count" else count
    }

@Composable
private fun PreviewRows(settings: GallerySettings) {
    val colors = GalleryTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SAMPLE_FOLDERS.take(2 * settings.folderListColumns).chunked(settings.folderListColumns).forEachIndexed { row, samples ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                samples.forEachIndexed { column, sample ->
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SamplePicture(
                            row * settings.folderListColumns + column,
                            Modifier.size(if (settings.folderListColumns < 3) 40.dp else 30.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Column { PreviewCaption(sample, settings.copy(showFolderNames = true), colors.text, colors.textMuted) }
                    }
                }
            }
        }
    }
}

private val UNCROPPED = listOf(1f, 0.72f, 0.86f)

private data class SampleFolder(val name: String, val count: Int, val bytes: Long)

private val SAMPLE_FOLDERS = listOf(
    SampleFolder("Camera", 908, 5_100_000_000),
    SampleFolder("Screenshots", 214, 310_000_000),
    SampleFolder("Download", 51, 204_000_000),
    SampleFolder("Pictures", 176, 1_200_000_000),
    SampleFolder("Movies", 22, 96_000_000),
    SampleFolder("Documents", 41, 118_000_000),
)

@Composable
private fun SamplePicture(index: Int, modifier: Modifier = Modifier) {
    val scene = SAMPLE_SCENES[index % SAMPLE_SCENES.size]
    Canvas(modifier) { scene() }
}

private fun DrawScope.sky(top: Long, bottom: Long) = drawRect(Brush.verticalGradient(listOf(Color(top), Color(bottom))))

private fun DrawScope.disc(color: Long, x: Float, y: Float, radius: Float) =
    drawCircle(Color(color), radius = size.minDimension * radius, center = Offset(size.width * x, size.height * y))

private fun DrawScope.ridge(color: Long, vararg points: Pair<Float, Float>) {
    val path = Path().apply {
        moveTo(0f, size.height)
        points.forEach { (x, y) -> lineTo(size.width * x, size.height * y) }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, Color(color))
}

private fun DrawScope.swell(color: Long, left: Float, crest: Float, right: Float) {
    val path = Path().apply {
        moveTo(0f, size.height * left)
        cubicTo(size.width * 0.3f, size.height * crest, size.width * 0.65f, size.height * (left + right - crest), size.width, size.height * right)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(path, Color(color))
}

private fun DrawScope.block(color: Long, left: Float, top: Float, right: Float, bottom: Float = 1f) = drawRect(
    Color(color),
    topLeft = Offset(size.width * left, size.height * top),
    size = Size(size.width * (right - left), size.height * (bottom - top)),
)

private fun DrawScope.pine(color: Long, x: Float, base: Float, height: Float) {
    val half = height * 0.32f * size.height / size.width
    ridgeAt(color, x - half, base, x, base - height, x + half, base)
}

private fun DrawScope.ridgeAt(color: Long, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
    val path = Path().apply {
        moveTo(size.width * x1, size.height * y1)
        lineTo(size.width * x2, size.height * y2)
        lineTo(size.width * x3, size.height * y3)
        close()
    }
    drawPath(path, Color(color))
}

private val SAMPLE_SCENES: List<DrawScope.() -> Unit> = listOf(
    {
        sky(0xFFF6D9B8, 0xFFD98E7A)
        disc(0xFFFFF1D6, 0.7f, 0.38f, 0.15f)
        swell(0xFFB0706F, 0.6f, 0.42f, 0.56f)
        swell(0xFF7A4E63, 0.66f, 0.78f, 0.72f)
        swell(0xFF45324F, 0.86f, 0.74f, 0.9f)
    },
    {
        sky(0xFF171C3F, 0xFF46558F)
        disc(0xFFF4F1DE, 0.76f, 0.24f, 0.09f)
        listOf(0.14f to 0.16f, 0.4f to 0.1f, 0.56f to 0.3f, 0.9f to 0.44f).forEach { (x, y) -> disc(0xFFDCE2FF, x, y, 0.014f) }
        ridge(0xFF5A68A6, 0f to 0.7f, 0.3f to 0.38f, 0.52f to 0.62f, 0.74f to 0.42f, 1f to 0.68f)
        ridgeAt(0xFFEEF1FF, 0.24f, 0.46f, 0.3f, 0.38f, 0.37f, 0.46f)
        ridge(0xFF272E5E, 0f to 0.86f, 0.22f to 0.66f, 0.46f to 0.84f, 0.7f to 0.6f, 1f to 0.8f)
        ridgeAt(0xFFEEF1FF, 0.63f, 0.68f, 0.7f, 0.6f, 0.78f, 0.67f)
    },
    {
        sky(0xFFFFE6B8, 0xFFFFAE8C)
        disc(0xFFFFF6DA, 0.34f, 0.58f, 0.17f)
        block(0xFF2C7CA3, 0f, 0.58f, 1f)
        block(0xFF21618B, 0f, 0.76f, 1f)
        block(0xFF8FC6DA, 0.2f, 0.64f, 0.46f, 0.66f)
        block(0xFF8FC6DA, 0.5f, 0.7f, 0.82f, 0.72f)
        ridgeAt(0xFFFFFFFF, 0.68f, 0.56f, 0.68f, 0.28f, 0.82f, 0.56f)
        ridgeAt(0xFFF2DCC4, 0.66f, 0.56f, 0.66f, 0.36f, 0.58f, 0.56f)
        ridgeAt(0xFF5B3A2E, 0.56f, 0.58f, 0.7f, 0.66f, 0.86f, 0.58f)
    },
    {
        sky(0xFFE2F2E6, 0xFFA7D4BD)
        disc(0xFFFFFDF0, 0.24f, 0.26f, 0.1f)
        listOf(0.08f, 0.26f, 0.44f, 0.62f, 0.8f, 0.96f).forEachIndexed { i, x -> pine(0xFF77B59A, x, 0.82f, if (i % 2 == 0) 0.42f else 0.34f) }
        listOf(0.16f, 0.36f, 0.56f, 0.74f, 0.9f).forEachIndexed { i, x -> pine(0xFF2F6E59, x, 0.94f, if (i % 2 == 0) 0.5f else 0.62f) }
        block(0xFF1D4A3D, 0f, 0.9f, 1f)
    },
    {
        sky(0xFFFCE9C8, 0xFFF2AE74)
        disc(0xFFFFF7E6, 0.68f, 0.34f, 0.2f)
        swell(0xFFE2A566, 0.7f, 0.5f, 0.66f)
        swell(0xFFC57A44, 0.8f, 0.92f, 0.74f)
        val stem = Color(0xFF3C7A57)
        val thick = size.minDimension * 0.09f
        val x = size.width * 0.3f
        drawLine(stem, Offset(x, size.height * 0.92f), Offset(x, size.height * 0.42f), thick, StrokeCap.Round)
        drawLine(stem, Offset(x - thick * 1.6f, size.height * 0.66f), Offset(x, size.height * 0.66f), thick * 0.8f, StrokeCap.Round)
        drawLine(stem, Offset(x - thick * 1.6f, size.height * 0.66f), Offset(x - thick * 1.6f, size.height * 0.52f), thick * 0.8f, StrokeCap.Round)
        drawLine(stem, Offset(x + thick * 1.6f, size.height * 0.58f), Offset(x, size.height * 0.58f), thick * 0.8f, StrokeCap.Round)
        drawLine(stem, Offset(x + thick * 1.6f, size.height * 0.58f), Offset(x + thick * 1.6f, size.height * 0.46f), thick * 0.8f, StrokeCap.Round)
    },
    {
        sky(0xFF2A2452, 0xFFE38080)
        disc(0xFFFFD9A8, 0.5f, 0.74f, 0.2f)
        listOf(
            Triple(0f, 0.52f, 0.16f), Triple(0.18f, 0.36f, 0.34f), Triple(0.36f, 0.6f, 0.5f),
            Triple(0.52f, 0.28f, 0.68f), Triple(0.7f, 0.5f, 0.86f), Triple(0.86f, 0.42f, 1f),
        ).forEach { (left, top, right) ->
            block(0xFF1C1936, left, top, right)
            val step = (right - left) / 3f
            listOf(top + 0.08f, top + 0.2f).forEach { row ->
                block(0xFFFFD98A, left + step * 0.5f, row, left + step * 0.95f, row + 0.05f)
                block(0xFFFFD98A, left + step * 1.9f, row + 0.06f, left + step * 2.35f, row + 0.11f)
            }
        }
    },
)

@Composable
private fun PreviewCaption(sample: SampleFolder, settings: GallerySettings, primary: Color, secondary: Color) {
    if (settings.showFolderNames) {
        Text(sample.name, style = GalleryTheme.type.label, color = primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (settings.showFolderDetails) {
        Text(
            "${formatCount(sample.count)} · ${formatSize(sample.bytes)}",
            style = GalleryTheme.type.meta,
            color = secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ShadeSlider(label: String, hint: String?, value: Float, onChange: (Float) -> Unit) {
    val colors = GalleryTheme.colors
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
        Text(label, style = settingLabel, color = colors.text, modifier = Modifier.padding(horizontal = Spacing.screen))
        if (hint != null) {
            Text(hint, style = settingHint, color = colors.textMuted, modifier = Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = 2.dp))
        }
        ValueSlider(
            label = label,
            value = (value * 100).roundToInt(),
            range = 0..100,
            onChange = { onChange(it / 100f) },
            onStart = {},
            onEnd = {},
            modifier = Modifier.padding(start = Spacing.screen - 12.dp, end = Spacing.screen),
            labelWidth = 0.dp,
        )
    }
}

@Composable
fun ViewerSettingsScreen(onBack: () -> Unit, onOpenActionBars: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    SettingsPageScaffold(
        title = stringResource(R.string.settings_viewer),
        onBack = onBack,
        pinned = { ViewerPreview(settings.viewerScrim) },
    ) {
        Section(stringResource(R.string.section_viewer)) {
            ShadeSlider(
                stringResource(R.string.setting_viewer_scrim),
                stringResource(R.string.setting_viewer_scrim_hint),
                settings.viewerScrim,
                viewModel::setViewerScrim,
            )
            PickerRow(stringResource(R.string.setting_paging), stringResource(R.string.setting_paging_hint)) {
                DropdownField(
                    options = PhotoPaging.entries,
                    selected = settings.photoPaging,
                    onSelect = viewModel::setPhotoPaging,
                    label = stringResource(R.string.setting_paging),
                    minWidth = 114.dp,
                ) { stringResource(it.labelRes) }
            }
            ToggleRow(stringResource(R.string.setting_bars_photos), null, settings.barsOnPhotos, viewModel::setBarsOnPhotos)
            ToggleRow(
                stringResource(R.string.setting_bars_videos),
                stringResource(R.string.setting_bars_hint),
                settings.barsOnVideos,
                viewModel::setBarsOnVideos,
            )
            LinkRow(stringResource(R.string.section_actions), onClick = onOpenActionBars, hint = stringResource(R.string.setting_actions_hint))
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
        Section(stringResource(R.string.section_video)) {
            ToggleRow(
                stringResource(R.string.setting_autoplay),
                stringResource(R.string.setting_autoplay_hint),
                settings.autoplayNextVideo,
                viewModel::setAutoplayNextVideo,
            )
            ToggleRow(
                stringResource(R.string.setting_center_play),
                stringResource(R.string.setting_center_play_hint),
                settings.centerPlayButton,
                viewModel::setCenterPlayButton,
            )
            ToggleRow(stringResource(R.string.setting_start_muted), null, settings.startVideosMuted, viewModel::setStartVideosMuted)
            ToggleRow(
                stringResource(R.string.setting_background_playback),
                stringResource(R.string.setting_background_playback_hint),
                settings.backgroundPlayback,
                viewModel::setBackgroundPlayback,
            )
            PickerRow(stringResource(R.string.setting_hold_speed), stringResource(R.string.setting_hold_speed_hint)) {
                SegmentedPicker(HoldSpeed.entries, settings.holdSpeed, viewModel::setHoldSpeed) {
                    if (it == HoldSpeed.Off) stringResource(R.string.hold_speed_off) else it.speed.speedLabel()
                }
            }
        }
    }
}

@Composable
private fun ViewerPreview(scrim: Float) {
    val shade = Color.Black.copy(alpha = scrim)
    Box(Modifier.fillMaxWidth().height(194.dp).clip(PreviewShape)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(SCENE_SKY))
            drawCircle(SCENE_SUN, radius = size.height * 0.13f, center = Offset(size.width * 0.72f, size.height * 0.42f))
            SCENE_HILLS.forEachIndexed { index, color ->
                val top = size.height * (0.5f + index * 0.14f)
                val swell = size.height * 0.16f
                val hill = Path().apply {
                    moveTo(0f, top + swell * (if (index % 2 == 0) 0.2f else 0.9f))
                    cubicTo(
                        size.width * 0.3f, top - swell * (if (index % 2 == 0) 1f else 0.1f),
                        size.width * 0.62f, top + swell * (if (index % 2 == 0) 1.1f else -0.6f),
                        size.width, top + swell * (if (index % 2 == 0) 0.1f else 0.7f),
                    )
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(hill, color)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp).background(shade).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(GalleryIcons.Back, contentDescription = null, tint = CHROME, modifier = Modifier.iconSize(18.dp))
            Text(
                SAMPLE_FILE,
                style = GalleryTheme.type.label.copy(fontWeight = FontWeight.SemiBold),
                color = CHROME,
                maxLines = 1,
            )
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(44.dp).background(shade)) {
            listOf(GalleryIcons.Share, GalleryIcons.Edit, GalleryIcons.SetAs, GalleryIcons.Trash).forEach { icon ->
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = CHROME, modifier = Modifier.iconSize(18.dp))
                }
            }
        }
    }
}

private const val SAMPLE_FILE = "IMG_0001.jpg"
private val SCENE_SKY = listOf(Color(0xFFF6D9B8), Color(0xFFF2B98F), Color(0xFFD98E7A))
private val SCENE_SUN = Color(0xFFFFF1D6)
private val SCENE_HILLS = listOf(Color(0xFFB0706F), Color(0xFF7A4E63), Color(0xFF45324F), Color(0xFF241D33))
