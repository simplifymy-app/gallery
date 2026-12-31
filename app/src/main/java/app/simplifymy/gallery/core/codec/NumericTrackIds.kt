package app.simplifymy.gallery.core.codec

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.TrackOutput

@OptIn(UnstableApi::class)
internal class NumericTrackIds(private val factory: ExtractorsFactory) : ExtractorsFactory {

    override fun createExtractors(): Array<Extractor> = factory.createExtractors().numbered()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        factory.createExtractors(uri, responseHeaders).numbered()

    private fun Array<Extractor>.numbered(): Array<Extractor> = map(::NumberedExtractor).toTypedArray()
}

@OptIn(UnstableApi::class)
private class NumberedExtractor(private val extractor: Extractor) : Extractor by extractor {

    override fun init(output: ExtractorOutput) = extractor.init(NumberedOutput(output))

    override fun getUnderlyingImplementation(): Extractor = extractor.underlyingImplementation
}

@OptIn(UnstableApi::class)
private class NumberedOutput(private val output: ExtractorOutput) : ExtractorOutput by output {

    private val tracks = HashMap<Int, TrackOutput>()

    override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) { NumberedTrack(output.track(id, type)) }
}

@OptIn(UnstableApi::class)
private class NumberedTrack(private val track: TrackOutput) : TrackOutput by track {

    override fun format(format: Format) =
        track.format(if (format.id?.toIntOrNull() == null) format.buildUpon().setId(null).build() else format)
}
