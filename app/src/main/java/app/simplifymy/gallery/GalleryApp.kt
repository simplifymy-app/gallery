package app.simplifymy.gallery

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.video.VideoFrameDecoder
import dagger.hilt.android.HiltAndroidApp
import app.simplifymy.gallery.core.media.Thumbnail
import app.simplifymy.gallery.core.media.ThumbnailFetcher
import app.simplifymy.gallery.core.media.ThumbnailKeyer
import app.simplifymy.gallery.core.settings.AppIconManager
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.vault.VaultLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class GalleryApp : Application(), SingletonImageLoader.Factory {

    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var appIcons: AppIconManager

    @Inject lateinit var vaultLock: VaultLock

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            appIcons.request(settings.settings.first().appIcon)
        }
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            vaultLock.cipher.drop(1).filter { it == null }.collect { forgetPrivatePictures() }
        }
    }

    private fun forgetPrivatePictures() {
        val cache = SingletonImageLoader.get(this).memoryCache ?: return
        cache.keys.filter { "$packageName.private" in it.key }.forEach(cache::remove)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(ThumbnailFetcher.Factory(context), Thumbnail::class)
                add(ThumbnailKeyer(), Thumbnail::class)
                add(AnimatedImageDecoder.Factory())
                add(SvgDecoder.Factory())
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
            .build()
}
