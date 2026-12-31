package app.simplifymy.gallery.feature.permission

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.component.ConfirmDialog

private fun Context.readsPhotoLocation(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

@Composable
fun rememberLocationGuard(onCancel: () -> Unit): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var warning by remember { mutableStateOf(false) }

    fun proceed() {
        val work = pending
        pending = null
        warning = false
        work?.invoke()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) proceed() else warning = true
    }

    if (warning) {
        ConfirmDialog(
            title = stringResource(R.string.location_loss_title),
            message = stringResource(R.string.location_loss_message),
            confirmLabel = stringResource(R.string.files_access_continue),
            onConfirm = ::proceed,
            onDismiss = {
                pending = null
                warning = false
                onCancel()
            },
        )
    }

    return { work ->
        if (context.readsPhotoLocation()) {
            work()
        } else {
            pending = work
            launcher.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
        }
    }
}
