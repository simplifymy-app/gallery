package app.simplifymy.gallery.core.data

import android.app.WallpaperManager
import android.content.Context
import android.graphics.ImageDecoder
import androidx.annotation.StringRes
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.Medium
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class WallpaperTarget(@StringRes val labelRes: Int, val flags: Int) {
    Home(R.string.wallpaper_home, WallpaperManager.FLAG_SYSTEM),
    Lock(R.string.wallpaper_lock, WallpaperManager.FLAG_LOCK),
    Both(R.string.wallpaper_both, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
}

@Singleton
class WallpaperSetter @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager get() = WallpaperManager.getInstance(context)

    suspend fun set(medium: Medium, target: WallpaperTarget): Boolean = withContext(Dispatchers.IO) {
        val wallpapers = manager
        if (!wallpapers.isWallpaperSupported || !wallpapers.isSetWallpaperAllowed) return@withContext false
        val screen = context.resources.displayMetrics.let { max(it.widthPixels, it.heightPixels) }
        val longestNeeded = max(screen, max(wallpapers.desiredMinimumWidth, wallpapers.desiredMinimumHeight))
        runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, medium.uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val shorter = min(info.size.width, info.size.height)
                val scale = min(1f, longestNeeded.toFloat() / shorter)
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (info.size.width * scale).roundToInt(),
                        (info.size.height * scale).roundToInt(),
                    )
                }
            }
            try {
                wallpapers.setBitmap(bitmap, null, true, target.flags) != 0
            } finally {
                bitmap.recycle()
            }
        }.getOrDefault(false)
    }
}
