package app.simplifymy.gallery

import android.content.Context
import android.os.Bundle
import app.simplifymy.gallery.core.settings.storedLanguage
import app.simplifymy.gallery.core.settings.withLanguage
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import app.simplifymy.gallery.core.settings.AppIconManager
import app.simplifymy.gallery.core.vault.VaultLock
import app.simplifymy.gallery.core.model.Medium
import app.simplifymy.gallery.feature.media.pickRequest
import app.simplifymy.gallery.feature.media.pickResult
import app.simplifymy.gallery.feature.permission.MediaPermissionGate
import app.simplifymy.gallery.feature.viewer.OpenedMediaScreen
import app.simplifymy.gallery.feature.viewer.openedMedium
import app.simplifymy.gallery.navigation.GalleryNavHost
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var appIcons: AppIconManager

    @Inject lateinit var vaultLock: VaultLock

    override fun onStart() {
        super.onStart()
        vaultLock.onShown()
    }

    override fun onStop() {
        super.onStop()
        appIcons.flush()
        if (!isChangingConfigurations) vaultLock.onHidden()
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base.withLanguage(base.storedLanguage()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val type = intent.resolveType(this)
        val opened = intent.openedMedium(type)
        val pick = intent.pickRequest(type)
        setContent {
            AppTheme {
                if (opened != null) OpenedMediaScreen(opened, onClose = ::finish)
                else MediaPermissionGate { GalleryNavHost(openStartFolder = true, pick = pick, onPick = ::finishWithPick) }
            }
        }
    }

    private fun finishWithPick(media: List<Medium>) {
        if (media.isEmpty()) return
        setResult(RESULT_OK, pickResult(media))
        finish()
    }
}
