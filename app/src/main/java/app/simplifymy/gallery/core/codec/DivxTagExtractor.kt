package app.simplifymy.gallery.core.codec

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ForwardingExtractorInput
import androidx.media3.extractor.PositionHolder

@OptIn(UnstableApi::class)
internal class DivxTagExtractor(private val avi: Extractor) : Extractor by avi {

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        avi.read(KnownTagsInput(input), seekPosition)

    override fun getUnderlyingImplementation(): Extractor = avi.underlyingImplementation
}

@OptIn(UnstableApi::class)
private class KnownTagsInput(input: ExtractorInput) : ForwardingExtractorInput(input) {

    override fun readFully(target: ByteArray, offset: Int, length: Int) {
        super.readFully(target, offset, length)
        renameDivxTags(target, offset, length)
    }
}

internal fun renameDivxTags(header: ByteArray, offset: Int = 0, length: Int = header.size) {
    if (length < TAG_LENGTH || header.tagAt(offset) != MAIN_HEADER) return
    for (chunk in offset..offset + length - COMPRESSION_OFFSET - TAG_LENGTH) {
        if (header[chunk] != STREAM_FORMAT.first().code.toByte() || header.tagAt(chunk) != STREAM_FORMAT) continue
        val compression = chunk + COMPRESSION_OFFSET
        if (header.tagAt(compression).uppercase() in DIVX_3_TAGS) {
            MS_MPEG4_V3.toByteArray(Charsets.ISO_8859_1).copyInto(header, compression)
        }
    }
}

private fun ByteArray.tagAt(position: Int) = String(this, position, TAG_LENGTH, Charsets.ISO_8859_1)

private const val TAG_LENGTH = 4
private const val COMPRESSION_OFFSET = 24
private const val MAIN_HEADER = "avih"
private const val STREAM_FORMAT = "strf"
private const val MS_MPEG4_V3 = "MP43"
private val DIVX_3_TAGS = setOf("DIV3", "DIV4", "DIV5", "DIV6")
