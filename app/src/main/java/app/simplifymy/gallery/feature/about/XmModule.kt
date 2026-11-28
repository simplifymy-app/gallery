package app.simplifymy.gallery.feature.about

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal const val XM_KEY_OFF = 97
internal const val XM_CELL_BYTES = 5

internal class XmSample(
    val data: FloatArray,
    val loopStart: Int,
    val loopLength: Int,
    val pingPong: Boolean,
    val volume: Int,
    val fineTune: Int,
    val panning: Int,
    val relativeNote: Int,
)

internal class XmEnvelope(
    val ticks: IntArray,
    val values: IntArray,
    val sustainPoint: Int,
    val loopStartPoint: Int,
    val loopEndPoint: Int,
    val sustained: Boolean,
    val looped: Boolean,
)

internal class XmInstrument(
    val samples: List<XmSample>,
    val sampleForNote: ByteArray,
    val volumeEnvelope: XmEnvelope?,
    val panningEnvelope: XmEnvelope?,
    val vibratoType: Int,
    val vibratoSweep: Int,
    val vibratoDepth: Int,
    val vibratoRate: Int,
    val fadeout: Int,
) {
    fun sampleFor(note: Int): XmSample? = samples.getOrNull(sampleForNote.getOrElse(note - 1) { 0 }.toInt() and 0xFF)
}

internal class XmPattern(val rows: Int, val cells: ByteArray)

internal class XmModule(
    val name: String,
    val channels: Int,
    val speed: Int,
    val bpm: Int,
    val restart: Int,
    val linearPeriods: Boolean,
    val orders: IntArray,
    val patterns: List<XmPattern>,
    val instruments: List<XmInstrument>,
) {
    companion object {
        private const val SIGNATURE = "Extended Module: "

        fun parse(bytes: ByteArray): XmModule {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(buffer.text(SIGNATURE.length) == SIGNATURE) { "Not an XM module" }
            val name = buffer.text(20).trim()
            buffer.skip(1 + 20 + 2)
            val headerStart = buffer.position()
            val headerSize = buffer.int
            val songLength = buffer.u16()
            val restart = buffer.u16()
            val channels = buffer.u16()
            val patternCount = buffer.u16()
            val instrumentCount = buffer.u16()
            val flags = buffer.u16()
            val speed = buffer.u16()
            val bpm = buffer.u16()
            val orders = IntArray(songLength) { buffer.get(buffer.position() + it).toInt() and 0xFF }
            buffer.position(headerStart + headerSize)

            val patterns = List(patternCount) { readPattern(buffer, channels) }
            val instruments = List(instrumentCount) { readInstrument(buffer) }
            return XmModule(name, channels, speed, bpm, restart, flags and 1 != 0, orders, patterns, instruments)
        }

        private fun readPattern(buffer: ByteBuffer, channels: Int): XmPattern {
            val start = buffer.position()
            val headerLength = buffer.int
            buffer.skip(1)
            val rows = buffer.u16()
            val packedSize = buffer.u16()
            buffer.position(start + headerLength)
            val cells = ByteArray(rows * channels * XM_CELL_BYTES)
            if (packedSize == 0) return XmPattern(rows, cells)
            val end = buffer.position() + packedSize
            var at = 0
            while (buffer.position() < end && at < cells.size) {
                val first = buffer.get().toInt() and 0xFF
                if (first and 0x80 == 0) {
                    cells[at] = first.toByte()
                    for (field in 1 until XM_CELL_BYTES) cells[at + field] = buffer.get()
                } else {
                    for (field in 0 until XM_CELL_BYTES) {
                        if (first and (1 shl field) != 0) cells[at + field] = buffer.get()
                    }
                }
                at += XM_CELL_BYTES
            }
            buffer.position(end)
            return XmPattern(rows, cells)
        }

        private fun readInstrument(buffer: ByteBuffer): XmInstrument {
            val start = buffer.position()
            val size = buffer.int
            buffer.skip(22 + 1)
            val sampleCount = buffer.u16()
            if (sampleCount == 0) {
                buffer.position(start + size)
                return XmInstrument(emptyList(), ByteArray(96), null, null, 0, 0, 0, 0, 0)
            }
            val sampleHeaderSize = buffer.int
            val sampleForNote = ByteArray(96).also { buffer.get(it) }
            val volumePoints = IntArray(24) { buffer.u16() }
            val panningPoints = IntArray(24) { buffer.u16() }
            val volumeCount = buffer.u8()
            val panningCount = buffer.u8()
            val volumeSustain = buffer.u8()
            val volumeLoopStart = buffer.u8()
            val volumeLoopEnd = buffer.u8()
            val panningSustain = buffer.u8()
            val panningLoopStart = buffer.u8()
            val panningLoopEnd = buffer.u8()
            val volumeType = buffer.u8()
            val panningType = buffer.u8()
            val vibratoType = buffer.u8()
            val vibratoSweep = buffer.u8()
            val vibratoDepth = buffer.u8()
            val vibratoRate = buffer.u8()
            val fadeout = buffer.u16()
            buffer.position(start + size)

            class Header(val length: Int, val loopStart: Int, val loopLength: Int, val volume: Int, val fineTune: Int, val type: Int, val panning: Int, val relativeNote: Int)

            val headers = List(sampleCount) {
                val headerStart = buffer.position()
                val header = Header(buffer.int, buffer.int, buffer.int, buffer.u8(), buffer.get().toInt(), buffer.u8(), buffer.u8(), buffer.get().toInt())
                buffer.position(headerStart + sampleHeaderSize)
                header
            }
            val samples = headers.map { header ->
                val wide = header.type and 0x10 != 0
                val frames = if (wide) header.length / 2 else header.length
                val data = FloatArray(frames)
                var value = 0
                for (frame in 0 until frames) {
                    if (wide) {
                        value = (value + buffer.short).toShort().toInt()
                        data[frame] = value / 32768f
                    } else {
                        value = (value + buffer.get()).toByte().toInt()
                        data[frame] = value / 128f
                    }
                }
                val scale = if (wide) 2 else 1
                val loopStart = (header.loopStart / scale).coerceIn(0, frames)
                val loopLength = (header.loopLength / scale).coerceIn(0, frames - loopStart)
                val loopType = if (loopLength > 0) header.type and 3 else 0
                XmSample(
                    data = data,
                    loopStart = loopStart,
                    loopLength = if (loopType == 0) 0 else loopLength,
                    pingPong = loopType == 2,
                    volume = header.volume.coerceAtMost(64),
                    fineTune = header.fineTune,
                    panning = header.panning,
                    relativeNote = header.relativeNote,
                )
            }
            return XmInstrument(
                samples = samples,
                sampleForNote = sampleForNote,
                volumeEnvelope = envelope(volumePoints, volumeCount, volumeSustain, volumeLoopStart, volumeLoopEnd, volumeType),
                panningEnvelope = envelope(panningPoints, panningCount, panningSustain, panningLoopStart, panningLoopEnd, panningType),
                vibratoType = vibratoType,
                vibratoSweep = vibratoSweep,
                vibratoDepth = vibratoDepth,
                vibratoRate = vibratoRate,
                fadeout = fadeout,
            )
        }

        private fun envelope(points: IntArray, count: Int, sustain: Int, loopStart: Int, loopEnd: Int, type: Int): XmEnvelope? {
            val used = count.coerceAtMost(12)
            if (type and 1 == 0 || used == 0) return null
            return XmEnvelope(
                ticks = IntArray(used) { points[it * 2] },
                values = IntArray(used) { points[it * 2 + 1].coerceAtMost(64) },
                sustainPoint = sustain.coerceAtMost(used - 1),
                loopStartPoint = loopStart.coerceAtMost(used - 1),
                loopEndPoint = loopEnd.coerceAtMost(used - 1),
                sustained = type and 2 != 0,
                looped = type and 4 != 0,
            )
        }

        private fun ByteBuffer.u8(): Int = get().toInt() and 0xFF
        private fun ByteBuffer.u16(): Int = short.toInt() and 0xFFFF
        private fun ByteBuffer.skip(count: Int) { position(position() + count) }
        private fun ByteBuffer.text(length: Int): String {
            val raw = ByteArray(length).also { get(it) }
            return String(raw, Charsets.ISO_8859_1).substringBefore('\u0000')
        }
    }
}
