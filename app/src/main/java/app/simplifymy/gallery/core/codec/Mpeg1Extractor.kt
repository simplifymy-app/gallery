package app.simplifymy.gallery.core.codec

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.BinarySearchSeeker
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.ts.ElementaryStreamReader
import androidx.media3.extractor.ts.H262Reader
import androidx.media3.extractor.ts.MpegAudioReader
import androidx.media3.extractor.ts.TsPayloadReader
import kotlin.math.min

@OptIn(UnstableApi::class)
internal class Mpeg1Extractor : Extractor {

    private val header = ByteArray(PACK_HEADER_LENGTH)
    private val packet = ParsableByteArray()
    private lateinit var output: ExtractorOutput
    private var video: Track? = null
    private var audio: Track? = null
    private var lastTrackPosition = 0L
    private var tracksEnded = false
    private var start: StreamStart? = null
    private var seekMapSent = false
    private var seeker: BinarySearchSeeker? = null

    override fun sniff(input: ExtractorInput): Boolean {
        input.peekFully(header, 0, PACK_HEADER_LENGTH)
        return header.mpeg1UnitAt(0) == Mpeg1Unit.Pack && header.mpeg1PackTimeUs(0) != null
    }

    override fun init(output: ExtractorOutput) {
        this.output = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val start = start ?: return readStart(input, seekPosition)
        if (!seekMapSent) return readDuration(input, seekPosition, start)
        seeker?.takeIf { it.isSeeking }?.let { return it.handlePendingSeek(input, seekPosition) }
        if (!tracksEnded && input.position > trackSearchEnd()) endTracks()
        return readUnit(input, start)
    }

    override fun seek(position: Long, timeUs: Long) {
        listOfNotNull(video, audio).forEach(Track::reset)
        seeker?.setSeekTargetUs(timeUs)
    }

    override fun release() = Unit

    private fun readStart(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (input.position != 0L) return seekTo(0L, seekPosition)
        val head = input.peekWindow(TIMING_WINDOW)
        start = StreamStart(
            clockUs = head.mpeg1Clocks(head.size).firstOrNull()?.timeUs ?: 0L,
            presentationUs = head.mpeg1PresentationTimes(head.size).firstOrNull() ?: 0L,
        )
        return Extractor.RESULT_CONTINUE
    }

    private fun readDuration(input: ExtractorInput, seekPosition: PositionHolder, start: StreamStart): Int {
        if (input.length == C.LENGTH_UNSET.toLong()) {
            sendSeekMap(SeekMap.Unseekable(C.TIME_UNSET))
            return Extractor.RESULT_CONTINUE
        }
        val tailPosition = (input.length - TIMING_WINDOW).coerceAtLeast(0L)
        if (input.position != tailPosition) return seekTo(tailPosition, seekPosition)
        val tail = input.peekWindow(TIMING_WINDOW)
        val durationUs = (tail.mpeg1PresentationTimes(tail.size).maxOrNull() ?: 0L) - start.presentationUs
        if (durationUs > 0) {
            val byClock = Mpeg1Seeker(start.clockUs, durationUs, input.length)
            seeker = byClock
            sendSeekMap(byClock.seekMap)
        } else {
            sendSeekMap(SeekMap.Unseekable(C.TIME_UNSET))
        }
        return if (tailPosition == 0L) Extractor.RESULT_CONTINUE else seekTo(0L, seekPosition)
    }

    private fun sendSeekMap(seekMap: SeekMap) {
        output.seekMap(seekMap)
        seekMapSent = true
    }

    private fun readUnit(input: ExtractorInput, start: StreamStart): Int {
        if (input.available() < PACKET_HEADER_LENGTH) return finish()
        input.resetPeekPosition()
        if (!input.peekFully(header, 0, PACKET_HEADER_LENGTH, true)) return finish()
        when (val unit = header.mpeg1UnitAt(0)) {
            Mpeg1Unit.Unknown -> input.skipFully(1)
            Mpeg1Unit.Pack -> input.skipFully(min(PACK_HEADER_LENGTH, input.available()))
            else -> {
                val length = header.mpeg1PacketLength(0)
                input.skipFully(PACKET_HEADER_LENGTH)
                val size = min(length, input.available())
                if (isWanted(unit)) readPacket(input, size, unit, start) else input.skipFully(size)
            }
        }
        return Extractor.RESULT_CONTINUE
    }

    private fun isWanted(unit: Mpeg1Unit): Boolean = when (unit) {
        Mpeg1Unit.Video -> video != null || !tracksEnded
        Mpeg1Unit.Audio -> audio != null || !tracksEnded
        else -> false
    }

    private fun readPacket(input: ExtractorInput, size: Int, unit: Mpeg1Unit, start: StreamStart) {
        val position = input.position
        packet.reset(size)
        input.readFully(packet.data, 0, size)
        val payload = packet.data.mpeg1Payload(0, size)
        packet.position = min(payload.start, size)
        val track = (if (unit == Mpeg1Unit.Video) videoTrack(position) else audioTrack(position)) ?: return
        track.consume(packet, payload.timeUs?.minus(start.presentationUs))
    }

    private fun videoTrack(position: Long): Track? = video ?: when (packet.data.mpegVideoIn(packet.position, packet.limit())) {
        MpegVideo.Mpeg1 -> newTrack(Mpeg1VideoReader(), VIDEO_TRACK, position)
        MpegVideo.Mpeg2 -> newTrack(H262Reader(MimeTypes.VIDEO_PS), VIDEO_TRACK, position)
        null -> null
    }.also { video = it }

    private fun audioTrack(position: Long): Track =
        audio ?: newTrack(MpegAudioReader(MimeTypes.VIDEO_PS), AUDIO_TRACK, position).also { audio = it }

    private fun newTrack(reader: ElementaryStreamReader, id: Int, position: Long): Track {
        reader.createTracks(output, TsPayloadReader.TrackIdGenerator(id, 1))
        lastTrackPosition = position
        return Track(reader)
    }

    private fun trackSearchEnd(): Long =
        if (video != null && audio != null) lastTrackPosition else TRACK_SEARCH_LENGTH

    private fun endTracks() {
        output.endTracks()
        tracksEnded = true
    }

    private fun finish(): Int {
        listOfNotNull(video, audio).forEach(Track::finish)
        if (!tracksEnded) endTracks()
        return Extractor.RESULT_END_OF_INPUT
    }

    private fun seekTo(position: Long, holder: PositionHolder): Int {
        holder.position = position
        return Extractor.RESULT_SEEK
    }
}

private class StreamStart(val clockUs: Long, val presentationUs: Long)

@OptIn(UnstableApi::class)
private class Track(private val reader: ElementaryStreamReader) {

    private var timed = false

    fun consume(data: ParsableByteArray, timeUs: Long?) {
        if (timeUs != null) {
            timed = true
            reader.packetStarted(timeUs, TsPayloadReader.FLAG_DATA_ALIGNMENT_INDICATOR)
        }
        if (!timed) return
        reader.consume(data)
        reader.packetFinished(false)
    }

    fun finish() {
        if (timed) reader.packetFinished(true)
    }

    fun reset() {
        timed = false
        reader.seek()
    }
}

@OptIn(UnstableApi::class)
private class Mpeg1Seeker(startUs: Long, durationUs: Long, length: Long) : BinarySearchSeeker(
    DefaultSeekTimestampConverter(),
    ClockSearch(startUs),
    durationUs,
    0L,
    durationUs + 1,
    0L,
    length,
    APPROXIMATE_FRAME_BYTES,
    MINIMUM_SEARCH_RANGE,
) {

    private class ClockSearch(private val startUs: Long) : TimestampSeeker {

        override fun searchForTimestamp(input: ExtractorInput, targetTimestamp: Long): TimestampSearchResult {
            val position = input.position
            val window = input.peekWindow(SEARCH_WINDOW)
            var last: Mpeg1Clock? = null
            for (clock in window.mpeg1Clocks(window.size)) {
                val timeUs = clock.timeUs - startUs
                if (timeUs > targetTimestamp) {
                    val before = last ?: return TimestampSearchResult.overestimatedResult(timeUs, position)
                    return TimestampSearchResult.targetFoundResult(position + before.position)
                }
                if (timeUs + SEEK_TOLERANCE_US > targetTimestamp) {
                    return TimestampSearchResult.targetFoundResult(position + clock.position)
                }
                last = clock
            }
            return last?.let {
                TimestampSearchResult.underestimatedResult(
                    it.timeUs - startUs,
                    position + it.position + PACK_HEADER_LENGTH,
                )
            } ?: TimestampSearchResult.NO_TIMESTAMP_IN_RANGE_RESULT
        }
    }
}

@OptIn(UnstableApi::class)
private fun ExtractorInput.available(): Int =
    if (length == C.LENGTH_UNSET.toLong()) Int.MAX_VALUE else (length - position).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

@OptIn(UnstableApi::class)
private fun ExtractorInput.peekWindow(limit: Int): ByteArray {
    resetPeekPosition()
    val window = ByteArray(min(limit, available()))
    var filled = 0
    while (filled < window.size) {
        val count = peek(window, filled, window.size - filled)
        if (count == C.RESULT_END_OF_INPUT) break
        filled += count
    }
    resetPeekPosition()
    return if (filled == window.size) window else window.copyOf(filled)
}

private const val VIDEO_TRACK = 0xE0
private const val AUDIO_TRACK = 0xC0
private const val TRACK_SEARCH_LENGTH = 1024L * 1024
private const val TIMING_WINDOW = 128 * 1024
private const val SEARCH_WINDOW = 20_000
private const val SEEK_TOLERANCE_US = 100_000L
private const val APPROXIMATE_FRAME_BYTES = 188L
private const val MINIMUM_SEARCH_RANGE = 1000
