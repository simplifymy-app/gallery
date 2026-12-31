package app.simplifymy.gallery.core.codec

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.ts.ElementaryStreamReader
import androidx.media3.extractor.ts.TsPayloadReader

@OptIn(UnstableApi::class)
internal class Mpeg1VideoReader : ElementaryStreamReader {

    private val clock = Mpeg1PictureClock()
    private lateinit var output: TrackOutput
    private lateinit var formatId: String
    private var bytes = ByteArray(INITIAL_CAPACITY)
    private var size = 0
    private var scanned = 0
    private var packetStart = 0
    private var givenUs: Long? = null
    private var headerStart: Int? = null
    private var picture: Picture? = null
    private var formatSent = false

    override fun createTracks(extractorOutput: ExtractorOutput, idGenerator: TsPayloadReader.TrackIdGenerator) {
        idGenerator.generateNewId()
        formatId = idGenerator.formatId
        output = extractorOutput.track(idGenerator.trackId, C.TRACK_TYPE_VIDEO)
    }

    override fun packetStarted(pesTimeUs: Long, flags: Int) {
        givenUs = pesTimeUs
        packetStart = size
    }

    override fun consume(data: ParsableByteArray) {
        val count = data.bytesLeft()
        if (size + count > bytes.size) bytes = bytes.copyOf(maxOf(bytes.size * 2, size + count))
        data.readBytes(bytes, size, count)
        size += count
        scan()
    }

    override fun packetFinished(isEndOfInput: Boolean) {
        if (isEndOfInput) emit(size)
    }

    override fun seek() {
        size = 0
        scanned = 0
        packetStart = 0
        givenUs = null
        headerStart = null
        picture = null
        clock.reset()
    }

    private fun scan() {
        while (scanned + HEADER_LENGTH <= size) {
            val code = bytes.videoCodeAt(scanned)
            if (code in UNIT_STARTS && picture != null) emit(scanned)
            when (code) {
                SEQUENCE -> {
                    headerStart = scanned
                    clock.frameRateCode = bytes.at(scanned + 7) and 0x0F
                }
                GROUP -> {
                    sendFormat(scanned)
                    clock.startGroup()
                }
                PICTURE -> {
                    sendFormat(scanned)
                    startPicture()
                }
            }
            scanned++
        }
    }

    private fun startPicture() {
        val high = bytes.at(scanned + 4)
        val low = bytes.at(scanned + 5)
        val given = givenUs.takeIf { scanned >= packetStart }
        if (given != null) givenUs = null
        picture = Picture(
            timeUs = clock.timeOf(high shl 2 or (low shr 6), given),
            isKey = low shr 3 and 7 == INTRA,
        )
    }

    private fun sendFormat(headerEnd: Int) {
        val start = headerStart ?: return
        headerStart = null
        if (formatSent) return
        val middle = bytes.at(start + 5)
        output.format(
            Format.Builder()
                .setId(formatId)
                .setContainerMimeType(MimeTypes.VIDEO_PS)
                .setSampleMimeType(MimeTypes.VIDEO_MPEG2)
                .setWidth(bytes.at(start + 4) shl 4 or (middle shr 4))
                .setHeight(middle and 0x0F shl 8 or bytes.at(start + 6))
                .setInitializationData(listOf(bytes.copyOfRange(start, headerEnd)))
                .build()
        )
        formatSent = true
    }

    private fun emit(end: Int) {
        val finished = picture ?: return
        picture = null
        if (finished.timeUs != null && formatSent) {
            output.sampleData(ParsableByteArray(bytes, end), end)
            output.sampleMetadata(finished.timeUs, if (finished.isKey) C.BUFFER_FLAG_KEY_FRAME else 0, end, 0, null)
        }
        bytes.copyInto(bytes, 0, end, size)
        size -= end
        scanned = maxOf(scanned - end, 0)
        packetStart -= end
    }

    private class Picture(val timeUs: Long?, val isKey: Boolean)
}

internal enum class MpegVideo { Mpeg1, Mpeg2 }

internal fun ByteArray.mpegVideoIn(start: Int, end: Int): MpegVideo? {
    val sequence = (start..end - HEADER_LENGTH).firstOrNull { videoCodeAt(it) == SEQUENCE } ?: return null
    val next = (sequence + HEADER_LENGTH..end - START_CODE).map(::videoCodeAt).firstOrNull { it != NO_CODE } ?: return null
    return if (next == EXTENSION) MpegVideo.Mpeg2 else MpegVideo.Mpeg1
}

private fun ByteArray.videoCodeAt(position: Int): Int =
    if (at(position) == 0 && at(position + 1) == 0 && at(position + 2) == 1) at(position + 3) else NO_CODE

private fun ByteArray.at(position: Int): Int = this[position].toInt() and 0xFF

private const val INITIAL_CAPACITY = 64 * 1024
private const val START_CODE = 4
private const val HEADER_LENGTH = 12
private const val NO_CODE = -1
private const val PICTURE = 0x00
private const val SEQUENCE = 0xB3
private const val EXTENSION = 0xB5
private const val GROUP = 0xB8
private const val INTRA = 1
private val UNIT_STARTS = setOf(PICTURE, SEQUENCE, GROUP)
