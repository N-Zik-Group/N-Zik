package app.n_zik.android.download.utils

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import android.net.Uri
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import app.n_zik.android.playback.services.playbackDownloadLength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

/**
 * The download-cache validity check of [DownloadValidator.hasValidDownload] (Phase 1
 * download fix, 2026-10-21): a `STATE_COMPLETED` entry is only playable offline when
 * EVERY span recorded in the index still has its file on disk with the exact length
 * the index claims. The index alone lies — it keeps reporting spans whose files were
 * wiped underneath (the OS/OEM case, documented on Samsung).
 *
 * JUnit 4 + [RobolectricTestRunner] (executed through junit-vintage-engine on the JUnit
 * 5 platform): Robolectric provides the application [Context] a real [SimpleCache]
 * needs for its SQLite index — no mock of the media3 cache, the real library behavior
 * is what is under test.
 */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadValidatorTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private lateinit var cache: SimpleCache

    @After
    fun releaseCache() {
        if (::cache.isInitialized) cache.release()
    }

    @Test
    fun `completed legacy download with unknown length still requires contiguous intact spans`() {
        newCache()
        val request = DownloadRequest.Builder("legacy", Uri.parse("https://example.org/song")).build()
        fun row(state: Int) = Download(request, state, 0L, 0L, -1L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
        val file = commitSpan("legacy", 0L, 32L)
        assertNull(cache.playbackDownloadLength(row(Download.STATE_DOWNLOADING)))
        assertEquals(32L, cache.playbackDownloadLength(row(Download.STATE_COMPLETED)))
        file.writeBytes(ByteArray(16))
        assertNull(cache.playbackDownloadLength(row(Download.STATE_COMPLETED)))
    }

    private fun newCache() {
        cache = SimpleCache(
            tempFolder.root,
            NoOpCacheEvictor(),
            StandaloneDatabaseProvider(ApplicationProvider.getApplicationContext<Context>())
        )
    }

    /** Commits a span of [length] bytes at [position] under [key] and returns its file. */
    private fun commitSpan(key: String, position: Long, length: Long): File {
        cache.startReadWriteNonBlocking(key, position, length)
        val file = cache.startFile(key, position, length)
        file.writeBytes(ByteArray(length.toInt()))
        cache.commitFile(file, length)
        return file
    }

    @Test
    fun `a key with no indexed content is not a valid download`() {
        newCache()

        assertFalse(DownloadValidator.hasValidDownload(cache, "ABXtWqmArUU"))
    }

    @Test
    fun `a committed span with its intact file is a valid download`() {
        newCache()
        commitSpan("na47wMFfQCo", 0L, 4166806L)

        assertTrue(DownloadValidator.hasValidDownload(cache, "na47wMFfQCo"))
    }

    @Test
    fun `a span whose file was deleted is not a valid download`() {
        newCache()
        val file = commitSpan("niXNQ5dEcEA", 0L, 5233501L)
        assertTrue(file.delete())

        assertFalse(DownloadValidator.hasValidDownload(cache, "niXNQ5dEcEA"))
    }

    @Test
    fun `a span whose file was truncated is not a valid download`() {
        newCache()
        val file = commitSpan("CUCLNPOjPZw", 0L, 1000L)
        // Simulate partial corruption: keep only half the bytes
        file.writeBytes(ByteArray(500))

        assertFalse(DownloadValidator.hasValidDownload(cache, "CUCLNPOjPZw"))
    }

    @Test
    fun `intact spans with a leading or intermediate gap are incomplete`() {
        newCache()
        commitSpan("leading-gap", 500L, 500L)
        commitSpan("middle-gap", 0L, 500L)
        commitSpan("middle-gap", 750L, 250L)

        assertFalse(DownloadValidator.hasValidDownload(cache, "leading-gap"))
        assertFalse(DownloadValidator.hasValidDownload(cache, "middle-gap"))
    }

    @Test
    fun `a continuous prefix is incomplete when the expected end is known`() {
        newCache()
        val mediaId = "short-prefix"
        commitSpan(mediaId, 0L, 500L)
        val metadata = ContentMetadataMutations()
        ContentMetadataMutations.setContentLength(metadata, 1000L)
        cache.applyContentMetadataMutations(mediaId, metadata)

        assertFalse(DownloadValidator.hasValidDownload(cache, mediaId, expectedLength = 1000L))
        assertFalse(DownloadValidator.hasValidDownload(cache, mediaId))
    }

    @Test
    fun `a multi span download with one deleted file is not a valid download`() {
        newCache()
        val first = commitSpan("FS8p_F0Stog", 0L, 2000L)
        commitSpan("FS8p_F0Stog", 2000L, 3000L)
        assertTrue(DownloadValidator.hasValidDownload(cache, "FS8p_F0Stog"))
        first.delete()

        assertFalse(DownloadValidator.hasValidDownload(cache, "FS8p_F0Stog"))
    }
}
