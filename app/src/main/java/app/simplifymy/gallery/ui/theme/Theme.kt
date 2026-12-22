package app.simplifymy.gallery.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

@Composable
fun ThemeMode.isDark(): Boolean = isDark(isSystemInDarkTheme())

fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark, ThemeMode.Black -> true
}

private val LocalColors = staticCompositionLocalOf<GalleryColors> { error("No GalleryTheme") }
private val LocalType = staticCompositionLocalOf { galleryType(GalleryFont.SpaceGrotesk, TextScale.Default) }
private val LocalCorners = staticCompositionLocalOf { CornerStyle.Default }
private val LocalIconScale = staticCompositionLocalOf { TextScale.Default.iconFactor }
private val LocalDensityStyle = staticCompositionLocalOf { RowDensity.Comfortable }
private val LocalTouchFeedback = staticCompositionLocalOf { true }

object GalleryTheme {
    val colors: GalleryColors
        @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: GalleryType
        @Composable @ReadOnlyComposable get() = LocalType.current
    val corners: CornerStyle
        @Composable @ReadOnlyComposable get() = LocalCorners.current
    val iconScale: Float
        @Composable @ReadOnlyComposable get() = LocalIconScale.current
    val hitTarget: Dp
        @Composable @ReadOnlyComposable get() = Spacing.hitTarget * LocalIconScale.current
    val touchFeedback: Boolean
        @Composable @ReadOnlyComposable get() = LocalTouchFeedback.current
    val density: RowDensity
        @Composable @ReadOnlyComposable get() = LocalDensityStyle.current
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryTheme(
    mode: ThemeMode = ThemeMode.System,
    accent: Color = Accent.Indigo.color,
    contrast: Contrast = Contrast.Normal,
    corners: CornerStyle = CornerStyle.Default,
    touchFeedback: Boolean = true,
    density: RowDensity = RowDensity.Comfortable,
    font: GalleryFont = GalleryFont.SpaceGrotesk,
    textScale: TextScale = TextScale.Default,
    content: @Composable () -> Unit,
) {
    val dark = mode.isDark()
    val colors = remember(dark, mode, accent, contrast) {
        galleryColors(dark, mode == ThemeMode.Black, accent, contrast)
    }
    val type = remember(font, textScale) { galleryType(font, textScale) }

    CompositionLocalProvider(
        LocalColors provides colors,
        LocalType provides type,
        LocalCorners provides corners,
        LocalIconScale provides textScale.iconFactor,
        LocalTouchFeedback provides touchFeedback,
        LocalDensityStyle provides density,
        LocalRippleConfiguration provides remember(colors, touchFeedback) {
            RippleConfiguration(colors.text, if (touchFeedback) PressGlow else NoGlow)
        },
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterial(dark),
            typography = type.toMaterial(),
            content = content,
        )
    }
}

private val PressGlow = RippleAlpha(
    pressedAlpha = 0.16f,
    focusedAlpha = 0.12f,
    draggedAlpha = 0.12f,
    hoveredAlpha = 0.08f,
)

private val NoGlow = RippleAlpha(0f, 0f, 0f, 0f)

private fun GalleryColors.toMaterial(dark: Boolean) = (if (dark) darkColorScheme() else lightColorScheme()).copy(
    primary = accent,
    onPrimary = onAccent,
    background = background,
    onBackground = text,
    surface = surface,
    onSurface = text,
    surfaceVariant = surfaceAlt,
    onSurfaceVariant = textMuted,
    outline = hairline,
    outlineVariant = hairline,
)

private fun GalleryType.toMaterial() = Typography(
    titleLarge = title,
    titleMedium = title,
    bodyMedium = body,
    bodySmall = meta,
    labelMedium = label,
    labelSmall = section,
)
