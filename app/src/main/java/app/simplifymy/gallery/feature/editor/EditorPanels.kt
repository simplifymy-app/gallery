package app.simplifymy.gallery.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.simplifymy.gallery.R
import app.simplifymy.gallery.ui.component.GalleryIcons
import app.simplifymy.gallery.ui.component.DropdownField
import app.simplifymy.gallery.ui.theme.GalleryTheme

val SLIDER_PADDING = PaddingValues(start = 4.dp, end = 16.dp)

@Composable
fun PanelColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween, content = content)
}

@Composable
fun PresetsPanel(state: EditorUiState, viewModel: EditorViewModel) {
    if (state.cameraOpen && state.edits.camera != null) return CameraPanel(state, viewModel)
    val edits = state.edits
    val cameras = state.pack == PresetPack.Cameras
    PanelColumn {
        ChipRow(
            options = listOf<PresetPack?>(null) + PresetPack.entries,
            selected = state.pack,
            onSelect = viewModel::pickPack,
            label = { pack -> pack?.let { stringResource(it.labelRes) } ?: stringResource(R.string.pack_all) },
        )
        TileRow {
            if (cameras) {
                PhotoTile(state.thumb, stringResource(R.string.crop_original), edits.camera == null, { viewModel.pickCamera(null) })
                Camera.entries.forEach { entry ->
                    PhotoTile(
                        bitmap = state.cameraThumbs[entry] ?: state.thumb,
                        label = stringResource(entry.labelRes),
                        selected = edits.camera == entry,
                        onClick = { viewModel.pickCamera(entry) },
                    )
                }
            } else {
                PhotoTile(state.thumb, stringResource(R.string.crop_original), edits.preset == null, { viewModel.pickPreset(null) })
                Preset.entries.filter { state.pack == null || it.pack == state.pack }.forEach { preset ->
                    PhotoTile(
                        bitmap = state.presetThumbs[preset] ?: state.thumb,
                        label = stringResource(preset.labelRes),
                        selected = edits.preset == preset,
                        onClick = { viewModel.pickPreset(preset) },
                    )
                }
            }
        }
        if (cameras) {
            ValueSlider(
                label = stringResource(R.string.editor_intensity),
                value = edits.cameraSettings.strength,
                range = 0..100,
                onChange = { value -> viewModel.updateCamera { it.copy(strength = value) } },
                onStart = viewModel::beginGesture,
                onEnd = viewModel::endGesture,
                modifier = Modifier.padding(SLIDER_PADDING),
                labelWidth = 0.dp,
                enabled = edits.camera != null,
            )
        } else {
            ValueSlider(
                label = stringResource(R.string.editor_intensity),
                value = edits.presetAmount,
                range = 0..100,
                onChange = viewModel::setPresetAmount,
                onStart = viewModel::beginGesture,
                onEnd = viewModel::endGesture,
                modifier = Modifier.padding(SLIDER_PADDING),
                labelWidth = 0.dp,
                enabled = edits.preset != null,
            )
        }
    }
}

@Composable
fun AdjustPanel(state: EditorUiState, viewModel: EditorViewModel) {
    val edits = state.edits
    PanelColumn {
        ChipRow(
            options = AdjustGroup.entries,
            selected = state.group,
            onSelect = viewModel::pickGroup,
            label = { stringResource(it.labelRes) },
        )
        when (state.group) {
            AdjustGroup.Light, AdjustGroup.Color, AdjustGroup.Detail -> {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    state.group.adjustments.forEach { adjustment ->
                        val value = edits[adjustment]
                        ToolItem(
                            icon = adjustment.icon,
                            label = stringResource(adjustment.labelRes),
                            selected = state.adjustment == adjustment,
                            onClick = { viewModel.pickAdjustmentTool(adjustment) },
                            value = when {
                                value == 0 -> ""
                                adjustment.bipolar -> signed(value)
                                else -> "$value"
                            },
                        )
                    }
                }
                ValueSlider(
                    label = stringResource(state.adjustment.labelRes),
                    value = edits[state.adjustment],
                    range = state.adjustment.range,
                    onChange = { viewModel.setAdjustment(state.adjustment, it) },
                    onStart = viewModel::beginGesture,
                    onEnd = viewModel::endGesture,
                    modifier = Modifier.padding(SLIDER_PADDING),
                    labelWidth = 0.dp,
                )
            }
            AdjustGroup.Curve -> Row(
                modifier = Modifier.fillMaxWidth().height(160.dp).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CurveGraph(
                    points = edits.curve(state.channel),
                    line = if (state.channel == CurveChannel.Rgb) GalleryTheme.colors.text else Color(state.channel.swatch),
                    fonts = viewModel.fonts,
                    onStart = viewModel::beginGesture,
                    onChange = { viewModel.setCurve(state.channel, it) },
                    onEnd = viewModel::endGesture,
                    modifier = Modifier.weight(1f).height(146.dp),
                )
                Column {
                    CurveChannel.entries.forEach { channel ->
                        Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
                            SwatchDot(
                                color = if (channel == CurveChannel.Rgb) GalleryTheme.colors.text.toArgbInt() else channel.swatch,
                                selected = state.channel == channel,
                                onClick = { viewModel.pickChannel(channel) },
                                label = stringResource(channel.labelRes),
                                size = 22.dp,
                            )
                        }
                    }
                }
            }
            AdjustGroup.Mix -> {
                val band = state.band
                val shift = edits.shift(band)
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    HueBand.entries.forEach { entry ->
                        SwatchDot(entry.swatch, selected = entry == band, onClick = { viewModel.pickBand(entry) }, label = stringResource(entry.labelRes), size = 26.dp)
                    }
                }
                Column {
                    LabelledSlider(R.string.editor_hue, shift.hue, -100..100, viewModel, track = { hueTrack(band.hue - 30f, band.hue + 30f) }) {
                        viewModel.setShift(band, shift.copy(hue = it))
                    }
                    LabelledSlider(R.string.editor_saturation, shift.saturation, -100..100, viewModel) {
                        viewModel.setShift(band, shift.copy(saturation = it))
                    }
                    LabelledSlider(R.string.editor_luminance, shift.luminance, -100..100, viewModel) {
                        viewModel.setShift(band, shift.copy(luminance = it))
                    }
                }
            }
            AdjustGroup.Split -> {
                val split = edits.split
                val shadows = state.shadowTone
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(false to R.string.editor_highlights, true to R.string.editor_shadows).forEach { (tone, label) ->
                        val hue = if (tone) split.shadowHue else split.highlightHue
                        EditorChip(
                            label = stringResource(label),
                            selected = shadows == tone,
                            onClick = { viewModel.pickTone(tone) },
                            leading = {
                                val rgb = hueColor(hue.toFloat())
                                Box(Modifier.size(12.dp).clip(CircleShape).background(Color(rgb[0], rgb[1], rgb[2])))
                            },
                        )
                    }
                }
                Column {
                    LabelledSlider(
                        R.string.editor_hue,
                        if (shadows) split.shadowHue else split.highlightHue,
                        0..360,
                        viewModel,
                        readout = "${if (shadows) split.shadowHue else split.highlightHue}°",
                        track = { hueTrack(0f, 360f) },
                    ) { viewModel.setSplit(if (shadows) split.copy(shadowHue = it) else split.copy(highlightHue = it)) }
                    LabelledSlider(R.string.split_amount, if (shadows) split.shadowAmount else split.highlightAmount, 0..100, viewModel) {
                        viewModel.setSplit(if (shadows) split.copy(shadowAmount = it) else split.copy(highlightAmount = it))
                    }
                    LabelledSlider(R.string.split_balance, split.balance, -100..100, viewModel) {
                        viewModel.setSplit(split.copy(balance = it))
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelledSlider(
    label: Int,
    value: Int,
    range: IntRange,
    viewModel: EditorViewModel,
    readout: String = if (range.first < 0) signed(value) else "$value",
    track: (androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit)? = null,
    onChange: (Int) -> Unit,
) {
    ValueSlider(
        label = stringResource(label),
        value = value,
        range = range,
        onChange = onChange,
        onStart = viewModel::beginGesture,
        onEnd = viewModel::endGesture,
        modifier = Modifier.padding(horizontal = 16.dp),
        height = 36.dp,
        readout = readout,
        track = track,
    )
}

@Composable
fun EffectsPanel(state: EditorUiState, viewModel: EditorViewModel) {
    val edits = state.edits
    val kind = state.effectTab.kind
    PanelColumn {
        ChipRow(
            options = EffectTab.entries,
            selected = state.effectTab,
            onSelect = viewModel::pickEffectTab,
            label = { stringResource(it.labelRes) },
        )
        TileRow {
            if (kind != null) {
                PhotoTile(state.thumb, stringResource(R.string.effect_none), edits.effects[kind] == null, { viewModel.pickEffect(kind, null) })
                (0 until EFFECT_VARIANTS).forEach { variant ->
                    PhotoTile(
                        bitmap = state.thumb,
                        label = "${variant + 1}",
                        selected = edits.effects[kind]?.variant == variant,
                        onClick = { viewModel.pickEffect(kind, variant) },
                        overlay = {
                            drawIntoCanvas {
                                drawEffect(it.nativeCanvas, size.width, size.height, kind, EffectLayer(variant, 100, kind.blend))
                            }
                        },
                    )
                }
            } else {
                PhotoTile(state.thumb, stringResource(R.string.effect_none), edits.dateStamp == null, { viewModel.pickDate(null) })
                DateStyle.entries.forEach { style ->
                    DateTile(state, viewModel, style, state.thumb)
                }
            }
        }
        val layer = kind?.let { edits.effects[it] }
        Row(
            modifier = Modifier.padding(start = 16.dp).alpha(if (layer != null) 1f else DISABLED),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DropdownField(
                options = Blend.entries,
                selected = layer?.blend ?: kind?.blend ?: Blend.Screen,
                onSelect = { blend -> kind?.let { viewModel.updateEffect(it) { layer -> layer.copy(blend = blend) } } },
                label = stringResource(R.string.editor_blend),
                minWidth = 114.dp,
            ) { stringResource(it.labelRes) }
            ValueSlider(
                label = stringResource(R.string.editor_opacity),
                value = layer?.opacity ?: kind?.opacity ?: 0,
                range = 0..100,
                onChange = { value -> kind?.let { viewModel.updateEffect(it) { layer -> layer.copy(opacity = value) } } },
                onStart = viewModel::beginGesture,
                onEnd = viewModel::endGesture,
                modifier = Modifier.weight(1f).padding(SLIDER_PADDING),
                labelWidth = 0.dp,
                enabled = layer != null,
            )
        }
    }
}

@Composable
fun DateTile(state: EditorUiState, viewModel: EditorViewModel, style: DateStyle, bitmap: android.graphics.Bitmap?) {
    PhotoTile(
        bitmap = bitmap,
        label = stringResource(style.labelRes),
        selected = state.edits.dateStamp == style,
        onClick = { viewModel.pickDate(if (state.edits.dateStamp == style) null else style) },
        overlay = {
            drawIntoCanvas {
                drawFinish(it.nativeCanvas, size.width, size.height, PhotoEdits(dateStamp = style), state.date, viewModel.fonts)
            }
        },
    )
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb(alpha, red, green, blue)

val Adjustment.icon: ImageVector
    get() = when (this) {
        Adjustment.Exposure -> GalleryIcons.Exposure
        Adjustment.Brightness -> GalleryIcons.Brightness
        Adjustment.Contrast -> GalleryIcons.Contrast
        Adjustment.Highlights -> GalleryIcons.Highlights
        Adjustment.Shadows -> GalleryIcons.Shadows
        Adjustment.Whites -> GalleryIcons.Whites
        Adjustment.Blacks -> GalleryIcons.Blacks
        Adjustment.Saturation -> GalleryIcons.Saturation
        Adjustment.Vibrance -> GalleryIcons.Vibrance
        Adjustment.Temperature -> GalleryIcons.Temperature
        Adjustment.Tint -> GalleryIcons.Tint
        Adjustment.Fade -> GalleryIcons.Fade
        Adjustment.Clarity -> GalleryIcons.Clarity
        Adjustment.Sharpen -> GalleryIcons.Sharpen
        Adjustment.Glow -> GalleryIcons.Glow
        Adjustment.Grain -> GalleryIcons.Grain
        Adjustment.Vignette -> GalleryIcons.Vignette
    }
