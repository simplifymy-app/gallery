package app.simplifymy.gallery.core.codec

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class DivxTagExtractorTest {

    @Test
    fun divx3TagsBecomeTheOneMedia3Knows() {
        listOf("DIV3", "div3", "DIV4", "DIV5", "DIV6").forEach { tag ->
            val header = header(tag)
            renameDivxTags(header)
            assertArrayEquals(tag, header("MP43"), header)
        }
    }

    @Test
    fun otherTagsStayAsTheyAre() {
        listOf("XVID", "DX50", "MP42", "MJPG").forEach { tag ->
            val header = header(tag)
            renameDivxTags(header)
            assertArrayEquals(tag, header(tag), header)
        }
    }

    @Test
    fun bytesOutsideTheHeaderAreLeftAlone() {
        val sample = header("DIV3").also { it[0] = 'x'.code.toByte() }
        val before = sample.copyOf()
        renameDivxTags(sample)
        assertArrayEquals(before, sample)
    }

    @Test
    fun onlyTheGivenRangeIsRead() {
        val padded = ByteArray(8) + header("DIV3")
        renameDivxTags(padded, 8, padded.size - 8)
        assertEquals("MP43", String(padded, padded.size - 20, 4))
        renameDivxTags(ByteArray(2))
    }

    private fun header(tag: String): ByteArray =
        "avih".toByteArray() + ByteArray(60) + "strf".toByteArray() + ByteArray(20) + tag.toByteArray() + ByteArray(16)
}
