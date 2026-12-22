package app.simplifymy.gallery.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.R
import app.simplifymy.gallery.feature.editor.ValueSlider
import app.simplifymy.gallery.feature.editor.hueTrack
import app.simplifymy.gallery.ui.theme.GalleryTheme
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val SAFE_LIGHTNESS = 0.46f..0.78f

@Composable
fun AccentPicker(argb: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = GalleryTheme.colors
    val (hue, saturation, lightness) = Color(argb).toHsl()
    val shape = RoundedCornerShape(6.dp)

    fun emit(h: Float = hue, s: Float = saturation, l: Float = lightness) =
        onChange(Color.hsl(h.coerceIn(0f, 360f), s.coerceIn(0f, 1f), l.coerceIn(SAFE_LIGHTNESS)).toArgb())

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.hairline, shape)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Color(argb)))
            Text("#%06X".format(argb and 0xFFFFFF), style = GalleryTheme.type.meta, color = colors.textMuted)
        }
        ValueSlider(
            label = stringResource(R.string.editor_hue),
            value = hue.roundToInt(),
            range = 0..360,
            onChange = { emit(h = it.toFloat()) },
            onStart = {},
            onEnd = {},
            height = 40.dp,
            track = { hueTrack(0f, 360f) },
        )
        ValueSlider(
            label = stringResource(R.string.editor_saturation),
            value = (saturation * 100).roundToInt(),
            range = 0..100,
            onChange = { emit(s = it / 100f) },
            onStart = {},
            onEnd = {},
            height = 40.dp,
        )
        ValueSlider(
            label = stringResource(R.string.color_lightness),
            value = (lightness * 100).roundToInt(),
            range = (SAFE_LIGHTNESS.start * 100).roundToInt()..(SAFE_LIGHTNESS.endInclusive * 100).roundToInt(),
            onChange = { emit(l = it / 100f) },
            onStart = {},
            onEnd = {},
            height = 40.dp,
        )
    }
}

private fun Color.toHsl(): Triple<Float, Float, Float> {
    val max = max(red, max(green, blue))
    val min = min(red, min(green, blue))
    val lightness = (max + min) / 2f
    if (abs(max - min) < 1e-4f) return Triple(0f, 0f, lightness)

    val delta = max - min
    val saturation = delta / (1f - abs(2f * lightness - 1f))
    val hue = when (max) {
        red -> 60f * (((green - blue) / delta) % 6f)
        green -> 60f * (((blue - red) / delta) + 2f)
        else -> 60f * (((red - green) / delta) + 4f)
    }
    return Triple((hue + 360f) % 360f, saturation.coerceIn(0f, 1f), lightness)
}
