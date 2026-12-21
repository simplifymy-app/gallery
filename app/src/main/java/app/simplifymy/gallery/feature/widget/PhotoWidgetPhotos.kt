package app.simplifymy.gallery.feature.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import app.simplifymy.gallery.core.data.MediaRepository
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.feature.permission.MediaAccess
import app.simplifymy.gallery.feature.permission.mediaAccess
import app.simplifymy.gallery.ui.toZoned
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.random.Random

data class WidgetPhoto(val medium: Medium, val folder: String, val date: String, val bitmap: Bitmap)

sealed interface PhotoWidgetState {
    data object NoAccess : PhotoWidgetState
    data object Empty : PhotoWidgetState
    data class Photos(val photos: List<WidgetPhoto>) : PhotoWidgetState
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PhotoWidgetEntryPoint {
    fun media(): MediaRepository
    fun settings(): SettingsRepository
}

fun Context.photoWidgetEntryPoint(): PhotoWidgetEntryPoint =
    EntryPointAccessors.fromApplication(this, PhotoWidgetEntryPoint::class.java)

suspend fun loadPhotos(context: Context, config: PhotoWidgetConfig, turn: Int, size: Size): PhotoWidgetState =
    withContext(Dispatchers.IO) {
        if (context.mediaAccess() == MediaAccess.Denied) return@withContext PhotoWidgetState.NoAccess
        val repository = context.photoWidgetEntryPoint().media()
        val dateFormat = context.photoWidgetEntryPoint().settings().settings.first().dateFormat
        val favorites = repository.favorites()
        val chosen = choosePhotos(
            favorites = if (config.favorites) favorites else emptyList(),
            folders = repository.mediaForFolders(config.folders.toList()),
            favoriteIds = favorites.map(Medium::id).toSet(),
            config = config,
            turn = turn,
            today = LocalDate.now(),
        )
        val names = repository.folders(MediaFilter.All).first().associate { it.bucketId to it.name }
        val photos = chosen.mapNotNull { medium ->
            thumbnail(context, medium, size)?.let { bitmap ->
                val date = dateFormat.format(medium.dateTaken.toZoned(), Locale.getDefault(), FormatStyle.MEDIUM)
                WidgetPhoto(medium, names[medium.bucketId].orEmpty(), date, bitmap)
            }
        }
        if (photos.isEmpty()) PhotoWidgetState.Empty else PhotoWidgetState.Photos(photos)
    }

fun choosePhotos(
    favorites: List<Medium>,
    folders: List<Medium>,
    favoriteIds: Set<Long>,
    config: PhotoWidgetConfig,
    turn: Int,
    today: LocalDate,
): List<Medium> {
    val pool = (favorites + folders.map { it.copy(isFavorite = it.id in favoriteIds) })
        .distinctBy(Medium::id)
        .filter { !config.photosOnly || it.type != MediaType.Video }
        .filter { config.order != PhotoOrder.OnThisDay || it.takenOnThisDay(today) }
    if (pool.isEmpty()) return emptyList()
    val ordered = if (config.order == PhotoOrder.Recent) pool.sortedByDescending(Medium::dateTaken) else pool.shuffled(Random(turn))
    val mixed = if (config.boostFavorites) interleave(ordered.filter(Medium::isFavorite), ordered.filterNot(Medium::isFavorite)) else ordered
    val count = minOf(config.layout.count, mixed.size)
    return List(count) { mixed[(turn * count + it) % mixed.size] }
}

private fun interleave(favorites: List<Medium>, others: List<Medium>): List<Medium> =
    if (favorites.isEmpty() || others.isEmpty()) favorites + others
    else others.flatMapIndexed { index, other -> listOf(favorites[index % favorites.size], other) }

private fun Medium.takenOnThisDay(today: LocalDate): Boolean {
    val taken = Instant.ofEpochMilli(dateTaken).atZone(ZoneId.systemDefault()).toLocalDate()
    return taken.year < today.year && taken.monthValue == today.monthValue && taken.dayOfMonth == today.dayOfMonth
}

private fun thumbnail(context: Context, medium: Medium, size: Size): Bitmap? = try {
    context.contentResolver.loadThumbnail(medium.uri, size, null)
} catch (_: IOException) {
    null
}
