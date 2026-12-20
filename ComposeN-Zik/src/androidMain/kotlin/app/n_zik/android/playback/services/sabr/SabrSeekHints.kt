package app.n_zik.android.playback.services.sabr

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint

/** Bridges Media3's container index to byte-only DataSpec requests for one SABR source. */
@UnstableApi
internal class SabrSeekHints {
    private val timesMs = LinkedHashMap<Long, Long>()

    fun timeMs(position: Long): Long? = synchronized(timesMs) { timesMs[position] }

    fun wrap(factory: ExtractorsFactory): ExtractorsFactory = object : ExtractorsFactory by factory {
        override fun createExtractors(): Array<Extractor> = wrapExtractors(factory.createExtractors())

        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
            wrapExtractors(factory.createExtractors(uri, responseHeaders))
    }

    private fun wrapExtractors(extractors: Array<Extractor>): Array<Extractor> = Array(extractors.size) { index ->
        object : ForwardingExtractor(extractors[index]) {
            override fun init(output: ExtractorOutput) {
                super.init(object : ForwardingExtractorOutput(output) {
                    override fun seekMap(seekMap: SeekMap) {
                        super.seekMap(object : SeekMap by seekMap {
                            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints =
                                seekMap.getSeekPoints(timeUs).also { points ->
                                    if (seekMap.isSeekable && !seekMap.isEstimated) {
                                        synchronized(timesMs) {
                                            remember(points.first)
                                            remember(points.second)
                                        }
                                    }
                                }
                        })
                    }
                })
            }
        }
    }

    private fun remember(point: SeekPoint) {
        if (point.position <= 0L || point.timeUs <= 0L) return
        timesMs[point.position] = point.timeUs / 1_000L
        if (timesMs.size > MAX_POINTS) timesMs.remove(timesMs.keys.first())
    }

    private companion object {
        const val MAX_POINTS = 32
    }
}
