package app.simplifymy.gallery.feature.widget

import androidx.annotation.StringRes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.settings.enum
import java.time.Duration

enum class PhotoOrder(@StringRes val labelRes: Int) {
    Random(R.string.widget_order_random),
    Recent(R.string.widget_order_recent),
    OnThisDay(R.string.widget_order_on_this_day),
}

enum class PhotoLayout(@StringRes val labelRes: Int, val count: Int) {
    Single(R.string.widget_layout_single, 1),
    Mosaic(R.string.widget_layout_mosaic, 3),
    Strip(R.string.widget_layout_strip, 3),
}

enum class PhotoRefresh(@StringRes val labelRes: Int, val period: Duration?) {
    Quarter(R.string.widget_refresh_quarter, Duration.ofMinutes(15)),
    Hour(R.string.widget_refresh_hour, Duration.ofHours(1)),
    Day(R.string.widget_refresh_day, Duration.ofDays(1)),
    Manual(R.string.widget_refresh_manual, null),
}

enum class PhotoTap(@StringRes val labelRes: Int) {
    Open(R.string.widget_tap_open),
    Next(R.string.widget_tap_next),
}

enum class WidgetCorners(val radius: Dp?) {
    System(null),
    None(0.dp),
    Small(8.dp),
    Medium(16.dp),
    Large(28.dp),
}

data class PhotoWidgetConfig(
    val favorites: Boolean = true,
    val folders: Set<Long> = emptySet(),
    val boostFavorites: Boolean = true,
    val order: PhotoOrder = PhotoOrder.Random,
    val layout: PhotoLayout = PhotoLayout.Single,
    val refresh: PhotoRefresh = PhotoRefresh.Hour,
    val tap: PhotoTap = PhotoTap.Open,
    val showName: Boolean = true,
    val showDate: Boolean = true,
    val photosOnly: Boolean = false,
    val corners: WidgetCorners = WidgetCorners.System,
)

private object Keys {
    val favorites = booleanPreferencesKey("favorites")
    val folders = stringSetPreferencesKey("folders")
    val boostFavorites = booleanPreferencesKey("boost_favorites")
    val order = stringPreferencesKey("order")
    val layout = stringPreferencesKey("layout")
    val refresh = stringPreferencesKey("refresh")
    val tap = stringPreferencesKey("tap")
    val showName = booleanPreferencesKey("show_name")
    val showDate = booleanPreferencesKey("show_date")
    val photosOnly = booleanPreferencesKey("photos_only")
    val corners = stringPreferencesKey("corners")
    val turn = intPreferencesKey("turn")
}

fun Preferences.toConfig(defaults: PhotoWidgetConfig = PhotoWidgetConfig()): PhotoWidgetConfig {
    return PhotoWidgetConfig(
        favorites = this[Keys.favorites] ?: defaults.favorites,
        folders = this[Keys.folders]?.mapNotNull(String::toLongOrNull)?.toSet() ?: defaults.folders,
        boostFavorites = this[Keys.boostFavorites] ?: defaults.boostFavorites,
        order = enum(Keys.order, defaults.order),
        layout = enum(Keys.layout, defaults.layout),
        refresh = enum(Keys.refresh, defaults.refresh),
        tap = enum(Keys.tap, defaults.tap),
        showName = this[Keys.showName] ?: defaults.showName,
        showDate = this[Keys.showDate] ?: defaults.showDate,
        photosOnly = this[Keys.photosOnly] ?: defaults.photosOnly,
        corners = enum(Keys.corners, defaults.corners),
    )
}

fun MutablePreferences.store(config: PhotoWidgetConfig) {
    this[Keys.favorites] = config.favorites
    this[Keys.folders] = config.folders.map(Long::toString).toSet()
    this[Keys.boostFavorites] = config.boostFavorites
    this[Keys.order] = config.order.name
    this[Keys.layout] = config.layout.name
    this[Keys.refresh] = config.refresh.name
    this[Keys.tap] = config.tap.name
    this[Keys.showName] = config.showName
    this[Keys.showDate] = config.showDate
    this[Keys.photosOnly] = config.photosOnly
    this[Keys.corners] = config.corners.name
}

val Preferences.turn: Int get() = this[Keys.turn] ?: 0

fun MutablePreferences.advance() {
    this[Keys.turn] = turn + 1
}
