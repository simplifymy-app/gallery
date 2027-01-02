package app.simplifymy.gallery.navigation

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import app.simplifymy.gallery.R
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.simplifymy.gallery.feature.about.AboutScreen
import app.simplifymy.gallery.feature.editor.EditorScreen
import app.simplifymy.gallery.feature.editor.VideoEditorScreen
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.RECENT_BUCKET_ID
import app.simplifymy.gallery.feature.folders.FoldersScreen
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.feature.media.MediaScreen
import app.simplifymy.gallery.feature.media.PickRequest
import app.simplifymy.gallery.feature.search.SearchScreen
import app.simplifymy.gallery.feature.settings.ActionBarsScreen
import app.simplifymy.gallery.feature.settings.IgnoredFoldersScreen
import app.simplifymy.gallery.feature.settings.AppearanceScreen
import app.simplifymy.gallery.feature.settings.LibrarySettingsScreen
import app.simplifymy.gallery.feature.settings.SettingsPage
import app.simplifymy.gallery.feature.settings.SettingsScreen
import app.simplifymy.gallery.feature.settings.ViewerSettingsScreen
import app.simplifymy.gallery.feature.trash.TrashScreen
import app.simplifymy.gallery.feature.vault.VaultFolderScreen
import app.simplifymy.gallery.feature.vault.VaultGate
import app.simplifymy.gallery.feature.vault.VaultScreen
import app.simplifymy.gallery.feature.vault.VaultViewerScreen
import app.simplifymy.gallery.feature.viewer.ViewerScreen
import kotlinx.serialization.Serializable

private const val VIEWED_MEDIUM = "viewed_medium"

@Serializable
object Folders

@Serializable
object Settings

@Serializable
object AppearanceSettings

@Serializable
object LibrarySettings

@Serializable
object ViewerSettings

@Serializable
data class Search(val only: MediaFilter? = null)

@Serializable
object IgnoredFolders

@Serializable
object ActionBars

@Serializable
object Trash

@Serializable
object About

@Serializable
object PrivateFolders

@Serializable
data class PrivateFolder(val folderId: Long, val name: String)

@Serializable
data class PrivateViewer(val folderId: Long, val name: String, val mediumId: Long)

@Serializable
data class Media(val bucketId: Long, val title: String, val target: String? = null, val only: MediaFilter? = null)

@Serializable
data class Viewer(val bucketId: Long, val mediumId: Long)

@Serializable
data class Editor(val mediumId: Long)

@Serializable
data class VideoEditor(val mediumId: Long)

@Composable
fun GalleryNavHost(
    start: Any = Folders,
    openStartFolder: Boolean = false,
    onExit: () -> Unit = {},
    pick: PickRequest? = null,
    onPick: (List<Medium>) -> Unit = {},
) {
    val navController = rememberNavController()
    if (openStartFolder) OpenStartFolder(navController, pick?.filter)
    val openSettings = { navController.navigate(Settings) }
    val openSearch = { navController.navigate(Search(pick?.filter)) }
    val back: () -> Unit = { if (!navController.popBackStack()) onExit() }
    val leaveVault: () -> Unit = { navController.popBackStack<Folders>(inclusive = false) }
    val openEditor: (Medium) -> Unit = { navController.navigate(if (it.type == MediaType.Video) VideoEditor(it.id) else Editor(it.id)) }

    NavHost(
        navController = navController,
        startDestination = start,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
    ) {
        composable<Folders> {
            FoldersScreen(
                onOpenFolder = { navController.navigate(Media(it.bucketId, it.name, only = pick?.filter)) },
                onNewFolder = { name, path -> navController.navigate(Media(RECENT_BUCKET_ID, name, path)) },
                onOpenSearch = { openSearch() },
                onOpenSettings = { openSettings() },
                onOpenIgnored = { navController.navigate(IgnoredFolders) },
                onOpenTrash = { navController.navigate(Trash) },
                onOpenPrivate = { navController.navigate(PrivateFolders) },
            )
        }
        composable<PrivateFolders> {
            VaultGate(onCancel = navController::popBackStack) {
                VaultScreen(
                    onBack = navController::popBackStack,
                    onOpenFolder = { navController.navigate(PrivateFolder(it.id, it.name)) },
                )
            }
        }
        composable<PrivateFolder> { entry ->
            val route = entry.toRoute<PrivateFolder>()
            VaultGate(onCancel = leaveVault) {
                VaultFolderScreen(
                    onBack = navController::popBackStack,
                    onOpenMedium = { navController.navigate(PrivateViewer(route.folderId, route.name, it.id)) },
                )
            }
        }
        composable<PrivateViewer> {
            VaultGate(onCancel = leaveVault) {
                VaultViewerScreen(onBack = navController::popBackStack)
            }
        }
        composable<Media> { entry ->
            val viewed by entry.savedStateHandle.getStateFlow<Long?>(VIEWED_MEDIUM, null).collectAsStateWithLifecycle()
            MediaScreen(
                viewedId = viewed,
                onViewedShown = { entry.savedStateHandle[VIEWED_MEDIUM] = null },
                onBack = navController::popBackStack,
                onOpenMedium = { navController.navigate(Viewer(entry.toRoute<Media>().bucketId, it.id)) },
                onEdit = openEditor,
                onOpenSearch = { openSearch() },
                onOpenSettings = { openSettings() },
                onFolderRenamed = {
                    navController.navigate(Media(it.bucketId, it.name, only = pick?.filter)) {
                        popUpTo<Media> { inclusive = true }
                    }
                },
                pick = pick,
                onPick = onPick,
            )
        }
        composable<Viewer> {
            ViewerScreen(
                onBack = back,
                onEdit = openEditor,
                onViewed = { navController.previousBackStackEntry?.savedStateHandle?.set(VIEWED_MEDIUM, it) },
            )
        }
        composable<Editor> {
            EditorScreen(onBack = back)
        }
        composable<VideoEditor> {
            VideoEditorScreen(onBack = back)
        }
        composable<Search> {
            SearchScreen(
                onBack = navController::popBackStack,
                onOpenMedium = { if (pick != null) onPick(listOf(it)) else navController.navigate(Viewer(it.bucketId, it.id)) },
            )
        }
        composable<Settings> {
            SettingsScreen(
                onBack = navController::popBackStack,
                onOpenPage = { page ->
                    when (page) {
                        SettingsPage.Appearance -> navController.navigate(AppearanceSettings)
                        SettingsPage.Library -> navController.navigate(LibrarySettings)
                        SettingsPage.Viewer -> navController.navigate(ViewerSettings)
                    }
                },
                onOpenAbout = { navController.navigate(About) },
            )
        }
        composable<AppearanceSettings> {
            AppearanceScreen(onBack = navController::popBackStack)
        }
        composable<LibrarySettings> {
            LibrarySettingsScreen(
                onBack = navController::popBackStack,
                onOpenIgnored = { navController.navigate(IgnoredFolders) },
            )
        }
        composable<ViewerSettings> {
            ViewerSettingsScreen(
                onBack = navController::popBackStack,
                onOpenActionBars = { navController.navigate(ActionBars) },
            )
        }
        composable<About> {
            AboutScreen(onBack = navController::popBackStack)
        }
        composable<ActionBars> {
            ActionBarsScreen(onBack = navController::popBackStack)
        }
        composable<Trash> {
            TrashScreen(onBack = navController::popBackStack)
        }
        composable<IgnoredFolders> {
            IgnoredFoldersScreen(onBack = navController::popBackStack)
        }
    }
}

@Composable
private fun OpenStartFolder(navController: NavHostController, only: MediaFilter?, viewModel: StartFolderViewModel = hiltViewModel()) {
    var opened by rememberSaveable { mutableStateOf(false) }
    val recentTitle = stringResource(R.string.folder_recent)
    LaunchedEffect(Unit) {
        if (opened) return@LaunchedEffect
        opened = true
        viewModel.route(recentTitle)?.let { navController.navigate(it.copy(only = only)) }
    }
}
