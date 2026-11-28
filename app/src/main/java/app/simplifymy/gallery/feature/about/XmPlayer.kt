package app.simplifymy.gallery.feature.about

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val GAIN_RAMP = 1f / 48f
private const val FADEOUT_FULL = 32768
private const val SCOPE_STRIDE = 4
private const val EMPTY_PATTERN_ROWS = 64

private const val FX_ARPEGGIO = 0
private const val FX_PORTA_UP = 1
private const val FX_PORTA_DOWN = 2
private const val FX_TONE_PORTA = 3
private const val FX_VIBRATO = 4
private const val FX_TONE_PORTA_SLIDE = 5
private const val FX_VIBRATO_SLIDE = 6
private const val FX_PANNING = 8
private const val FX_OFFSET = 9
private const val FX_VOLUME_SLIDE = 10
private const val FX_JUMP = 11
private const val FX_VOLUME = 12
private const val FX_BREAK = 13
private const val FX_EXTENDED = 14
private const val FX_SPEED = 15
private const val FX_GLOBAL_VOLUME = 16
private const val FX_GLOBAL_SLIDE = 17
private const val FX_KEY_OFF = 20
private const val FX_ENVELOPE_POSITION = 21
private const val FX_PAN_SLIDE = 25
private const val FX_MULTI_RETRIG = 27

private const val EX_FINE_UP = 1
private const val EX_FINE_DOWN = 2
private const val EX_RETRIG = 9
private const val EX_FINE_VOLUME_UP = 10
private const val EX_FINE_VOLUME_DOWN = 11
private const val EX_CUT = 12
private const val EX_DELAY = 13

internal class XmPlayer(val module: XmModule, private val sampleRate: Int) {

    private class Channel(val index: Int) {
        var instrument: XmInstrument? = null
        var sample: XmSample? = null
        var key = 0
        var period = 0f
        var targetPeriod = 0f
        var volume = 0
        var panning = 128
        var keyOn = false
        var fadeout = FADEOUT_FULL
        var volumeEnvelopeTick = 0
        var panningEnvelopeTick = 0
        var autoVibratoPosition = 0
        var autoVibratoAmp = 0f
        var vibratoPosition = 0
        var vibratoSpeed = 0
        var vibratoDepth = 0
        var vibratoOffset = 0f
        var arpeggioOffset = 0

        var portaUp = 0
        var portaDown = 0
        var tonePorta = 0
        var volumeSlide = 0
        var panSlide = 0
        var globalSlide = 0
        var sampleOffset = 0
        var retrig = 0
        var fineUp = 0
        var fineDown = 0
        var fineVolumeUp = 0
        var fineVolumeDown = 0

        var note = 0
        var instrumentNumber = 0
        var volumeColumn = 0
        var effect = 0
        var parameter = 0

        var playing = false
        var position = 0.0
        var step = 0.0
        var forward = true
        var leftGain = 0f
        var rightGain = 0f
        var leftTarget = 0f
        var rightTarget = 0f
        var power = 0f
        var scopeFill = 0
    }

    private val channels = Array(module.channels) { Channel(it) }
    private val linear = module.linearPeriods

    val levels = FloatArray(module.channels)
    val scopes = FloatArray(SCOPE_CHANNELS * SCOPE_WIDTH)
    var order = 0
        private set
    var row = 0
        private set
    var pattern = 0
        private set
    var bpm = module.bpm
        private set
    var noteMask = 0
        private set
    var onTick: (() -> Unit)? = null

    private var speed = module.speed
    private var globalVolume = 64
    private var tick = 0
    private var nextOrder = 0
    private var nextRow = 0
    private var jumpOrder = -1
    private var jumpRow = -1
    private var framesLeft = 0
    private var tickFrames = 1

    fun restart() {
        for (index in channels.indices) channels[index] = Channel(index)
        speed = module.speed
        bpm = module.bpm
        globalVolume = 64
        tick = 0
        nextOrder = 0
        nextRow = 0
        jumpOrder = -1
        jumpRow = -1
        framesLeft = 0
        order = 0
        row = 0
        noteMask = 0
        levels.fill(0f)
        scopes.fill(0f)
    }

    fun render(out: FloatArray, frames: Int) {
        out.fill(0f, 0, frames * 2)
        var done = 0
        while (done < frames) {
            if (framesLeft == 0) {
                measureLevels()
                advance()
                tickFrames = (sampleRate * 2.5f / bpm).toInt().coerceAtLeast(1)
                framesLeft = tickFrames
                onTick?.invoke()
                scopes.fill(0f)
                for (channel in channels) channel.scopeFill = 0
            }
            val count = min(framesLeft, frames - done)
            for (channel in channels) mix(channel, out, done, count)
            done += count
            framesLeft -= count
        }
    }

    private fun measureLevels() {
        for (channel in channels) {
            val rms = sqrt(channel.power / tickFrames)
            levels[channel.index] = min(1f, sqrt(rms) * 1.6f)
            channel.power = 0f
        }
    }

    private fun advance() {
        if (tick == 0) readRow() else for (channel in channels) tickEffects(channel)
        for (channel in channels) update(channel)
        tick++
        if (tick >= speed) {
            tick = 0
            stepRow()
        }
    }

    private fun stepRow() {
        if (jumpOrder >= 0 || jumpRow >= 0) {
            nextOrder = if (jumpOrder >= 0) jumpOrder else nextOrder + 1
            nextRow = jumpRow.coerceAtLeast(0)
            jumpOrder = -1
            jumpRow = -1
        } else {
            nextRow++
            if (nextRow >= rowsOf(nextOrder)) {
                nextRow = 0
                nextOrder++
            }
        }
        if (nextOrder >= module.orders.size) nextOrder = module.restart.takeIf { it < module.orders.size } ?: 0
        if (nextRow >= rowsOf(nextOrder)) nextRow = 0
    }

    private fun patternAt(orderIndex: Int): XmPattern? = module.patterns.getOrNull(module.orders.getOrElse(orderIndex) { 0 })

    private fun rowsOf(orderIndex: Int): Int = patternAt(orderIndex)?.rows ?: EMPTY_PATTERN_ROWS

    private fun readRow() {
        order = nextOrder
        row = nextRow
        pattern = module.orders.getOrElse(order) { 0 }
        noteMask = 0
        val cells = patternAt(order)?.cells
        for (channel in channels) {
            val at = (row * module.channels + channel.index) * XM_CELL_BYTES
            if (cells == null || at + XM_CELL_BYTES > cells.size) {
                channel.note = 0
                channel.instrumentNumber = 0
                channel.volumeColumn = 0
                channel.effect = 0
                channel.parameter = 0
            } else {
                channel.note = cells[at].toInt() and 0xFF
                channel.instrumentNumber = cells[at + 1].toInt() and 0xFF
                channel.volumeColumn = cells[at + 2].toInt() and 0xFF
                channel.effect = cells[at + 3].toInt() and 0xFF
                channel.parameter = cells[at + 4].toInt() and 0xFF
            }
            channel.vibratoOffset = 0f
            channel.arpeggioOffset = 0
            if (channel.instrumentNumber > 0) channel.instrument = module.instruments.getOrNull(channel.instrumentNumber - 1)
            val delayed = channel.effect == FX_EXTENDED && channel.parameter shr 4 == EX_DELAY && channel.parameter and 15 > 0
            if (!delayed) {
                trigger(channel)
                volumeColumnOnRow(channel)
            }
            effectOnRow(channel)
        }
    }

    private fun trigger(channel: Channel) {
        val note = channel.note
        val glide = channel.effect == FX_TONE_PORTA || channel.effect == FX_TONE_PORTA_SLIDE || channel.volumeColumn shr 4 == 0xF
        if (note == XM_KEY_OFF) {
            keyOff(channel)
        } else if (note in 1 until XM_KEY_OFF) {
            val current = channel.sample
            if (glide && channel.playing && current != null) {
                channel.targetPeriod = periodOf(note - 1 + current.relativeNote, current.fineTune)
            } else {
                val sample = channel.instrument?.sampleFor(note)
                if (sample == null || sample.data.isEmpty()) {
                    channel.playing = false
                } else {
                    channel.sample = sample
                    channel.key = note - 1 + sample.relativeNote
                    channel.period = periodOf(channel.key, sample.fineTune)
                    channel.targetPeriod = channel.period
                    channel.vibratoPosition = 0
                    start(channel, if (channel.effect == FX_OFFSET) channel.sampleOffset * 256 else 0)
                    noteMask = noteMask or (1 shl channel.index)
                }
            }
        }
        val sample = channel.sample
        if (channel.instrumentNumber > 0 && sample != null && note != XM_KEY_OFF) {
            channel.volume = sample.volume
            channel.panning = sample.panning
            channel.keyOn = true
            channel.fadeout = FADEOUT_FULL
            channel.volumeEnvelopeTick = 0
            channel.panningEnvelopeTick = 0
            channel.autoVibratoPosition = 0
            channel.autoVibratoAmp = 0f
        }
    }

    private fun start(channel: Channel, offset: Int) {
        val sample = channel.sample ?: return
        channel.position = offset.toDouble()
        channel.forward = true
        channel.playing = offset < sample.data.size
        channel.leftGain = 0f
        channel.rightGain = 0f
    }

    private fun keyOff(channel: Channel) {
        channel.keyOn = false
        if (channel.instrument?.volumeEnvelope == null) channel.volume = 0
    }

    private fun volumeColumnOnRow(channel: Channel) {
        val value = channel.volumeColumn
        val low = value and 15
        when (value shr 4) {
            in 1..5 -> channel.volume = (value - 0x10).coerceAtMost(64)
            8 -> slideVolume(channel, -low)
            9 -> slideVolume(channel, low)
            0xA -> if (low > 0) channel.vibratoSpeed = low
            0xB -> if (low > 0) channel.vibratoDepth = low
            0xC -> channel.panning = low * 17
            0xF -> if (low > 0) channel.tonePorta = low * 16
        }
    }

    private fun volumeColumnOnTick(channel: Channel) {
        val low = channel.volumeColumn and 15
        when (channel.volumeColumn shr 4) {
            6 -> slideVolume(channel, -low)
            7 -> slideVolume(channel, low)
            0xB -> vibrato(channel)
            0xD -> channel.panning = (channel.panning - low).coerceAtLeast(0)
            0xE -> channel.panning = (channel.panning + low).coerceAtMost(255)
            0xF -> tonePorta(channel)
        }
    }

    private fun effectOnRow(channel: Channel) {
        val parameter = channel.parameter
        val high = parameter shr 4
        val low = parameter and 15
        when (channel.effect) {
            FX_PORTA_UP -> if (parameter > 0) channel.portaUp = parameter
            FX_PORTA_DOWN -> if (parameter > 0) channel.portaDown = parameter
            FX_TONE_PORTA -> if (parameter > 0) channel.tonePorta = parameter
            FX_VIBRATO -> {
                if (high > 0) channel.vibratoSpeed = high
                if (low > 0) channel.vibratoDepth = low
            }
            FX_TONE_PORTA_SLIDE, FX_VIBRATO_SLIDE, FX_VOLUME_SLIDE -> if (parameter > 0) channel.volumeSlide = parameter
            FX_PANNING -> channel.panning = parameter
            FX_OFFSET -> if (parameter > 0) {
                channel.sampleOffset = parameter
                if (channel.note in 1 until XM_KEY_OFF && channel.playing) start(channel, parameter * 256)
            }
            FX_JUMP -> {
                jumpOrder = parameter
                jumpRow = 0
            }
            FX_VOLUME -> channel.volume = parameter.coerceAtMost(64)
            FX_BREAK -> jumpRow = high * 10 + low
            FX_EXTENDED -> extendedOnRow(channel, high, low)
            FX_SPEED -> if (parameter in 1..31) speed = parameter else if (parameter >= 32) bpm = parameter
            FX_GLOBAL_VOLUME -> globalVolume = parameter.coerceAtMost(64)
            FX_GLOBAL_SLIDE -> if (parameter > 0) channel.globalSlide = parameter
            FX_KEY_OFF -> if (parameter == 0) keyOff(channel)
            FX_ENVELOPE_POSITION -> {
                channel.volumeEnvelopeTick = parameter
                channel.panningEnvelopeTick = parameter
            }
            FX_PAN_SLIDE -> if (parameter > 0) channel.panSlide = parameter
            FX_MULTI_RETRIG -> if (parameter > 0) channel.retrig = parameter
        }
    }

    private fun extendedOnRow(channel: Channel, command: Int, value: Int) {
        when (command) {
            EX_FINE_UP -> {
                if (value > 0) channel.fineUp = value
                slidePeriod(channel, -channel.fineUp * 4f)
            }
            EX_FINE_DOWN -> {
                if (value > 0) channel.fineDown = value
                slidePeriod(channel, channel.fineDown * 4f)
            }
            EX_FINE_VOLUME_UP -> {
                if (value > 0) channel.fineVolumeUp = value
                slideVolume(channel, channel.fineVolumeUp)
            }
            EX_FINE_VOLUME_DOWN -> {
                if (value > 0) channel.fineVolumeDown = value
                slideVolume(channel, -channel.fineVolumeDown)
            }
            EX_CUT -> if (value == 0) channel.volume = 0
        }
    }

    private fun tickEffects(channel: Channel) {
        channel.vibratoOffset = 0f
        channel.arpeggioOffset = 0
        volumeColumnOnTick(channel)
        val parameter = channel.parameter
        val high = parameter shr 4
        val low = parameter and 15
        when (channel.effect) {
            FX_ARPEGGIO -> if (parameter > 0) channel.arpeggioOffset = when (tick % 3) {
                1 -> high
                2 -> low
                else -> 0
            }
            FX_PORTA_UP -> slidePeriod(channel, -channel.portaUp * 4f)
            FX_PORTA_DOWN -> slidePeriod(channel, channel.portaDown * 4f)
            FX_TONE_PORTA -> tonePorta(channel)
            FX_VIBRATO -> vibrato(channel)
            FX_TONE_PORTA_SLIDE -> {
                tonePorta(channel)
                slideVolume(channel, slideAmount(channel.volumeSlide))
            }
            FX_VIBRATO_SLIDE -> {
                vibrato(channel)
                slideVolume(channel, slideAmount(channel.volumeSlide))
            }
            FX_VOLUME_SLIDE -> slideVolume(channel, slideAmount(channel.volumeSlide))
            FX_EXTENDED -> when (high) {
                EX_RETRIG -> if (low > 0 && tick % low == 0) start(channel, 0)
                EX_CUT -> if (tick == low) channel.volume = 0
                EX_DELAY -> if (tick == low) {
                    trigger(channel)
                    volumeColumnOnRow(channel)
                }
            }
            FX_GLOBAL_SLIDE -> globalVolume = (globalVolume + slideAmount(channel.globalSlide)).coerceIn(0, 64)
            FX_KEY_OFF -> if (tick == parameter) keyOff(channel)
            FX_PAN_SLIDE -> channel.panning = (channel.panning + slideAmount(channel.panSlide)).coerceIn(0, 255)
            FX_MULTI_RETRIG -> multiRetrig(channel)
        }
    }

    private fun slideAmount(memory: Int): Int = if (memory shr 4 > 0) memory shr 4 else -(memory and 15)

    private fun slideVolume(channel: Channel, amount: Int) {
        channel.volume = (channel.volume + amount).coerceIn(0, 64)
    }

    private fun slidePeriod(channel: Channel, amount: Float) {
        channel.period = (channel.period + amount).coerceIn(1f, 32000f)
    }

    private fun tonePorta(channel: Channel) {
        val distance = channel.targetPeriod - channel.period
        val stride = channel.tonePorta * 4f
        channel.period = if (abs(distance) <= stride) channel.targetPeriod else channel.period + if (distance > 0) stride else -stride
    }

    private fun vibrato(channel: Channel) {
        channel.vibratoOffset = sin(channel.vibratoPosition * 2 * PI / 64).toFloat() * channel.vibratoDepth * 8f
        channel.vibratoPosition = (channel.vibratoPosition + channel.vibratoSpeed) and 63
    }

    private fun multiRetrig(channel: Channel) {
        val interval = channel.retrig and 15
        if (interval == 0 || tick % interval != 0) return
        val volume = channel.volume
        channel.volume = when (channel.retrig shr 4) {
            1 -> volume - 1
            2 -> volume - 2
            3 -> volume - 4
            4 -> volume - 8
            5 -> volume - 16
            6 -> volume * 2 / 3
            7 -> volume / 2
            9 -> volume + 1
            10 -> volume + 2
            11 -> volume + 4
            12 -> volume + 8
            13 -> volume + 16
            14 -> volume * 3 / 2
            15 -> volume * 2
            else -> volume
        }.coerceIn(0, 64)
        start(channel, 0)
    }

    private fun periodOf(key: Int, fineTune: Int): Float =
        if (linear) 7680f - key * 64f - fineTune / 2f else 1712f * 2f.pow((48f - key - fineTune / 128f) / 12f)

    private fun frequencyOf(period: Float): Float =
        if (linear) 8363f * 2f.pow((4608f - period) / 768f) else 8363f * 1712f / period

    private fun update(channel: Channel) {
        val instrument = channel.instrument
        var level = channel.volume / 64f * (globalVolume / 64f)
        var panning = channel.panning

        instrument?.volumeEnvelope?.let { envelope ->
            level *= valueAt(envelope, channel.volumeEnvelopeTick) / 64f
            channel.volumeEnvelopeTick = advance(envelope, channel.volumeEnvelopeTick, channel.keyOn)
        }
        instrument?.panningEnvelope?.let { envelope ->
            val shift = valueAt(envelope, channel.panningEnvelopeTick) - 32f
            panning = (panning + shift * (128 - abs(panning - 128)) / 32f).toInt().coerceIn(0, 255)
            channel.panningEnvelopeTick = advance(envelope, channel.panningEnvelopeTick, channel.keyOn)
        }
        if (!channel.keyOn && instrument != null) {
            level *= channel.fadeout / FADEOUT_FULL.toFloat()
            channel.fadeout = (channel.fadeout - instrument.fadeout).coerceAtLeast(0)
        }

        var period = channel.period + channel.vibratoOffset
        if (channel.arpeggioOffset != 0) {
            period = if (linear) period - channel.arpeggioOffset * 64f else period * 2f.pow(-channel.arpeggioOffset / 12f)
        }
        if (instrument != null && instrument.vibratoDepth > 0) period += autoVibrato(channel, instrument)

        channel.step = frequencyOf(period.coerceAtLeast(1f)).toDouble() / sampleRate
        channel.leftTarget = level * sqrt((255 - panning) / 255f)
        channel.rightTarget = level * sqrt(panning / 255f)
    }

    private fun autoVibrato(channel: Channel, instrument: XmInstrument): Float {
        val full = instrument.vibratoDepth * 256f
        if (instrument.vibratoSweep == 0) channel.autoVibratoAmp = full
        else if (channel.keyOn) channel.autoVibratoAmp = min(full, channel.autoVibratoAmp + full / instrument.vibratoSweep)
        channel.autoVibratoPosition = (channel.autoVibratoPosition + instrument.vibratoRate) and 255
        val position = channel.autoVibratoPosition
        val wave = when (instrument.vibratoType) {
            1 -> if (position < 128) 64f else -64f
            2 -> 64f - position / 2f
            3 -> position / 2f - 64f
            else -> sin(position * 2 * PI / 256).toFloat() * 64f
        }
        return wave * channel.autoVibratoAmp / 16384f
    }

    private fun valueAt(envelope: XmEnvelope, tick: Int): Float {
        val ticks = envelope.ticks
        val values = envelope.values
        val last = ticks.size - 1
        if (tick >= ticks[last]) return values[last].toFloat()
        var point = 0
        while (point < last - 1 && tick >= ticks[point + 1]) point++
        val span = ticks[point + 1] - ticks[point]
        if (span <= 0) return values[point].toFloat()
        return values[point] + (values[point + 1] - values[point]) * (tick - ticks[point]) / span.toFloat()
    }

    private fun advance(envelope: XmEnvelope, tick: Int, keyOn: Boolean): Int {
        val ticks = envelope.ticks
        if (envelope.sustained && keyOn && tick == ticks[envelope.sustainPoint]) return tick
        val next = tick + 1
        if (envelope.looped && next >= ticks[envelope.loopEndPoint]) {
            val heldOpen = envelope.sustained && !keyOn && envelope.loopEndPoint == envelope.sustainPoint
            if (!heldOpen) return ticks[envelope.loopStartPoint]
        }
        return min(next, ticks[ticks.size - 1])
    }

    private fun mix(channel: Channel, out: FloatArray, offset: Int, count: Int) {
        val sample = channel.sample
        if (!channel.playing || sample == null) return
        val data = sample.data
        val looped = sample.loopLength > 0
        val loopStart = sample.loopStart
        val loopLength = sample.loopLength
        val end = if (looped) loopStart + loopLength else data.size
        val step = channel.step
        val scoped = channel.index < SCOPE_CHANNELS
        var position = channel.position
        var forward = channel.forward
        var left = channel.leftGain
        var right = channel.rightGain
        var power = channel.power
        var frame = 0
        while (frame < count) {
            val index = position.toInt()
            val fraction = (position - index).toFloat()
            val following = if (index + 1 < end) index + 1 else if (looped && !sample.pingPong) loopStart else index
            val value = data[index] + (data[following] - data[index]) * fraction
            left += (channel.leftTarget - left) * GAIN_RAMP
            right += (channel.rightTarget - right) * GAIN_RAMP
            val at = (offset + frame) * 2
            out[at] += value * left
            out[at + 1] += value * right
            val heard = value * (left + right) * 0.7071f
            power += heard * heard
            if (scoped && channel.scopeFill < SCOPE_WIDTH * SCOPE_STRIDE) {
                if (channel.scopeFill % SCOPE_STRIDE == 0) scopes[channel.index * SCOPE_WIDTH + channel.scopeFill / SCOPE_STRIDE] = heard
                channel.scopeFill++
            }
            frame++
            if (forward) {
                position += step
                if (position >= end) {
                    if (!looped) {
                        channel.playing = false
                        break
                    }
                    if (sample.pingPong) {
                        position = end - (position - end) - 1e-6
                        if (position < loopStart) position = loopStart.toDouble()
                        forward = false
                    } else {
                        position = loopStart + (position - end) % loopLength
                    }
                }
            } else {
                position -= step
                if (position < loopStart) {
                    position = min(loopStart + (loopStart - position), end - 1e-6)
                    forward = true
                }
            }
        }
        channel.position = position
        channel.forward = forward
        channel.leftGain = left
        channel.rightGain = right
        channel.power = power
    }
}
