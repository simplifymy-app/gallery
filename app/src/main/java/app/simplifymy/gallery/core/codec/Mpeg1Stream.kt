package app.simplifymy.gallery.core.codec

internal const val PACK_HEADER_LENGTH = 12
internal const val PACKET_HEADER_LENGTH = 6

private const val START_CODE_LENGTH = 4
private const val TIMESTAMP_LENGTH = 5
private const val CLOCK_TICKS_PER_9_US = 100
private const val PACK_ID = 0xBA
private const val SYSTEM_HEADER_ID = 0xBB
private const val STUFFING = 0xFF
private val AUDIO_IDS = 0xC0..0xDF
private val VIDEO_IDS = 0xE0..0xEF

internal enum class Mpeg1Unit { Pack, Audio, Video, Other, Unknown }

internal class Mpeg1Payload(val start: Int, val timeUs: Long?)

internal class Mpeg1Clock(val position: Int, val timeUs: Long)

internal fun ByteArray.mpeg1UnitAt(position: Int): Mpeg1Unit {
    if (this[position].toInt() != 0 || this[position + 1].toInt() != 0 || this[position + 2].toInt() != 1) return Mpeg1Unit.Unknown
    return when (val id = unsigned(position + 3)) {
        PACK_ID -> Mpeg1Unit.Pack
        in AUDIO_IDS -> Mpeg1Unit.Audio
        in VIDEO_IDS -> Mpeg1Unit.Video
        else -> if (id >= SYSTEM_HEADER_ID) Mpeg1Unit.Other else Mpeg1Unit.Unknown
    }
}

internal fun ByteArray.mpeg1PacketLength(position: Int): Int = unsigned(position + 4) shl 8 or unsigned(position + 5)

internal fun ByteArray.mpeg1PackTimeUs(position: Int): Long? =
    if (unsigned(position + 4) shr 4 == 2) timestampUs(position + START_CODE_LENGTH) else null

internal fun ByteArray.mpeg1Payload(start: Int, end: Int): Mpeg1Payload {
    var position = start
    while (position < end && unsigned(position) == STUFFING) position++
    if (position < end && unsigned(position) shr 6 == 1) position += 2
    if (position >= end) return Mpeg1Payload(end, null)
    val timestamps = when (unsigned(position) shr 4) {
        2 -> 1
        3 -> 2
        else -> return Mpeg1Payload(position + 1, null)
    }
    val payload = position + timestamps * TIMESTAMP_LENGTH
    return if (payload > end) Mpeg1Payload(end, null) else Mpeg1Payload(payload, timestampUs(position))
}

internal fun ByteArray.mpeg1Clocks(length: Int): Sequence<Mpeg1Clock> =
    (0..length - PACK_HEADER_LENGTH).asSequence()
        .filter { mpeg1UnitAt(it) == Mpeg1Unit.Pack }
        .mapNotNull { position -> mpeg1PackTimeUs(position)?.let { Mpeg1Clock(position, it) } }

internal fun ByteArray.mpeg1PresentationTimes(length: Int): Sequence<Long> =
    (0..length - PACKET_HEADER_LENGTH).asSequence()
        .filter { mpeg1UnitAt(it).let { unit -> unit == Mpeg1Unit.Audio || unit == Mpeg1Unit.Video } }
        .mapNotNull { mpeg1Payload(it + PACKET_HEADER_LENGTH, length).timeUs }

private fun ByteArray.timestampUs(position: Int): Long? {
    val high = unsigned(position)
    val middle = unsigned(position + 1) shl 8 or unsigned(position + 2)
    val low = unsigned(position + 3) shl 8 or unsigned(position + 4)
    if (high and middle and low and 1 == 0) return null
    val ticks = (high shr 1 and 7).toLong() shl 30 or ((middle shr 1).toLong() shl 15) or (low shr 1).toLong()
    return ticks * CLOCK_TICKS_PER_9_US / 9
}

private fun ByteArray.unsigned(position: Int): Int = this[position].toInt() and 0xFF
