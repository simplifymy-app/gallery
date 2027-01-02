package app.simplifymy.gallery.feature.share

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.model.MediaType
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.core.settings.SettingsRepository
import app.simplifymy.gallery.core.share.ShareCopies
import app.simplifymy.gallery.ui.component.ConfirmDialog
import app.simplifymy.gallery.ui.component.DialogCard
import app.simplifymy.gallery.ui.theme.GalleryTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ShareViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val copies: ShareCopies,
) : ViewModel() {

    private var job: Job? = null

    fun prepare(media: List<Medium>, onReady: (List<Uri?>) -> Unit) {
        job?.cancel()
        job = viewModelScope.launch {
            if (!settings.settings.first().cleanShares) return@launch onReady(media.map(Medium::uri))
            copies.clearOld()
            onReady(media.map { copies.clean(it) })
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

private const val QUIET_MS = 400L

@Composable
fun rememberShare(viewModel: ShareViewModel = hiltViewModel()): (List<Medium>) -> Unit {
    val context = LocalContext.current
    var preparing by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    var risky by remember { mutableStateOf<Pair<List<Medium>, List<Uri?>>?>(null) }

    fun send(media: List<Medium>, links: List<Uri>) =
        context.startActivity(Intent.createChooser(shareIntent(media, links), null))

    if (preparing) {
        LaunchedEffect(Unit) {
            delay(QUIET_MS)
            slow = true
        }
    }

    if (preparing && slow) {
        val cancel = {
            viewModel.cancel()
            preparing = false
        }
        DialogCard(stringResource(R.string.share_preparing), onDismiss = cancel) {
            Text(
                stringResource(R.string.share_preparing_hint),
                style = GalleryTheme.type.meta,
                color = GalleryTheme.colors.textMuted,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }

    risky?.let { (media, links) ->
        val count = links.count { it == null }
        ConfirmDialog(
            title = stringResource(R.string.share_risky_title),
            message = pluralStringResource(R.plurals.share_risky_message, count, count),
            confirmLabel = stringResource(R.string.share_anyway),
            onConfirm = {
                risky = null
                send(media, links.mapIndexed { index, link -> link ?: media[index].uri })
            },
            onDismiss = { risky = null },
        )
    }

    return { media ->
        if (media.isNotEmpty()) {
            slow = false
            preparing = true
            viewModel.prepare(media) { links ->
                preparing = false
                if (null in links) risky = media to links else send(media, links.filterNotNull())
            }
        }
    }
}

private fun shareIntent(media: List<Medium>, links: List<Uri>): Intent {
    val intent = if (links.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, links.single())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(links))
    }
    val types = media.map { it.type == MediaType.Video }.distinct()
    intent.type = when {
        types.size > 1 -> "*/*"
        types.single() -> "video/*"
        else -> "image/*"
    }
    return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
