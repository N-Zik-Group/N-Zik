package app.n_zik.android.integration.bridge.audio

import java.security.MessageDigest

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.bridge.AudioQuality
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.cache.StreamingCacheReaders

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadAudioSourceTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `corrupt SABR bytes are unavailable through the downloaded relay`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SimpleCache(temporaryFolder.root, NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        val songId = "ABXtWqmArUU"
        val uri = Uri.parse("nzik-download://$songId")
        val bytes = "OggS-verified".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        val request = DownloadRequest.Builder(songId, uri).build()
        val download = Download(request, Download.STATE_COMPLETED, 0, 0, bytes.size.toLong(), 0, 0)
        try {
            cache.write(songId, bytes)
            cache.applyContentMetadataMutations(songId, ContentMetadataMutations().set(
                DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|${bytes.size}|sabr:123456:$digest",
            ))
            val source = checkNotNull(DownloadAudioSource.open(cache, download, uri, { null }))
            source.openStream(0, bytes.size.toLong()).use { assertArrayEquals(bytes, it.readAll()) }

            checkNotNull(cache.getCachedSpans(songId).single().file).writeBytes(ByteArray(bytes.size))
            assertNull(DownloadAudioSource.open(cache, download, uri, { null }))
        } finally {
            cache.release()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `successive ranges keep the selected physical download after replacement`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = SimpleCache(temporaryFolder.root, NoOpCacheEvictor(), StandaloneDatabaseProvider(context))
        val memo = AudioSourceMemo(
            clock = { testScheduler.currentTime },
            idleTtlMs = 1_000,
            expirationScope = backgroundScope,
        )
        val songId = "ABXtWqmArUU"
        val uri = Uri.parse("nzik-download://$songId")
        val lowKey = "download-attempt-low"
        val highKey = "download-attempt-high"
        val low = "OggS-low-representation".toByteArray()
        val high = "fLaC-high-representation".toByteArray()
        fun completed(key: String, data: ByteArray): Download {
            val request = DownloadRequest.Builder(songId, uri).setCustomCacheKey(key).build()
            return Download(request, Download.STATE_COMPLETED, 0, 0, data.size.toLong(), 0, 0)
        }

        var selected = completed(lowKey, low)
        suspend fun open() = memo.getOrOpen(songId, AudioQuality.AUTO) {
            AudioOpenResult.Ready(checkNotNull(DownloadAudioSource.open(cache, selected, uri, { null })))
        }

        try {
            cache.write(lowKey, low)
            cache.write(highKey, high)
            val first = (open() as AudioOpenResult.Ready).source
            assertEquals("audio/ogg", first.contentType)
            first.openStream(0, 4).use { assertArrayEquals(low.copyOfRange(0, 4), it.readAll()) }

            selected = completed(highKey, high)
            assertNull(StreamingCacheReaders.reserveRetiredIdle(cache, lowKey))
            val continuation = (open() as AudioOpenResult.Ready).source
            assertSame(first, continuation)
            continuation.openStream(4, low.size.toLong() - 4).use {
                assertNull(StreamingCacheReaders.reserveIdle(cache, setOf(lowKey)))
                assertArrayEquals(low.copyOfRange(4, low.size), it.readAll())
            }

            checkNotNull(StreamingCacheReaders.reserveIdle(cache, setOf(lowKey))).use { cache.removeResource(lowKey) }
            assertSame(AudioOpenResult.UpstreamFailed, open())
            testScheduler.advanceTimeBy(1_002)
            checkNotNull(StreamingCacheReaders.reserveRetiredIdle(cache, lowKey)).close()

            val restarted = (open() as AudioOpenResult.Ready).source
            assertEquals("audio/flac", restarted.contentType)
            restarted.openStream(0, high.size.toLong()).use { assertArrayEquals(high, it.readAll()) }
            testScheduler.advanceTimeBy(1_002)
        } finally {
            cache.release()
        }
    }

    private fun SimpleCache.write(key: String, data: ByteArray) {
        val length = data.size.toLong()
        val hole = startReadWrite(key, 0, length)
        try {
            val file = startFile(key, 0, length)
            file.writeBytes(data)
            commitFile(file, length)
        } finally {
            releaseHoleSpan(hole)
        }
    }
}
