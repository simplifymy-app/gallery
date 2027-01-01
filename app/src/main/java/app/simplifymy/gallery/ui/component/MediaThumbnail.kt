package app.simplifymy.gallery.ui.component

import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Scale
import app.simplifymy.gallery.core.media.Thumbnail
import app.simplifymy.gallery.ui.theme.GalleryTheme

@Composable
fun MediaThumbnail(
    model: Uri?,
    modifier: Modifier = Modifier,
    crop: Boolean = true,
    aspectRatio: Float = 1f,
    description: String? = null,
) {
    val context = LocalPlatformContext.current
    val scale = if (crop) Scale.FILL else Scale.FIT
    val request = remember(model, scale) {
        model?.let { ImageRequest.Builder(context).data(Thumbnail(it)).scale(scale).crossfade(false).build() }
    }
    var failed by remember(model) { mutableStateOf(false) }
    Box(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(GalleryTheme.corners.radius))
            .background(GalleryTheme.colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = description,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
            onError = { failed = true },
            modifier = Modifier.matchParentSize(),
        )
        if (failed && model?.isVideo() == true) {
            Icon(GalleryIcons.Play, contentDescription = null, tint = GalleryTheme.colors.textFaint, modifier = Modifier.iconSize(22.dp))
        }
    }
}

private const val WIDE_COVER_RATIO = 2f

fun coverRatio(columns: Int): Float = if (columns == 1) WIDE_COVER_RATIO else 1f

private fun Uri.isVideo() = toString().startsWith(MediaStore.Video.Media.EXTERNAL_CONTENT_URI.toString())
