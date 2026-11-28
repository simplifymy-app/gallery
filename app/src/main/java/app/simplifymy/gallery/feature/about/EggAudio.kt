package app.simplifymy.gallery.feature.about

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import app.simplifymy.gallery.R
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

private const val CHUNK_FRAMES = 1024
private const val MUSIC_GAIN = 0.351f
private const val OUTPUT_GAIN = 0.8f
private const val SFX_GAIN = 0.2f
private const val RISE_SECONDS = 0.02f
private const val STOP_SECONDS = 0.4f
private const val CLIP_KNEE = 0.66f
private const val CLIP_ROOM = 0.27f
private const val SCOPE_GAIN = 2.5f
private const val KICK_CHANNEL = 4

internal class EggAudio(context: Context) : EggSound {

    private class Snapshot(
        val frame: Long,
        val order: Int,
        val pattern: Int,
        val row: Int,
        val noteMask: Int,
        val levels: FloatArray,
        val scopes: FloatArray,
    )

    private val sampleRate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).coerceIn(22050, 48000)
    private val player = XmPlayer(
        XmModule.parse(context.resources.openRawResource(R.raw.overclocked_heart).use { it.readBytes() }),
        sampleRate,
    )
    private val sfx = SfxSynth(sampleRate)
    private val track = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build(),
        )
        .setBufferSizeInBytes(
            max(
                AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT),
                CHUNK_FRAMES * 2 * Float.SIZE_BYTES * 2,
            ),
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()

    private val snapshots = ConcurrentLinkedQueue<Snapshot>()
    private val gate = Object()
    private var renderedFrames = 0L

    @Volatile private var wanted = false
    @Volatile private var restart = false
    @Volatile private var swell = false
    @Volatile private var silent = true
    @Volatile private var fadeSeconds = STOP_SECONDS
    @Volatile private var released = false
    @Volatile private var silenced = false
    @Volatile private var backgrounded = false

    override var energy = 0f
        private set
    override var beat = 0f
        private set
    override val levels = FloatArray(SCOPE_CHANNELS)
    override val flashes = FloatArray(SCOPE_CHANNELS)
    override var scopes = FloatArray(SCOPE_CHANNELS * SCOPE_WIDTH)
        private set
    override var order = 0
        private set
    override val orderCount = player.module.orders.size
    override var pattern = 0
        private set
    override var row = 0
        private set
    override val bpm get() = player.bpm
    override val muted get() = silenced

    val playing get() = wanted

    init {
        player.onTick = {
            snapshots += Snapshot(
                frame = renderedFrames,
                order = player.order,
                pattern = player.pattern,
                row = player.row,
                noteMask = player.noteMask,
                levels = player.levels.copyOf(SCOPE_CHANNELS),
                scopes = FloatArray(player.scopes.size) { (player.scopes[it] * SCOPE_GAIN).coerceIn(-1f, 1f) },
            )
        }
        thread(name = "egg-audio", isDaemon = true) { renderLoop() }
    }

    fun play() {
        if (silent) restart = true
        silent = false
        wanted = true
        wake()
    }

    fun playThenFade(seconds: Float) {
        if (silent) restart = true
        silent = false
        fadeSeconds = seconds
        wanted = false
        swell = true
        wake()
    }

    fun stop() {
        fadeSeconds = STOP_SECONDS
        wanted = false
    }

    fun toggleMute() {
        silenced = !silenced
        wake()
    }

    fun setBackgrounded(value: Boolean) {
        backgrounded = value
        wake()
    }

    fun release() {
        released = true
        wake()
    }

    private fun wake() = synchronized(gate) { gate.notifyAll() }

    override fun tone(wave: Wave, volume: Float, vararg sweep: Float) {
        if (audible()) sfx.tone(wave, volume, sweep)
    }

    override fun noise(filter: NoiseFilter, fromHz: Float, toHz: Float, seconds: Float, volume: Float) {
        if (audible()) sfx.noise(filter, fromHz, toHz, seconds, volume)
    }

    override fun quack(pitch: Float, times: Int) {
        if (audible()) sfx.quack(pitch, times)
    }

    private fun audible() = wanted && !silenced && !backgrounded

    fun sync(dt: Float) {
        val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
        var latest: Snapshot? = null
        if (audible()) {
            while (true) {
                val next = snapshots.peek() ?: break
                if (next.frame > head) break
                latest = snapshots.poll()
            }
        }
        val decay = dt * 3
        if (latest != null) {
            for (channel in 0 until SCOPE_CHANNELS) levels[channel] = max(latest.levels[channel], levels[channel] - decay)
            scopes = latest.scopes
            if (latest.row != row || latest.pattern != pattern) {
                for (channel in 0 until SCOPE_CHANNELS) if (latest.noteMask and (1 shl channel) != 0) flashes[channel] = 1f
                if (latest.noteMask and (1 shl KICK_CHANNEL) != 0) beat = 1f
            }
            order = latest.order
            pattern = latest.pattern
            row = latest.row
        } else if (!audible()) {
            for (channel in 0 until SCOPE_CHANNELS) levels[channel] = max(0f, levels[channel] - decay)
        }
        for (channel in 0 until SCOPE_CHANNELS) flashes[channel] = max(0f, flashes[channel] - dt * 6)
        beat = max(0f, beat - dt * 4)
        energy += (levels.average().toFloat() - energy) * min(1f, dt * 8)
    }

    private fun softClip(value: Float): Float {
        val size = abs(value)
        if (size <= CLIP_KNEE) return value
        val bent = CLIP_KNEE + CLIP_ROOM * tanh((size - CLIP_KNEE) / CLIP_ROOM)
        return if (value < 0) -bent else bent
    }

    private fun renderLoop() {
        val music = FloatArray(CHUNK_FRAMES * 2)
        val rise = 1f / (RISE_SECONDS * sampleRate)
        var fade = 0f
        var rising = false
        while (!released) {
            val resting = !wanted && !swell && fade <= 0f
            if (resting) silent = true
            if (silenced || backgrounded || resting) {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.pause()
                synchronized(gate) {
                    if (!released && (silenced || backgrounded || (!wanted && !swell))) gate.wait(500)
                }
                continue
            }
            if (restart) {
                restart = false
                player.restart()
                fade = 0f
            }
            if (swell) {
                swell = false
                rising = true
            }
            val fall = 1f / (fadeSeconds * sampleRate)
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
            player.render(music, CHUNK_FRAMES)
            for (frame in 0 until CHUNK_FRAMES) {
                fade = if (wanted || rising) min(1f, fade + rise) else max(0f, fade - fall)
                if (fade >= 1f) rising = false
                val gain = MUSIC_GAIN * fade * fade
                music[frame * 2] = softClip(music[frame * 2] * gain) * OUTPUT_GAIN
                music[frame * 2 + 1] = softClip(music[frame * 2 + 1] * gain) * OUTPUT_GAIN
            }
            sfx.mix(music, CHUNK_FRAMES, SFX_GAIN * fade)
            for (index in music.indices) music[index] = music[index].coerceIn(-1f, 1f)
            track.write(music, 0, music.size, AudioTrack.WRITE_BLOCKING)
            renderedFrames += CHUNK_FRAMES
        }
        track.release()
    }
}
