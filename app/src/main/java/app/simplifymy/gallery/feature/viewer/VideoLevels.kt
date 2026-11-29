package app.simplifymy.gallery.feature.viewer

import android.app.Activity
import android.content.ContentResolver
import android.media.AudioManager
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.simplifymy.gallery.R
import kotlin.math.roundToInt

private const val MIN_BRIGHTNESS = 0.01f
private const val SYSTEM_BRIGHTNESS_MAX = 255f

enum class Level(@StringRes val labelRes: Int) {
    Brightness(R.string.level_brightness),
    Volume(R.string.level_volume),
}

class Levels(private val window: Window?, private val audio: AudioManager, private val resolver: ContentResolver) {

    private val maxVolume get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    fun get(level: Level): Float = when (level) {
        Level.Brightness -> window?.attributes?.screenBrightness?.takeIf { it >= 0f }
            ?: (Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128) / SYSTEM_BRIGHTNESS_MAX)
        Level.Volume -> audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
    }

    fun set(level: Level, value: Float) = when (level) {
        Level.Brightness -> setBrightness(value.coerceAtLeast(MIN_BRIGHTNESS))
        Level.Volume -> audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVolume).roundToInt(), 0)
    }

    fun resetBrightness() = setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)

    private fun setBrightness(value: Float) {
        window?.let { it.attributes = it.attributes.apply { screenBrightness = value } }
    }
}

@Composable
fun rememberLevels(): Levels {
    val context = LocalContext.current
    val levels = remember {
        Levels((context as? Activity)?.window, context.getSystemService(AudioManager::class.java), context.contentResolver)
    }
    DisposableEffect(levels) { onDispose { levels.resetBrightness() } }
    return levels
}
