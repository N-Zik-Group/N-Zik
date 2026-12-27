package app.n_zik.android.data.downloads.submission

import java.io.IOException
import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.test.core.app.ApplicationProvider
import com.metrolist.innertubex.extraction.AudioQuality
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.data.downloads.manager.download
import app.n_zik.android.data.downloads.manager.removeDownload
import app.n_zik.android.data.downloads.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.metadata.encodeDownloadDisplayName
import app.n_zik.android.data.downloads.notifications.DOWNLOAD_NOTIFICATION_CANCEL
import app.n_zik.android.data.downloads.offline.removeUnreferencedDownloadKey
import app.n_zik.android.data.downloads.validation.DownloadValidator
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.download.DownloadRepresentationMismatch
import app.n_zik.android.playback.services.download.requireMatchingDownloadRepresentation
import app.n_zik.android.playback.services.download.verifyCompletedRestoredDownload
import app.n_zik.android.playback.services.download.verifyDownloadRange

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadAttemptIndexTest {
    @Rule
    @JvmField
    val temp = TemporaryFolder()

    private lateinit var cache: SimpleCache
    private lateinit var provider: StandaloneDatabaseProvider
    private lateinit var index: DownloadAttemptIndex
    private var failRetirement = false
    private val id = "ABXtWqmArUU"
    private val uri = Uri.parse("https://example.test/track")
    private val old = DownloadRequest.Builder(id, uri).setCustomCacheKey(id).build()
    private val stage = DownloadRequest.Builder(id, uri)
        .setData(encodeDownloadDisplayName("Track", "12345678-1234-1234-1234-123456789abc", DownloadQualityFormat.High))
        .build().stageReplacement()

    @Before
    fun initialize() {
        provider = StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        cache = SimpleCache(temp.root, NoOpCacheEvictor(), provider)
        val wrappedCache = object : Cache by cache {
            override fun applyContentMetadataMutations(key: String, mutations: ContentMetadataMutations) {
                if (failRetirement && key == old.cacheKey) throw Cache.CacheException("Storage write failed")
                cache.applyContentMetadataMutations(key, mutations)
            }
        }
        index = DownloadAttemptIndex(DefaultDownloadIndex(provider), provider, wrappedCache)
        write(old.cacheKey, 8)
        index.putDownload(completed(old, 8))
        index.admit(stage, old) { true }
    }

    @After
    fun release() {
        if (::cache.isInitialized) cache.release()
    }

    @Test
    fun `late cancellation leaves completed metadata and bytes untouched`() {
        index.setStopReason(id, DOWNLOAD_NOTIFICATION_CANCEL)

        val saved = checkNotNull(index.getDownload(id))
        assertEquals(Download.STATE_COMPLETED, saved.state)
        assertEquals(Download.STOP_REASON_NONE, saved.stopReason)
        assertEquals(old, saved.request)
        assertEquals(8L, saved.contentLength)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `restart discards only the cancellation row when another attempt owns the bytes`() {
        val disk = DefaultDownloadIndex(provider)
        val cancelled = DownloadRequest.Builder("cancelled", uri).setCustomCacheKey(old.cacheKey).build()
        disk.putDownload(pending(cancelled, Download.STATE_REMOVING, DOWNLOAD_NOTIFICATION_CANCEL))

        DownloadAttemptIndex(disk, provider, cache) { false }.setDownloadingStatesToQueued()
        assertEquals(DOWNLOAD_NOTIFICATION_CANCEL, disk.getDownload(cancelled.id)?.stopReason)

        DownloadAttemptIndex(disk, provider, cache) { true }.setDownloadingStatesToQueued()
        assertNull(disk.getDownload(cancelled.id))
        assertEquals(old, disk.getDownload(id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `offline completion cannot replace a different failure or a removed row`() {
        val token = "12345678-1234-1234-1234-123456789abd"
        val failedRequest = old.withCacheKey(downloadAttemptCacheKey(id, token))
        val failed = Download(
            failedRequest, Download.STATE_FAILED, 1L, 2L, 8L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_UNKNOWN,
        )
        val changedFailure = Download(
            failedRequest, Download.STATE_FAILED, 1L, 3L, 8L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_UNKNOWN,
        )
        val next = old.withCacheKey(downloadAttemptCacheKey(id, "12345678-1234-1234-1234-123456789abe"))
        write(failedRequest.cacheKey, 2)
        index.putDownload(changedFailure)
        assertFalse(index.publishOfflineCopy(completed(next, 8), { true }, failed) { true })
        assertEquals(3L, index.getDownload(id)?.updateTimeMs)
        index.removeDownload(id)
        assertFalse(index.publishOfflineCopy(completed(next, 8), { true }, changedFailure) { true })
        assertNull(index.getDownload(id))
        assertTrue(cache.getCachedSpans(failedRequest.cacheKey).isNotEmpty())
    }

    @Test
    fun `rejected offline publication leaves its original attempt restorable`() {
        val token = "12345678-1234-1234-1234-123456789abd"
        val failedRequest = old.withCacheKey(downloadAttemptCacheKey(id, token))
        val retryRequest = DownloadRequest.Builder(id, uri)
            .setCustomCacheKey(failedRequest.cacheKey)
            .setData(encodeDownloadDisplayName("Track", token, DownloadQualityFormat.High, AudioQuality.HIGH))
            .build()
        val failed = Download(
            retryRequest, Download.STATE_FAILED, 1L, 2L, 8L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_UNKNOWN,
        )
        val next = old.withCacheKey(downloadAttemptCacheKey(id, "12345678-1234-1234-1234-123456789abe"))
        write(retryRequest.cacheKey, 2)
        index.putDownload(failed)
        assertFalse(index.publishOfflineCopy(completed(next, 8), { true }, failed) { false })
        assertEquals(Download.STATE_FAILED, index.getDownload(id)?.state)
        cache.removeUnreferencedDownloadKey(index, retryRequest.cacheKey) { true }
        assertTrue(cache.getCachedSpans(retryRequest.cacheKey).isNotEmpty())

        index.putDownload(pending(retryRequest, Download.STATE_QUEUED))
        val restarted = DownloadAttemptIndex(DefaultDownloadIndex(provider), provider, cache) { true }
        restarted.setDownloadingStatesToQueued()
        assertTrue(restarted.wasRestored(retryRequest))
        assertTrue(restarted.claimRestoredMetadata(retryRequest))
        assertFalse(restarted.claimRestoredMetadata(retryRequest))
        assertTrue(restarted.wasRestored(retryRequest))
    }

    @Test
    fun `incomplete High keeps Low playable and indexed`() {
        write(stage.cacheKey, 7)
        index.putDownload(completed(stage, 12))

        assertNull(index.finish(stage.id))
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertEquals(old, index.getDownload(id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
        assertFalse(DownloadValidator.hasValidDownload(cache, stage.cacheKey, 12))
    }

    private fun recordFormat(key: String, length: Int, rate: Long) {
        val representation = "251|audio/webm; codecs=opus|$length|123"
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, representation))
        cache.storeDownloadTechnicalFormat(key, representation, app.n_zik.android.models.Format(
            songId = id, bitrate = rate, sampleRate = 48000, audioChannels = 2,
        ))
    }

    @Test
    fun lowerBitrateAfterConfirmationKeepsTheOriginalFile() {
        write(stage.cacheKey, 12)
        recordFormat(old.cacheKey, 8, 128000)
        recordFormat(stage.cacheKey, 12, 64000)
        index.putDownload(completed(stage, 12))
        assertEquals(old, index.getDownload(id)?.request)
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `a verified High is published under the original ID before Low is retired`() {
        recordFormat(old.cacheKey, 8, 128000)
        recordFormat(stage.cacheKey, 12, 256000)
        write(stage.cacheKey, 12)
        index.putDownload(completed(stage, 12))

        val published = checkNotNull(index.getDownload(id))
        assertEquals(id, published.request.id)
        assertEquals(stage.cacheKey, published.request.cacheKey)
        assertEquals(DownloadQualityFormat.High, downloadRequestQuality(published.request.data))
        assertEquals(12L, published.contentLength)
        assertNull(index.getDownload(stage.id))
        assertEquals(old.cacheKey, index.finish(stage.id)?.previousCacheKey)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
        assertTrue(DownloadValidator.hasValidDownload(cache, published.request.cacheKey, 12))
    }

    @Test
    fun `a failed retirement write keeps the completed copy and rejects the stage`() {
        recordFormat(old.cacheKey, 8, 128000)
        recordFormat(stage.cacheKey, 12, 256000)
        write(stage.cacheKey, 12)
        failRetirement = true

        index.putDownload(completed(stage, 12))

        assertNull(index.finish(stage.id))
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertEquals(old, index.getDownload(id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `completion of a canceled stage keeps the logical copy`() {
        recordFormat(old.cacheKey, 8, 128000)
        recordFormat(stage.cacheKey, 12, 256000)
        write(stage.cacheKey, 12)
        assertEquals(listOf(stage.id), index.cancelStagesFor(id))

        index.putDownload(completed(stage, 12))

        assertNull(index.finish(stage.id))
        assertEquals(Download.STATE_FAILED, index.getDownload(stage.id)?.state)
        assertEquals(old, index.getDownload(id)?.request)
    }

    @Test
    fun `legacy rows and interrupted stages preserve the completed witness and never resume`() {
        val disk = DefaultDownloadIndex(provider)
        val legacy = DownloadRequest.Builder("legacy-track", uri).setCustomCacheKey(old.cacheKey).build()
        val cancelled = DownloadRequest.Builder("cancelled-track", uri).setCustomCacheKey("cancelled-track").build()
        val restarting = DownloadRequest.Builder("restarting-track", uri).setCustomCacheKey("restarting-track").build()
        write(stage.cacheKey, 7)
        disk.putDownload(pending(legacy, Download.STATE_QUEUED))
        disk.putDownload(pending(stage, Download.STATE_STOPPED, reason = 1))
        disk.putDownload(pending(cancelled, Download.STATE_REMOVING))
        disk.putDownload(pending(restarting, Download.STATE_RESTARTING))

        DownloadAttemptIndex(disk, provider, cache) { true }.setDownloadingStatesToQueued()

        assertNull(disk.getDownload(legacy.id))
        assertEquals(Download.STATE_REMOVING, disk.getDownload(stage.id)?.state)
        assertEquals(Download.STATE_REMOVING, disk.getDownload(cancelled.id)?.state)
        assertEquals(Download.STATE_REMOVING, disk.getDownload(restarting.id)?.state)
        assertEquals(old, disk.getDownload(id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `a legacy URI fallback cannot schedule removal of a completed physical key`() {
        val disk = DefaultDownloadIndex(provider)
        val witness = DownloadRequest.Builder("witness", uri).setCustomCacheKey(uri.toString()).build()
        val legacy = DownloadRequest.Builder("legacy-track", uri).build()
        write(witness.cacheKey, 8)
        disk.putDownload(completed(witness, 8))
        disk.putDownload(pending(legacy, Download.STATE_REMOVING))

        DownloadAttemptIndex(disk, provider, cache) { true }.setDownloadingStatesToQueued()

        assertNull(disk.getDownload(legacy.id))
        assertEquals(witness, disk.getDownload(witness.id)?.request)
        assertTrue(DownloadValidator.hasValidDownload(cache, witness.cacheKey, 8))
    }

    @Test
    fun `denied ownership leaves active rows intact and exposes terminal rows`() {
        val disk = DefaultDownloadIndex(provider)
        val active = pending(stage, Download.STATE_DOWNLOADING)
        disk.putDownload(active)
        val guarded = DownloadAttemptIndex(disk, provider, cache) { false }

        guarded.setDownloadingStatesToQueued()

        assertEquals(Download.STATE_DOWNLOADING, disk.getDownload(active.request.id)?.state)
        guarded.getDownloads(Download.STATE_QUEUED, Download.STATE_DOWNLOADING,
            Download.STATE_STOPPED, Download.STATE_REMOVING, Download.STATE_RESTARTING
        ).use { assertFalse(it.moveToNext()) }
        guarded.getDownloads().use {
            assertTrue(it.moveToNext())
            assertEquals(old, it.download.request)
            assertFalse(it.moveToNext())
        }
    }

    @Test
    fun `rejected aliases retire an owned key and preserve unproven keys`() {
        val disk = DefaultDownloadIndex(provider)
        val shared = DownloadRequest.Builder("alias", uri).setCustomCacheKey(stage.cacheKey).build()
        val unknownKey = "unknown-key"
        val unknown = DownloadRequest.Builder("unknown", uri).setCustomCacheKey(unknownKey).build()
        for (request in listOf(stage, shared, unknown)) {
            disk.putDownload(pending(request, Download.STATE_QUEUED))
        }
        write(stage.cacheKey, 7)
        write(unknownKey, 7)

        DownloadAttemptIndex(disk, provider, cache) { true }.setDownloadingStatesToQueued()

        for (request in listOf(stage, shared, unknown)) assertNull(disk.getDownload(request.id))
        assertEquals(1L, cache.getContentMetadata(stage.cacheKey).get(RETIRED_DOWNLOAD_KEY, 0L))
        assertEquals(0L, cache.getContentMetadata(unknownKey).get(RETIRED_DOWNLOAD_KEY, 0L))
        assertEquals(0L, cache.getContentMetadata(old.cacheKey).get(RETIRED_DOWNLOAD_KEY, 0L))
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `startup finishes retirement when the canonical pending row survived an interrupted cleanup`() {
        val disk = DefaultDownloadIndex(provider)
        val songId = "ABXtWqmArUV"
        val token = "12345678-1234-1234-1234-123456789abc"
        val request = DownloadRequest.Builder(songId, uri)
            .setCustomCacheKey(downloadAttemptCacheKey(songId, token))
            .setData(encodeDownloadDisplayName("Track", token, DownloadQualityFormat.High, AudioQuality.HIGH))
            .build()
        disk.putDownload(pending(request, Download.STATE_QUEUED))
        write(request.cacheKey, 7)
        assertTrue(cache.markDownloadRetired(request.cacheKey))
        assertTrue(cache.markDownloadRetired(old.cacheKey))

        val startup = DownloadAttemptIndex(disk, provider, cache) { true }
        startup.setDownloadingStatesToQueued()

        assertEquals(Download.STATE_REMOVING, disk.getDownload(songId)?.state)
        assertFalse(startup.wasRestored(request))
        assertEquals(Download.STATE_COMPLETED, disk.getDownload(id)?.state)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `a failed orphan marker keeps one row for Media3 removal`() {
        val disk = DefaultDownloadIndex(provider)
        val shared = DownloadRequest.Builder("alias", uri).setCustomCacheKey(stage.cacheKey).build()
        disk.putDownload(pending(stage, Download.STATE_QUEUED))
        disk.putDownload(pending(shared, Download.STATE_QUEUED))
        write(stage.cacheKey, 7)
        val failingCache = object : Cache by cache {
            override fun applyContentMetadataMutations(key: String, mutations: ContentMetadataMutations) {
                throw Cache.CacheException("Storage write failed")
            }
        }

        DownloadAttemptIndex(disk, provider, failingCache) { true }.setDownloadingStatesToQueued()

        assertEquals(Download.STATE_REMOVING, disk.getDownload(stage.id)?.state)
        assertNull(disk.getDownload(shared.id))
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `matching resumed bytes survive and mismatching bytes are discarded once`() {
        val key = "interrupted"
        write(key, 7)
        fun transfer(resolved: String) = object : Downloader by mockk<Downloader>() {
            override fun download(progressListener: Downloader.ProgressListener?) {
                requireMatchingDownloadRepresentation(cache.getCachedSpans(key).isNotEmpty(), "first", resolved)
            }
        }
        var discarded = 0
        fun download(resolved: String) = RestoredDownloader(
            createDownloader = { transfer(resolved) },
            verifyPartial = {},
            verifyComplete = {},
            discardPartial = {
                discarded++
                cache.removeResource(key)
            },
        )

        download("first").download(null)
        assertEquals(7L, cache.getCachedBytes(key, 0, 7))
        assertEquals(0, discarded)

        download("second").download(null)
        assertEquals(0L, cache.getCachedBytes(key, 0, 7))
        assertEquals(1, discarded)
        assertTrue(DownloadValidator.hasValidDownload(cache, old.cacheKey, 8))
    }

    @Test
    fun `cancellation before mismatch recovery preserves the partial cache`() {
        val key = "interrupted"
        write(key, 7)
        lateinit var attempt: RestoredDownloader
        attempt = RestoredDownloader(
            createDownloader = { mockk<Downloader>(relaxed = true) },
            verifyPartial = {
                attempt.cancel()
                throw DownloadRepresentationMismatch()
            },
            verifyComplete = {},
            discardPartial = { cache.removeResource(key) },
        )

        assertThrows(InterruptedException::class.java) { attempt.download(null) }
        assertEquals(7L, cache.getCachedBytes(key, 0, 7))
    }

    @Test
    fun `a busy cache leaves mismatch recovery available for a later retry`() {
        val key = "interrupted"
        write(key, 7)
        var busy = true
        val attempt = RestoredDownloader(
            createDownloader = {
                object : Downloader by mockk<Downloader>() {
                    override fun download(progressListener: Downloader.ProgressListener?) {
                        requireMatchingDownloadRepresentation(cache.getCachedSpans(key).isNotEmpty(), "first", "second")
                    }
                }
            },
            verifyPartial = {},
            verifyComplete = {},
            discardPartial = {
                if (busy) throw IOException("The interrupted download is in use")
                cache.removeResource(key)
            },
        )

        assertThrows(IOException::class.java) { attempt.download(null) }
        assertEquals(7L, cache.getCachedBytes(key, 0, 7))
        busy = false
        attempt.download(null)
        assertEquals(0L, cache.getCachedBytes(key, 0, 7))
    }

    @Test
    fun `a second representation change requires explicit retry`() {
        var discarded = 0
        val attempt = RestoredDownloader(
            createDownloader = {
                object : Downloader by mockk<Downloader>() {
                    override fun download(progressListener: Downloader.ProgressListener?) {
                        throw DownloadRepresentationMismatch()
                    }
                }
            },
            verifyPartial = {},
            verifyComplete = {},
            discardPartial = { discarded++ },
        )

        repeat(2) {
            assertThrows(DownloadRepresentationMismatch::class.java) { attempt.download(null) }
        }
        assertEquals(1, discarded)
    }

    @Test
    fun `a restored transfer can complete only with the verified rendition length`() {
        val key = "interrupted"
        write(key, 7)
        cache.applyContentMetadataMutations(key, ContentMetadataMutations()
            .set(DOWNLOAD_REPRESENTATION_KEY, "251|audio/webm|12|123456789"))

        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyCompletedRestoredDownload(id, cache, key)
        }
        val spec = DataSpec.Builder().setUri(uri).setPosition(7).setLength(5).build()
        verifyDownloadRange(200, null, spec, 12L)
        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyDownloadRange(206, null, spec, 12L)
        }
        verifyDownloadRange(206, "bytes 7-11/12", spec, 12L)
        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyDownloadRange(206, "bytes 6-10/12", spec, 12L)
        }
        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyDownloadRange(206, "bytes 7-11/13", spec, 12L)
        }
    }

    @Test
    fun `a restored zero-offset hole accepts full HTTP responses but requires an exact partial range`() {
        val spec = DataSpec.Builder().setUri(uri).setLength(5).build()
        verifyDownloadRange(200, null, spec, 12L)
        verifyDownloadRange(206, "bytes 0-4/12", spec, 12L)
        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyDownloadRange(206, null, spec, 12L)
        }
        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyDownloadRange(206, "bytes 1-5/12", spec, 12L)
        }
        assertThrows(DownloadRepresentationMismatch::class.java) {
            verifyDownloadRange(206, "bytes 0-5/12", spec, 12L)
        }
    }

    private fun pending(request: DownloadRequest, state: Int, reason: Int = Download.STOP_REASON_NONE) =
        Download(request, state, 0L, 0L, 12L, reason, Download.FAILURE_REASON_NONE)

    private fun completed(request: DownloadRequest, length: Long) = Download(
        request, Download.STATE_COMPLETED, 0L, 0L, length, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
    )

    private fun write(key: String, size: Int) {
        val hole = cache.startReadWrite(key, 0, size.toLong())
        try {
            val file = cache.startFile(key, 0, size.toLong())
            file.writeBytes(ByteArray(size))
            cache.commitFile(file, size.toLong())
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
