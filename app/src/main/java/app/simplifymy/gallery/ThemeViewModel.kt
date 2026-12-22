package app.simplifymy.gallery

import androidx.compose.ui.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import app.simplifymy.gallery.core.settings.GallerySettings
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.ui.LocalDateFormat
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.isDark
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ThemeViewModel @Inject constructor(settings: SettingsRepository) : ViewModel() {
    val settings: StateFlow<GallerySettings> =
        settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, GallerySettings())
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val viewModel: ThemeViewModel = hiltViewModel()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    GalleryTheme(
        mode = settings.themeMode,
        accent = Color(settings.accentArgb),
        contrast = settings.contrast,
        corners = settings.corners,
        touchFeedback = settings.touchFeedback,
        density = settings.density,
        font = settings.font,
        textScale = settings.textScale,
    ) {
        SystemBars(light = !settings.themeMode.isDark())
        CompositionLocalProvider(LocalDateFormat provides settings.dateFormat, content = content)
    }
}

@Composable
private fun SystemBars(light: Boolean) {
    val view = LocalView.current
    val window = (view.context as ComponentActivity).window
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
