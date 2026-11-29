package app.simplifymy.gallery.core.data

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private const val MIN_DURATION_MS = 60_000L
private const val EDGE_MS = 5_000L

@Singleton
class PlaybackPositions @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences("playback_positions", Context.MODE_PRIVATE)

    fun get(id: Long): Long = prefs.getLong(id.toString(), 0L)

    fun save(id: Long, position: Long, duration: Long) = prefs.edit {
        if (isResumable(position, duration)) putLong(id.toString(), position) else remove(id.toString())
    }
}

fun isResumable(position: Long, duration: Long) =
    duration >= MIN_DURATION_MS && position in EDGE_MS..duration - EDGE_MS
