package app.simplifymy.gallery.feature.about

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.simplifymy.gallery.R
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val SONG_TITLE = "OVERCLOCKED HEART"
private const val HOLD_TO_FIRE_MILLIS = 250L
private const val MAX_FRAME_SECONDS = 0.05f

private val Mono = FontFamily(Font(R.font.ibm_plex_mono_medium))
private val Space = Color(0xFF07060B)
private val Ink = Color(0xFFEDEDEF)
private val Dim = Color(0xFF8A8A92)
private val Faint = Color(0xFF5A5A62)
private val Panel = Color(0x80141028)
private val Blue = Color(0xFF6E8BFF)
private val Pink = Color(0xFFFF4FD8)
private val TitleBrush = Brush.verticalGradient(listOf(Color(0xFFFFF7D6), Color(0xFFFFD640), Color(0xFFFFB13D), Pink))
private val KnobBrush = Brush.radialGradient(listOf(Color(0xFFD9CCFF), Blue, Color(0xFF3A4BB0)))
private val TitleVeil = Brush.radialGradient(listOf(Color(0x5907060B), Color(0xCC07060B)))
private val Label = TextStyle(fontFamily = Mono, fontSize = 11.sp, letterSpacing = 0.22.em, color = Ink)

private val StickSize = 132.dp
private val StickReach = 40.dp
private val KnobSize = 54.dp
private val FireSize = 84.dp
private val BandHeight = 66.dp
private val WideBandHeight = 84.dp
private val WideLayout = 600.dp

private data class StageLayout(val width: Float, val height: Float, val topInset: Float, val bottomInset: Float)

@Composable
internal fun EasterEgg(audio: EggAudio, onExit: () -> Unit) {
    val texts = eggTexts()
    val game = remember(texts) { SpaceDuck(audio, texts) }
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    var frame by remember { mutableLongStateOf(0L) }
    var started by remember { mutableStateOf(false) }
    var fireHeld by remember { mutableStateOf(false) }
    var screenHeld by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(audio.muted) }
    var laidOut by remember(game) { mutableStateOf<StageLayout?>(null) }

    BackHandler(onBack = onExit)
    Immersive()
    LaunchedEffect(audio) {
        if (!audio.playing) audio.play()
    }
    LaunchedEffect(game) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceIn(0f, MAX_FRAME_SECONDS)
                last = now
                audio.sync(dt)
                game.holdFire = fireHeld || screenHeld
                game.update(dt)
                frame = now
            }
        }
    }

    val begin = {
        started = true
        game.start()
    }

    Box(Modifier.fillMaxSize().background(Space)) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(game) {
                awaitEachGesture {
                    awaitFirstDown()
                    begin()
                    game.tapFire()
                    val liftedEarly = withTimeoutOrNull(HOLD_TO_FIRE_MILLIS) {
                        waitForUpOrCancellation()
                        true
                    }
                    if (liftedEarly == null) {
                        screenHeld = true
                        waitForUpOrCancellation()
                        screenHeld = false
                    }
                }
            },
        ) {
            frame
            val scale = density.density
            val layout = StageLayout(size.width / scale, size.height / scale, insets.getTop(this) / scale, insets.getBottom(this) / scale)
            if (layout != laidOut) {
                laidOut = layout
                game.resize(layout.width, layout.height, layout.topInset, layout.bottomInset)
            }
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                native.save()
                native.scale(scale, scale)
                game.draw(native)
                native.restore()
            }
        }

        AnimatedVisibility(visible = !started, enter = fadeIn(tween(1400)), exit = fadeOut(tween(1200))) { Title() }

        Controls(
            onBegin = begin,
            onSteer = { x, y -> if (x == 0f && y == 0f) game.releaseSteer() else game.steer(x, y) },
            onFire = { down ->
                fireHeld = down
                if (down) game.tapFire()
            },
        )

        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(top = with(density) { insets.getTop(this).toDp() } + 12.dp, end = 14.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill(stringResource(R.string.egg_exit), Faint, onExit)
            Pill(stringResource(if (muted) R.string.egg_sound else R.string.egg_mute), Dim) {
                audio.toggleMute()
                muted = audio.muted
            }
        }
    }
}

@Composable
private fun eggTexts(): EggTexts {
    val clean = PixelFont::clean
    val scroll = stringResource(R.string.egg_scroll)
    val bonks = stringArrayResource(R.array.egg_bonks)
    val quacks = stringArrayResource(R.array.egg_quacks)
    val blasterIncoming = stringResource(R.string.egg_blaster_incoming)
    val plugAwakens = stringResource(R.string.egg_plug_awakens)
    val spaghettified = stringResource(R.string.egg_spaghettified)
    val doubleBlaster = stringResource(R.string.egg_double_blaster)
    val drainCleared = stringResource(R.string.egg_drain_cleared)
    val popped = stringResource(R.string.egg_popped)
    val ducklings = stringResource(R.string.egg_ducklings)
    val bathPlug = stringResource(R.string.egg_bath_plug)
    val muted = stringResource(R.string.egg_muted)
    val tapToSqueak = stringResource(R.string.egg_tap_to_squeak)
    return remember(scroll) {
        EggTexts(
            scroll = "      ${clean(scroll)}      ",
            song = SONG_TITLE,
            bonks = bonks.map(clean),
            quacks = quacks.map(clean),
            blasterIncoming = clean(blasterIncoming),
            plugAwakens = clean(plugAwakens),
            spaghettified = clean(spaghettified),
            doubleBlaster = clean(doubleBlaster),
            drainCleared = clean(drainCleared),
            popped = clean(popped),
            ducklings = clean(ducklings),
            bathPlug = clean(bathPlug),
            muted = clean(muted),
            tapToSqueak = clean(tapToSqueak),
        )
    }
}

@Composable
private fun Immersive() {
    val context = LocalContext.current
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val wasLight = controller?.isAppearanceLightStatusBars
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (wasLight != null) controller.isAppearanceLightStatusBars = wasLight
        }
    }
}

@Composable
private fun Title() {
    Column(
        modifier = Modifier.fillMaxSize().background(TitleVeil).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.egg_kicker).uppercase(), style = Label.copy(letterSpacing = 0.28.em, color = Dim), textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.egg_found).uppercase(),
            style = TextStyle(brush = TitleBrush, fontFamily = Mono, fontSize = 34.sp, lineHeight = 34.sp, letterSpacing = (-0.05).em),
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.egg_tap_to_play).uppercase(),
            style = Label.copy(fontSize = 13.sp, letterSpacing = 0.24.em),
            modifier = Modifier.padding(top = 18.dp),
        )
        Text(stringResource(R.string.egg_credit), style = Label.copy(letterSpacing = 0.08.em, color = Faint), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 26.dp))
    }
}

@Composable
private fun Controls(onBegin: () -> Unit, onSteer: (Float, Float) -> Unit, onFire: (Boolean) -> Unit) {
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    var knob by remember { mutableStateOf(Offset.Zero) }
    var steering by remember { mutableStateOf(false) }
    var firing by remember { mutableStateOf(false) }
    val steerLabel = stringResource(R.string.egg_steer)
    val layoutDirection = LocalLayoutDirection.current

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val band = if (maxWidth < WideLayout) BandHeight else WideBandHeight
        val bottom = with(density) { insets.getBottom(this).toDp() } + band + 16.dp
        val left = with(density) { insets.getLeft(this, layoutDirection).toDp() } + 18.dp
        val right = with(density) { insets.getRight(this, layoutDirection).toDp() } + 18.dp

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = left, bottom = bottom)
                .size(StickSize)
                .background(Panel, CircleShape)
                .border(1.dp, if (steering) Color(0xD9B79CFF) else Blue.copy(alpha = 0.45f), CircleShape)
                .semantics { contentDescription = steerLabel }
                .pointerInput(Unit) {
                    val reach = StickReach.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        onBegin()
                        steering = true
                        var position = down.position
                        while (true) {
                            var offset = position - Offset(size.width / 2f, size.height / 2f)
                            val distance = hypot(offset.x, offset.y)
                            if (distance > reach) offset *= reach / distance
                            knob = offset
                            onSteer(offset.x / reach, -offset.y / reach)
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                            change.consume()
                            position = change.position
                        }
                        steering = false
                        knob = Offset.Zero
                        onSteer(0f, 0f)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.offset { IntOffset(knob.x.roundToInt(), knob.y.roundToInt()) }.size(KnobSize).background(KnobBrush, CircleShape))
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = right, bottom = bottom)
                .size(FireSize)
                .background(if (firing) Pink.copy(alpha = 0.4f) else Panel, CircleShape)
                .border(1.dp, Pink.copy(alpha = 0.6f), CircleShape)
                .pointerInput(Unit) { holdGesture(onBegin) { firing = it; onFire(it) } },
            contentAlignment = Alignment.Center,
        ) {
            Text(stringResource(R.string.egg_quack).uppercase(), style = Label.copy(fontSize = 12.sp))
        }
    }
}

private suspend fun PointerInputScope.holdGesture(onBegin: () -> Unit, onHold: (Boolean) -> Unit) {
    awaitEachGesture {
        awaitFirstDown().consume()
        onBegin()
        onHold(true)
        waitForUpOrCancellation()
        onHold(false)
    }
}

@Composable
private fun Pill(text: String, color: Color, onClick: () -> Unit) {
    Text(
        text.uppercase(),
        style = Label.copy(fontSize = 10.sp, color = color),
        modifier = Modifier
            .border(1.dp, Blue.copy(alpha = 0.3f), CircleShape)
            .pointerInput(onClick) { holdGesture({}) { if (it) onClick() } }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}
