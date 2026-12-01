package app.simplifymy.gallery.feature.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.util.Size
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.simplifymy.gallery.MainActivity
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.ui.theme.GalleryColors
import app.simplifymy.gallery.ui.theme.Spacing
import app.simplifymy.gallery.ui.theme.ThemeMode
import app.simplifymy.gallery.ui.theme.galleryColors
import app.simplifymy.gallery.ui.theme.isDark
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class PhotoWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = widgetColors(context)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val preferences = currentState<Preferences>()
            val config = preferences.toConfig()
            val pixels = context.pixels(LocalSize.current)
            val state by produceState<PhotoWidgetState?>(null, preferences, pixels) {
                value = loadPhotos(context, config, preferences.turn, pixels)
            }
            PhotoWidgetContent(state, config, colors, appWidgetId)
        }
    }
}

class PhotoWidgetPreview(private val state: PhotoWidgetState, private val config: PhotoWidgetConfig) : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = widgetColors(context)
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent { PhotoWidgetContent(state, config, colors, appWidgetId) }
    }
}

private suspend fun widgetColors(context: Context): GalleryColors {
    val settings = context.photoWidgetEntryPoint().settings().settings.first()
    val systemDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    return galleryColors(
        dark = settings.themeMode.isDark(systemDark),
        black = settings.themeMode == ThemeMode.Black,
        accent = Color(settings.accentArgb),
        contrast = settings.contrast,
    )
}

fun Context.pixels(size: DpSize): Size {
    val density = resources.displayMetrics.density
    return Size((size.width.value * density).toInt(), (size.height.value * density).toInt())
}

open class PhotoWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = PhotoWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { cancelRefresh(context, it) }
    }
}

class PhotoMosaicWidgetReceiver : PhotoWidgetReceiver()

class PhotoStripWidgetReceiver : PhotoWidgetReceiver()

fun defaultLayout(provider: ComponentName?): PhotoLayout = when (provider?.className) {
    PhotoMosaicWidgetReceiver::class.java.name -> PhotoLayout.Mosaic
    PhotoStripWidgetReceiver::class.java.name -> PhotoLayout.Strip
    else -> PhotoLayout.Single
}

class NextPhoto : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        showNextPhoto(context, glanceId)
}

suspend fun showNextPhoto(context: Context, glanceId: GlanceId) {
    updateAppWidgetState(context, glanceId) { it.advance() }
    PhotoWidget().update(context, glanceId)
}

private val Gutter = Spacing.gridGutter
private val CaptionText = Color(0xFFEDEDEF)

@Composable
fun PhotoWidgetContent(state: PhotoWidgetState?, config: PhotoWidgetConfig, colors: GalleryColors, appWidgetId: Int) {
    val context = LocalContext.current
    val radius = config.corners.radius
    val shape = GlanceModifier.fillMaxSize().appWidgetBackground()
    Box(
        modifier = (if (radius == null) shape.cornerRadius(android.R.dimen.system_app_widget_background_radius) else shape.cornerRadius(radius))
            .background(colors.background),
    ) {
        when (state) {
            null -> Unit
            PhotoWidgetState.NoAccess -> Message(
                colors = colors,
                icon = R.drawable.widget_lock,
                title = context.getString(R.string.widget_no_access),
                hint = context.getString(R.string.widget_no_access_hint),
                button = context.getString(R.string.widget_allow),
                action = actionStartActivity<MainActivity>(),
            )
            PhotoWidgetState.Empty -> Message(
                colors = colors,
                icon = R.drawable.widget_photo,
                title = context.getString(R.string.widget_empty),
                hint = context.getString(R.string.widget_empty_hint),
                button = context.getString(R.string.widget_setup),
                action = actionStartActivity(
                    Intent(context, PhotoWidgetSetupActivity::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                ),
            )
            is PhotoWidgetState.Photos -> Photos(state.photos, config)
        }
    }
}

@Composable
private fun Photos(photos: List<WidgetPhoto>, config: PhotoWidgetConfig) {
    val layout = if (photos.size < config.layout.count) PhotoLayout.Single else config.layout
    val size = LocalSize.current
    Box(GlanceModifier.fillMaxSize()) {
        when (layout) {
            PhotoLayout.Single -> Tile(photos.first(), config.tap, GlanceModifier.fillMaxSize())
            PhotoLayout.Strip -> Row(GlanceModifier.fillMaxSize()) {
                photos.forEachIndexed { index, photo ->
                    if (index > 0) Spacer(GlanceModifier.width(Gutter))
                    Tile(photo, config.tap, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
            PhotoLayout.Mosaic -> Row(GlanceModifier.fillMaxSize()) {
                Tile(photos.first(), config.tap, GlanceModifier.width((size.width - Gutter) * 2 / 3).fillMaxHeight())
                Spacer(GlanceModifier.width(Gutter))
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Tile(photos[1], config.tap, GlanceModifier.defaultWeight().fillMaxWidth())
                    Spacer(GlanceModifier.height(Gutter))
                    Tile(photos[2], config.tap, GlanceModifier.defaultWeight().fillMaxWidth())
                }
            }
        }
        if (config.showName || config.showDate) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                Caption(photos.first(), config)
            }
        }
    }
}

@Composable
private fun Tile(photo: WidgetPhoto, tap: PhotoTap, modifier: GlanceModifier) {
    val context = LocalContext.current
    val action = if (tap == PhotoTap.Next) actionRunCallback<NextPhoto>() else open(context, photo.medium)
    Box(modifier.clickable(action), contentAlignment = Alignment.TopEnd) {
        Image(
            provider = ImageProvider(photo.bitmap),
            contentDescription = photo.medium.name,
            contentScale = ContentScale.Crop,
            modifier = GlanceModifier.fillMaxSize(),
        )
        if (photo.medium.isFavorite) {
            Image(
                provider = ImageProvider(R.drawable.widget_favorite),
                contentDescription = context.getString(R.string.widget_favorites),
                modifier = GlanceModifier.padding(6.dp),
            )
        }
    }
}

@Composable
private fun Caption(photo: WidgetPhoto, config: PhotoWidgetConfig) {
    Column(
        GlanceModifier
            .fillMaxWidth()
            .background(ImageProvider(R.drawable.widget_caption_shade))
            .padding(start = 12.dp, top = 18.dp, end = 12.dp, bottom = 10.dp),
    ) {
        if (config.showName) {
            Text(
                photo.folder,
                style = TextStyle(ColorProvider(CaptionText), fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
        if (config.showDate) {
            Text(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .format(Instant.ofEpochMilli(photo.medium.dateTaken).atZone(ZoneId.systemDefault())),
                style = TextStyle(ColorProvider(CaptionText.copy(alpha = 0.7f)), fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Message(colors: GalleryColors, @DrawableRes icon: Int, title: String, hint: String, button: String, action: Action) {
    Column(
        modifier = GlanceModifier.fillMaxSize().background(colors.surface).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(icon),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ColorProvider(colors.textMuted)),
            modifier = GlanceModifier.size(24.dp),
        )
        Spacer(GlanceModifier.height(8.dp))
        Text(title, style = TextStyle(ColorProvider(colors.text), fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1)
        Text(hint, style = TextStyle(ColorProvider(colors.textMuted), fontSize = 11.sp, fontFamily = FontFamily.Monospace), maxLines = 1)
        Spacer(GlanceModifier.height(12.dp))
        Text(
            button,
            style = TextStyle(ColorProvider(colors.onAccent), fontSize = 13.sp, fontWeight = FontWeight.Medium),
            modifier = GlanceModifier
                .background(colors.accent)
                .cornerRadius(4.dp)
                .padding(horizontal = 11.dp, vertical = 7.dp)
                .clickable(action),
        )
    }
}

private fun open(context: Context, medium: Medium): Action = actionStartActivity(
    Intent(Intent.ACTION_VIEW)
        .setClass(context, MainActivity::class.java)
        .setDataAndType(medium.uri, if (medium.type == MediaType.Video) "video/*" else "image/*"),
)
