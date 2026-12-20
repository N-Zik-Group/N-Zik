package app.n_zik.android.playback.services.streaming

import com.metrolist.innertubex.extraction.InnerTubeExtractor
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class InnerTubeXPlayerExtractorTest {
    @Test
    fun `metadata lazily reuses its own extractor without replacing playback extractor`() {
        val created = mutableListOf<InnerTubeExtractor>()
        val bundle = InnerTubeXPlayer.ExtractionBundle(transportGeneration = 1L, cipherService = mockk()) {
            mockk<InnerTubeExtractor>().also(created::add)
        }

        val playback = bundle.extractorFor(forStoredMetadata = false)
        assertSame(playback, bundle.extractor)
        assertEquals(1, created.size)
        val metadata = bundle.extractorFor(forStoredMetadata = true)
        assertNotSame(playback, metadata)
        assertSame(metadata, bundle.extractorFor(forStoredMetadata = true))
        assertSame(playback, bundle.extractorFor(forStoredMetadata = false))
        assertEquals(2, created.size)
    }
}
