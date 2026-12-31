package app.simplifymy.gallery.core.codec

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.avi.AviExtractor
import androidx.media3.extractor.text.SubtitleParser

@OptIn(UnstableApi::class)
class GalleryExtractorsFactory : ExtractorsFactory {

    private val defaults = DefaultExtractorsFactory()

    override fun createExtractors(): Array<Extractor> = arrayOf(avi(), Mpeg1Extractor(), *defaults.createExtractors())

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        arrayOf(avi(), Mpeg1Extractor(), *defaults.createExtractors(uri, responseHeaders))

    private fun avi(): Extractor =
        DivxTagExtractor(AviExtractor(AviExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA, SubtitleParser.Factory.UNSUPPORTED))
}
