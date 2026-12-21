package app.simplifymy.gallery.feature.permission

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.component.ToggleRow

fun Context.skipsMediaPrompts(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && MediaStore.canManageMedia(this)

@Composable
fun SkipMediaPromptsRow() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(context.skipsMediaPrompts()) }
    val locationAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        context.openMediaManagementSettings()
    }

    LifecycleResumeEffect(Unit) {
        enabled = context.skipsMediaPrompts()
        onPauseOrDispose {}
    }

    ToggleRow(
        stringResource(R.string.setting_skip_prompts),
        stringResource(R.string.setting_skip_prompts_hint),
        enabled,
    ) { enable ->
        if (enable) locationAccess.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
        else context.openMediaManagementSettings()
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun Context.openMediaManagementSettings() {
    val page = Uri.fromParts("package", packageName, null)
    runCatching { startActivity(Intent(Settings.ACTION_REQUEST_MANAGE_MEDIA, page)) }
        .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page)) }
}
