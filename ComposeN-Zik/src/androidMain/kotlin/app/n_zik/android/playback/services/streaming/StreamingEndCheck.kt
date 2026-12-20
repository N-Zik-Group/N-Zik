package app.n_zik.android.playback.services.streaming

import java.io.EOFException

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ForwardingExtractor
import androidx.media3.extractor.ForwardingExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput

import app.n_zik.android.playback.services.cache.StreamingCacheChanges

/** Only a continuous full read of a single cached audio track can disprove its declared end. */
@UnstableApi
internal class StreamingEndCheck(private val cache: Cache) {
    private var opened = false
    private var reject: (() -> Unit)? = null

    @Synchronized
    fun opened(source: PlaybackAudioSourceInfo) {
        reject = null
        if (opened) return
        opened = true
        if (source.type != PlaybackSourceType.Cached) return
        val identity = source.storedRepresentation
        val key = source.songId
        val spans = StreamingCacheChanges.originalSpans(cache, key)
        reject = { StreamingCacheChanges.reject(cache, key, identity, spans) }
    }

    @Synchronized
    private fun checkEnd(firstUs: Long, lastUs: Long, durationUs: Long, consumed: Long, length: Long) {
        val invalidate = reject ?: return
        if (length <= 0L || consumed != length || firstUs !in 0L..1_000_000L ||
            lastUs <= firstUs || durationUs <= lastUs || durationUs - lastUs <= 3_000_000L
        ) return
        invalidate()
        throw EOFException("Cached audio ended before the container duration")
    }

    fun wrap(factory: ExtractorsFactory): ExtractorsFactory = object : ExtractorsFactory by factory {
        override fun createExtractors() = monitored(factory.createExtractors())

        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>) =
            monitored(factory.createExtractors(uri, responseHeaders))
    }

    private fun monitored(extractors: Array<Extractor>): Array<Extractor> = Array(extractors.size) { index ->
        object : ForwardingExtractor(extractors[index]) {
            private var continuous = true
            private var audioId: Int? = null
            private var duration = C.TIME_UNSET
            private var first = C.TIME_UNSET
            private var last = C.TIME_UNSET

            override fun init(output: ExtractorOutput) {
                super.init(object : ForwardingExtractorOutput(output) {
                    override fun seekMap(seekMap: SeekMap) {
                        duration = if (seekMap.isEstimated) C.TIME_UNSET else seekMap.durationUs
                        super.seekMap(seekMap)
                    }

                    override fun track(id: Int, type: Int): TrackOutput {
                        val target = super.track(id, type)
                        if (type != C.TRACK_TYPE_AUDIO || audioId != null && audioId != id) {
                            continuous = false
                            return target
                        }
                        audioId = id
                        return object : TrackOutput by target {
                            override fun sampleMetadata(
                                timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?,
                            ) {
                                target.sampleMetadata(timeUs, flags, size, offset, cryptoData)
                                if (first == C.TIME_UNSET) first = timeUs
                                last = maxOf(last, timeUs)
                            }
                        }
                    }
                })
            }

            override fun seek(position: Long, timeUs: Long) {
                if (position != 0L || timeUs != 0L || first != C.TIME_UNSET) continuous = false
                super.seek(position, timeUs)
            }

            override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
                val result = super.read(input, seekPosition)
                if (continuous && result == Extractor.RESULT_END_OF_INPUT) {
                    checkEnd(first, last, duration, input.position, input.length)
                }
                return result
            }
        }
    }
}
