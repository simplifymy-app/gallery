package app.simplifymy.gallery.feature.media

import android.content.ClipData
import android.content.Intent
import app.simplifymy.gallery.core.model.MediaFilter
import app.simplifymy.gallery.core.model.Medium

data class PickRequest(val filter: MediaFilter, val multiple: Boolean)

private val PICK_ACTIONS = setOf(Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT)

fun Intent.pickRequest(type: String?): PickRequest? {
    if (action !in PICK_ACTIONS) return null
    val types = getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList().orEmpty().ifEmpty { listOfNotNull(type) }
    return PickRequest(pickFilter(types), getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
}

fun pickFilter(types: List<String>): MediaFilter {
    val any = types.isEmpty() || types.any { it == "*/*" }
    val images = any || types.any { it.startsWith("image/") || it.endsWith("/image") }
    val videos = any || types.any { it.startsWith("video/") || it.endsWith("/video") }
    return when {
        images && !videos -> MediaFilter.Images
        videos && !images -> MediaFilter.Videos
        else -> MediaFilter.All
    }
}

fun pickResult(media: List<Medium>): Intent {
    val uris = media.map(Medium::uri)
    val clip = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    return Intent()
        .setData(uris.first())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .also { it.clipData = clip }
}
