package app.simplifymy.gallery.feature.viewer

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private const val SETTLE_MS = 60L
private const val FRAME_TIMEOUT_MS = 2_000L
private const val END_GUARD_MS = 100L
private const val NEARBY_MS = 1_000L
private const val NEARBY_SHARE = 100L

@Stable
@OptIn(UnstableApi::class)
class VideoScrubbing(private val player: ExoPlayer, private val scope: CoroutineScope) {
    var active by mutableStateOf(false)
        private set
    var resumes by mutableStateOf(false)
        private set

    private val targets = Channel<Long>(Channel.CONFLATED)
    private var job: Job? = null
    private var latest = 0L

    fun moveTo(position: Long) {
        if (!active) begin()
        latest = position.coerceIn(0L, (player.duration - END_GUARD_MS).coerceAtLeast(0L))
        targets.trySend(latest)
    }

    fun finish() {
        if (!active) return
        stop()
        player.seekTo(latest)
        if (resumes) player.play()
        resumes = false
    }

    fun stop() {
        job?.cancel()
        job = null
        active = false
        targets.tryReceive()
        player.setSeekParameters(SeekParameters.EXACT)
    }

    private fun begin() {
        active = true
        resumes = player.playWhenReady
        player.pause()
        job = scope.launch { follow(player.currentPosition) }
    }

    private suspend fun follow(start: Long) {
        val nearby = maxOf(NEARBY_MS, player.duration / NEARBY_SHARE)
        var shown = start
        var next: Long? = null
        while (true) {
            val target = next ?: targets.receive()
            val exact = abs(target - shown) <= nearby
            show(target, exact)
            shown = target
            next = targets.tryReceive().getOrNull()
            if (next == null && !exact) {
                delay(SETTLE_MS)
                next = targets.tryReceive().getOrNull()
                if (next == null) show(target, exact = true)
            }
        }
    }

    private suspend fun show(target: Long, exact: Boolean) {
        val ready = CompletableDeferred<Unit>()
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY || state == Player.STATE_ENDED) ready.complete(Unit)
            }
        }
        player.addListener(listener)
        try {
            player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
            player.seekTo(target)
            withTimeoutOrNull(FRAME_TIMEOUT_MS) { ready.await() }
        } finally {
            player.removeListener(listener)
        }
    }
}

@Composable
fun rememberVideoScrubbing(player: ExoPlayer): VideoScrubbing {
    val scope = rememberCoroutineScope()
    val scrubbing = remember(player) { VideoScrubbing(player, scope) }
    DisposableEffect(scrubbing) { onDispose(scrubbing::stop) }
    return scrubbing
}
