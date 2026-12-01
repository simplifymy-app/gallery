package app.simplifymy.gallery.navigation

import androidx.lifecycle.ViewModel
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.RECENT_BUCKET_ID
import app.simplifymy.gallery.core.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import javax.inject.Inject

@HiltViewModel
class StartFolderViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val media: MediaRepository,
) : ViewModel() {

    suspend fun route(recentTitle: String): Media? {
        val bucketId = settings.settings.first().startFolder ?: return null
        if (bucketId == RECENT_BUCKET_ID) return Media(RECENT_BUCKET_ID, recentTitle)
        return media.folders(MediaFilter.All).first()
            .firstOrNull { it.bucketId == bucketId }
            ?.let { Media(it.bucketId, it.name) }
    }
}
