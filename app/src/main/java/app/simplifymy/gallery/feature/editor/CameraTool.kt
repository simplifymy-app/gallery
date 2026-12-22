package app.simplifymy.gallery.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.iconSize
import app.simplifymy.gallery.ui.theme.ControlRadius
import app.simplifymy.gallery.ui.theme.GalleryTheme
import app.simplifymy.gallery.ui.theme.Spacing

@Composable
fun CameraPanel(state: EditorUiState, viewModel: EditorViewModel) {
    val colors = GalleryTheme.colors
    val camera = state.edits.camera ?: return
    val settings = state.edits.cameraSettings
    val back = stringResource(R.string.camera_back)
    PanelColumn {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .height(Spacing.hitTarget)
                    .clip(RoundedCornerShape(ControlRadius))
                    .clickable(onClickLabel = back, onClick = viewModel::closeCamera)
                    .padding(end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(width = 36.dp, height = Spacing.hitTarget), contentAlignment = Alignment.Center) {
                    Icon(GalleryIcons.Back, contentDescription = back, tint = colors.text, modifier = Modifier.iconSize(20.dp))
                }
                Text(
                    stringResource(camera.labelRes),
                    style = GalleryTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                )
            }
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(end = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                CameraTab.entries.forEach { tab ->
                    EditorChip(
                        label = stringResource(tab.labelRes),
                        selected = state.cameraTab == tab,
                        onClick = { viewModel.pickCameraTab(tab) },
                    )
                }
            }
        }
        TileRow {
            FilmStock.entries.forEach { stock ->
                PhotoTile(
                    bitmap = state.stockThumbs[stock] ?: state.cameraThumbs[camera] ?: state.thumb,
                    label = stringResource(stock.labelRes),
                    selected = settings.stock == stock.ordinal,
                    onClick = { viewModel.updateCamera { it.copy(stock = stock.ordinal) } },
                )
            }
            Box(Modifier.padding(start = 6.dp, end = 6.dp, top = 5.dp).width(1.dp).height(60.dp).background(colors.hairline))
            DateStyle.entries.forEach { style ->
                DateTile(state, viewModel, style, state.stockThumbs[FilmStock.entries[settings.stock.coerceIn(FilmStock.entries.indices)]] ?: state.thumb)
            }
        }
        val value = when (state.cameraTab) {
            CameraTab.Strength -> settings.strength
            CameraTab.Glare -> settings.glare
            CameraTab.Grain -> settings.grain
            CameraTab.Fade -> settings.fade
        }
        ValueSlider(
            label = stringResource(state.cameraTab.labelRes),
            value = value,
            range = 0..100,
            onChange = { next ->
                viewModel.updateCamera {
                    when (state.cameraTab) {
                        CameraTab.Strength -> it.copy(strength = next)
                        CameraTab.Glare -> it.copy(glare = next)
                        CameraTab.Grain -> it.copy(grain = next)
                        CameraTab.Fade -> it.copy(fade = next)
                    }
                }
            },
            onStart = viewModel::beginGesture,
            onEnd = viewModel::endGesture,
            modifier = Modifier.padding(SLIDER_PADDING),
            labelWidth = 0.dp,
        )
    }
}
