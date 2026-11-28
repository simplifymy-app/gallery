package app.simplifymy.gallery.feature.viewer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.simplifymy.gallery.R
import app.simplifymy.gallery.core.data.WallpaperTarget
import app.simplifymy.gallery.ui.component.GallerySheet
import app.simplifymy.gallery.ui.component.SheetRow
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun WallpaperSheet(onPick: (WallpaperTarget) -> Unit, onDismiss: () -> Unit) {
    GallerySheet(stringResource(R.string.action_wallpaper), onDismiss) {
        Column(Modifier.padding(bottom = Spacing.base)) {
            WallpaperTarget.entries.forEach { target ->
                SheetRow(title = stringResource(target.labelRes), onClick = { onPick(target) })
            }
        }
    }
}
