package app.simplifymy.gallery.feature.settings

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.DateFormat
import app.simplifymy.gallery.core.model.Folder
import app.simplifymy.gallery.core.model.RECENT_BUCKET_ID
import app.simplifymy.gallery.core.settings.Language
import app.simplifymy.gallery.core.settings.storedLanguage
import app.simplifymy.gallery.core.settings.withLanguage
import app.simplifymy.gallery.feature.permission.SkipMediaPromptsRow
import app.simplifymy.gallery.ui.component.ConfirmDialog
import app.simplifymy.gallery.ui.component.DropdownSetting
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.GallerySheet
import app.simplifymy.gallery.ui.component.LinkRow
import app.simplifymy.gallery.ui.component.ScreenHeader
import app.simplifymy.gallery.ui.component.Section
import app.simplifymy.gallery.ui.component.SheetRow
import app.simplifymy.gallery.ui.component.ToggleRow
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.component.settingLabel
import app.simplifymy.gallery.ui.formatCount
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing
import java.time.LocalDate
import java.util.Locale

private const val CONTACT_URL = "https://www.simplifymy.app/contact/"
private val SAMPLE_DATE = LocalDate.of(1981, 1, 31)
private const val BACKUP_MIME = "application/json"
private val BACKUP_OPEN_TYPES = arrayOf(BACKUP_MIME, "application/octet-stream", "text/plain")

private fun backupFileName() = "simplify-gallery-${LocalDate.now()}.json"

enum class SettingsPage(val titleRes: Int) {
    Appearance(R.string.settings_appearance),
    Library(R.string.settings_library),
    Viewer(R.string.settings_viewer),
}

private val SEARCH_INDEX: List<Pair<Int, SettingsPage?>> = listOf(
    R.string.setting_mode to SettingsPage.Appearance,
    R.string.setting_accent to SettingsPage.Appearance,
    R.string.setting_contrast to SettingsPage.Appearance,
    R.string.setting_corner_radius to SettingsPage.Appearance,
    R.string.setting_density to SettingsPage.Appearance,
    R.string.setting_app_icon to SettingsPage.Appearance,
    R.string.setting_font to SettingsPage.Appearance,
    R.string.setting_interface_size to SettingsPage.Appearance,
    R.string.setting_touch_feedback to SettingsPage.Appearance,
    R.string.setting_folder_layout to SettingsPage.Library,
    R.string.setting_folder_columns to SettingsPage.Library,
    R.string.setting_preview_spacing to SettingsPage.Library,
    R.string.setting_folder_names to SettingsPage.Library,
    R.string.setting_size_count to SettingsPage.Library,
    R.string.setting_details_position to SettingsPage.Library,
    R.string.setting_crop_covers to SettingsPage.Library,
    R.string.setting_crop to SettingsPage.Library,
    R.string.setting_sort_folders to SettingsPage.Library,
    R.string.setting_show_recent to SettingsPage.Library,
    R.string.setting_start_folder to SettingsPage.Library,
    R.string.setting_ignored to SettingsPage.Library,
    R.string.setting_media_columns to SettingsPage.Library,
    R.string.setting_group_media to SettingsPage.Library,
    R.string.setting_sort_all to SettingsPage.Library,
    R.string.setting_scroll_direction to SettingsPage.Library,
    R.string.setting_fast_scroll to SettingsPage.Library,
    R.string.setting_overlay_ui to SettingsPage.Library,
    R.string.setting_video_duration to SettingsPage.Library,
    R.string.section_actions to SettingsPage.Viewer,
    R.string.setting_viewer_scrim to SettingsPage.Viewer,
    R.string.setting_paging to SettingsPage.Viewer,
    R.string.setting_bars_photos to SettingsPage.Viewer,
    R.string.setting_bars_videos to SettingsPage.Viewer,
    R.string.setting_top_bar to SettingsPage.Viewer,
    R.string.setting_panorama_all to SettingsPage.Viewer,
    R.string.setting_sharp_pixels to SettingsPage.Viewer,
    R.string.setting_autoplay to SettingsPage.Viewer,
    R.string.setting_center_play to SettingsPage.Viewer,
    R.string.setting_start_muted to SettingsPage.Viewer,
    R.string.setting_background_playback to SettingsPage.Viewer,
    R.string.setting_hold_speed to SettingsPage.Viewer,
    R.string.setting_language to null,
    R.string.setting_date_format to null,
    R.string.setting_clean_shares to null,
    R.string.setting_skip_prompts to null,
    R.string.setting_export to null,
    R.string.setting_import to null,
    R.string.setting_contact to null,
    R.string.setting_about to null,
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val colors = GalleryTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var confirmImport by remember { mutableStateOf(false) }
    val activity = LocalActivity.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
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
        ScreenHeader(stringResource(R.string.settings_title), onBack)
        SearchField(query, stringResource(R.string.settings_search)) { query = it }

        val needle = query.trim()
        if (needle.isNotEmpty()) {
            val general = stringResource(R.string.section_general)
            val hits = SEARCH_INDEX
                .map { (label, page) -> Triple(stringResource(label), page?.let { stringResource(it.titleRes) } ?: general, page) }
                .filter { (label, group, _) -> "$label $group".contains(needle, ignoreCase = true) }
            Text(
                (if (hits.isEmpty()) stringResource(R.string.settings_no_matches)
                else pluralStringResource(R.plurals.settings_found, hits.size, hits.size)).uppercase(),
                style = GalleryTheme.type.section,
                color = colors.textMuted,
                modifier = Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = 8.dp, bottom = 6.dp),
            )
            LazyColumn {
                items(hits) { (label, group, page) ->
                    LinkRow(label, onClick = { if (page != null) onOpenPage(page) else query = "" }, hint = group)
                }
            }
            return@Column
        }

        Column(Modifier.verticalScroll(rememberScrollState())) {
            LinkRow(
                stringResource(R.string.settings_appearance),
                onClick = { onOpenPage(SettingsPage.Appearance) },
                hint = stringResource(R.string.appearance_summary, stringResource(settings.themeMode.labelRes), settings.corners.label),
                leading = GalleryIcons.Palette,
            )
            LinkRow(
                stringResource(R.string.settings_library),
                onClick = { onOpenPage(SettingsPage.Library) },
                hint = folderLayoutLabel(settings) +
                    ", " + stringResource(settings.sorting.directionLabelRes).lowercase(Locale.getDefault()),
                leading = GalleryIcons.Grid,
            )
            LinkRow(
                stringResource(R.string.settings_viewer),
                onClick = { onOpenPage(SettingsPage.Viewer) },
                hint = stringResource(R.string.viewer_summary),
                leading = GalleryIcons.Fit,
            )
            Section(stringResource(R.string.section_general)) {
                DropdownSetting(
                    label = stringResource(R.string.setting_language),
                    options = Language.entries,
                    selected = settings.language,
                    onSelect = { language -> viewModel.setLanguage(language) { activity?.recreate() } },
                ) { if (it == Language.System) stringResource(R.string.follow_system) else it.label }
                DropdownSetting(
                    label = stringResource(R.string.setting_date_format),
                    options = DateFormat.entries,
                    selected = settings.dateFormat,
                    onSelect = viewModel::setDateFormat,
                ) { if (it == DateFormat.Device) stringResource(R.string.date_format_device) else it.format(SAMPLE_DATE, Locale.ROOT) }
                ToggleRow(
                    stringResource(R.string.setting_clean_shares),
                    stringResource(R.string.setting_clean_shares_hint),
                    settings.cleanShares,
                    viewModel::setCleanShares,
                )
                SkipMediaPromptsRow()
            }
            Section(stringResource(R.string.section_backup)) {
                LinkRow(
                    stringResource(R.string.setting_export),
                    onClick = { exportLauncher.launch(backupFileName()) },
                    hint = stringResource(R.string.setting_export_hint),
                )
                LinkRow(
                    stringResource(R.string.setting_import),
                    onClick = { confirmImport = true },
                    hint = stringResource(R.string.setting_import_hint),
                )
            }
            Section(stringResource(R.string.section_support)) {
                LinkRow(stringResource(R.string.setting_contact), onClick = { uriHandler.openUri(CONTACT_URL) })
                LinkRow(stringResource(R.string.setting_about), onClick = onOpenAbout, value = version)
            }
            Spacer(Modifier.height(16.dp))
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
}

@Composable
private fun SearchField(query: String, placeholder: String, onChange: (String) -> Unit) {
    val colors = GalleryTheme.colors
    val shape = RoundedCornerShape(ControlRadius)
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = settingLabel.copy(color = colors.text),
        cursorBrush = SolidColor(colors.accent),
        modifier = Modifier
            .padding(start = Spacing.screen, end = Spacing.screen, top = 4.dp, bottom = 12.dp)
            .fillMaxWidth()
            .height(Spacing.hitTarget)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.hairline, shape)
            .semantics { contentDescription = placeholder },
        decorationBox = { field ->
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(GalleryIcons.Search, contentDescription = null, tint = colors.textMuted, modifier = Modifier.iconSize(20.dp))
                Box(Modifier.padding(start = 10.dp).weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(placeholder, style = settingLabel, color = colors.textMuted, maxLines = 1)
                    field()
                }
            }
        },
    )
}

@Composable
internal fun startFolderLabel(bucketId: Long?, folders: List<Folder>): String = when (bucketId) {
    null -> stringResource(R.string.start_folder_all)
    RECENT_BUCKET_ID -> stringResource(R.string.folder_recent)
    else -> folders.firstOrNull { it.bucketId == bucketId }?.name ?: stringResource(R.string.start_folder_all)
}

@Composable
internal fun StartFolderSheet(folders: List<Folder>, onSelect: (Long?) -> Unit, onDismiss: () -> Unit) {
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

