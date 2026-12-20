package app.n_zik.android.playback.services.streaming

import java.io.EOFException
import java.nio.ByteBuffer

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.mkv.MatroskaExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.cache.AudioCacheFixture
import app.n_zik.android.playback.services.cache.completeStreamingLength
import app.n_zik.android.playback.services.cache.hasCompleteStreamingEntry

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StreamingEndCheckTest : AudioCacheFixture() {
    @Test
    fun `Matroska sample timing distinguishes partial valid and truncated cached audio`() {
        withCache { cache ->
            for (legacy in listOf(true, false)) {
                val valid = audioContainer(9_990)
                val truncated = audioContainer(1_000)
                val identity = if (legacy) null else "251|audio/webm|${valid.size}|123"
                val format = identity?.let { checkNotNull(formatFromRepresentation(SONG_ID, it)) }
                fun install(bytes: ByteArray): StreamingEndCheck {
                    cache.removeResource(SONG_ID)
                    if (identity != null && format != null) {
                        cache.storeStreamingRendition(SONG_ID, PlaybackRendition(identity, "HIGH", format))
                    }
                    val changes = ContentMetadataMutations()
                    ContentMetadataMutations.setContentLength(changes, bytes.size.toLong())
                    cache.applyContentMetadataMutations(SONG_ID, changes)
                    writeCacheSpan(cache, SONG_ID, bytes)
                    assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                    assertEquals(identity, cache.streamingRendition(SONG_ID)?.identity)
                    return StreamingEndCheck(cache).apply {
                        opened(PlaybackAudioSourceInfo(SONG_ID, PlaybackSourceType.Cached, format, storedRepresentation = identity))
                    }
                }
                val partial = install(truncated)
                extract(partial, truncated, truncated.size + 10L)
                assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
                val short = install(truncated)
                assertThrows(EOFException::class.java) { extract(short, truncated) }
                assertFalse(cache.hasCompleteStreamingEntry(SONG_ID))
                val stale = install(truncated)
                val replacement = install(valid)
                assertThrows(EOFException::class.java) { extract(stale, truncated) }
                extract(replacement, valid)
                assertTrue(cache.hasCompleteStreamingEntry(SONG_ID))
            }
        }
    }

    // One Matroska audio track with a ten-second duration and two timestamped SimpleBlocks.
    private fun audioContainer(lastMs: Int): ByteArray {
        fun element(id: Int, data: ByteArray): ByteArray {
            val header = ByteBuffer.allocate(4).putInt(id).array().dropWhile { it == 0.toByte() }.toByteArray()
            require(data.size < 127)
            return header + (0x80 or data.size).toByte() + data
        }
        fun block(time: Int) = element(0xA3, byteArrayOf(0x81.toByte(), (time shr 8).toByte(), time.toByte(), 0, 1))
        val header = element(0x1A45DFA3, element(0x4282, "matroska".encodeToByteArray()))
        val info = element(0x1549A966, element(0x4489, ByteBuffer.allocate(8).putDouble(10_000.0).array()))
        val track = element(0xD7, byteArrayOf(1)) + element(0x83, byteArrayOf(2)) + element(0x86, "A_MPEG/L3".encodeToByteArray())
        val tracks = element(0x1654AE6B, element(0xAE, track))
        val cluster = element(0x1F43B675, element(0xE7, byteArrayOf(0)) + block(0) + block(lastMs))
        return header + element(0x18538067, info + tracks + cluster)
    }

    private fun extract(check: StreamingEndCheck, bytes: ByteArray, length: Long = bytes.size.toLong()) {
        val extractor = check.wrap(MatroskaExtractor.FACTORY).createExtractors().single()
        val source = bytes.inputStream()
        val input = DefaultExtractorInput(source::read, 0L, length)
        var duration = 0L
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int) = DiscardingTrackOutput()
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) { duration = seekMap.durationUs }
        })
        try {
            val position = PositionHolder()
            repeat(10) {
                if (extractor.read(input, position) == Extractor.RESULT_END_OF_INPUT) {
                    assertEquals(10_000_000L, duration)
                    return
                }
            }
            error("Expected end of audio fixture")
        } finally {
            extractor.release()
        }
    }

    @Test
    fun `a shorter recorded end contradicts complete spans without destroying partial audio`() {
        withCache { cache ->
            val identity = "251|audio/webm|6|123"
            val format = checkNotNull(formatFromRepresentation(SONG_ID, identity))
            cache.storeStreamingRendition(SONG_ID, PlaybackRendition(identity, "HIGH", format))
            writeCacheSpan(cache, SONG_ID, ByteArray(3))
            assertNull(cache.completeStreamingLength(SONG_ID))
            cache.removeResource(SONG_ID)
            cache.storeStreamingRendition(SONG_ID, PlaybackRendition(identity, "HIGH", format))
            writeCacheSpan(cache, SONG_ID, ByteArray(6))
            fun recordEnd(length: Long) {
                val changes = ContentMetadataMutations()
                ContentMetadataMutations.setContentLength(changes, length)
                cache.applyContentMetadataMutations(SONG_ID, changes)
            }
            recordEnd(6)
            assertEquals(6L, cache.completeStreamingLength(SONG_ID))
            recordEnd(3)
            assertNull(cache.completeStreamingLength(SONG_ID))
            assertEquals(6L, cache.getCachedSpans(SONG_ID).single().length)
        }
    }
}
