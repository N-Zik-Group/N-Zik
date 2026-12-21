package app.n_zik.android.feature.backup.exporting.dialog

import java.io.File

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.DefaultContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.test.core.app.ApplicationProvider
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.MediaInformation
import com.arthenica.ffmpegkit.MediaInformationSession
import com.arthenica.ffmpegkit.StreamInformation
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.Runs
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.RobolectricTestRunner

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.feature.player.components.lyrics.fetching.LyricsFileCodec
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Format
import app.n_zik.android.models.Song
import app.n_zik.android.integration.downloadable.native.FfmpegModule
import app.n_zik.android.integration.downloadable.catalog.ModuleState
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.ToastRelay

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ExportCacheDisplayNamesTest {
    @Rule @JvmField val tempFolder = TemporaryFolder()

    @Before fun setup() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun cleanup() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test fun `cache export reports complete partial failed and unprepared batches distinctly`() {
        mockkObject(ToastRelay)
        val result = R.string.export_cached_songs_result
        every { ToastRelay.s(result, 2, 0) } just Runs
        every { ToastRelay.w(result, 1, 1) } just Runs
        every { ToastRelay.e(result, 0, 2) } just Runs
        every { ToastRelay.e(R.string.export_cached_songs_prepare_failed) } just Runs

        ExportCacheDialog.reportBatchResult(2, 0)
        ExportCacheDialog.reportBatchResult(1, 1)
        ExportCacheDialog.reportBatchResult(0, 2)
        ExportCacheDialog.reportBatchResult(0, 0)

        verify(exactly = 1) { ToastRelay.s(result, 2, 0) }
        verify(exactly = 1) { ToastRelay.w(result, 1, 1) }
        verify(exactly = 1) { ToastRelay.e(result, 0, 2) }
        verify(exactly = 1) { ToastRelay.e(R.string.export_cached_songs_prepare_failed) }
    }

    @Test fun `cache LRC sidecar strips Lyricsfile storage metadata and keeps the timestamp`() {
        val imported = LyricsFileCodec.decode(
            """
            version: "1.0"
            metadata:
              title: Example
              artist: Example Artist
            lines:
              - text: First line
                start_ms: 1234
                end_ms: 4000
            """.trimIndent()
        )

        assertEquals(LyricsType.Synced, imported.type)
        assertEquals("[00:01.234]First line", ExportCacheDialog.toLrcSidecar(imported.type, imported.text))
    }

    // Join the export job so its progress, probe and document creation are observable.
    @Test fun `batch export names the output from the codec read under the download key`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val song = Song("modified:source-id", "modified:e:Title: live", "modified:Artist", "3:00", null)
        val downloadKey = "nzik-download:test:${song.id}"
        val bytes = ByteArray(100) { it.toByte() }
        val spanFile = tempFolder.newFile().also { it.writeBytes(bytes) }
        val request = DownloadRequest.Builder(song.id, Uri.parse("https://example.test/stream"))
            .setCustomCacheKey(downloadKey)
            .build()
        val download = Download(
            request, Download.STATE_COMPLETED, 0, 0, bytes.size.toLong(),
            Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
        )
        val formatTable = mockk<FormatTable>()
        val streamingCache = mockk<Cache>()
        val downloadCache = mockk<Cache>()
        val binder = mockk<PlayerServiceModern.Binder>()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        mockkObject(Database, FfmpegModule, MyDownloadHelper)
        every { Database.formatTable } returns formatTable
        every { formatTable.findBySongId(song.id) } returns flowOf(Format(song.id, mimeType = "audio/ogg", contentLength = 100))
        every { MyDownloadHelper.downloads } returns MutableStateFlow(mapOf(song.id to download))
        every { binder.cache } returns streamingCache
        every { binder.downloadCache } returns downloadCache
        every { streamingCache.getContentMetadata(song.id) } returns DefaultContentMetadata.EMPTY
        every { downloadCache.getContentMetadata(downloadKey) } returns DefaultContentMetadata.EMPTY
        every { downloadCache.getCachedSpans(downloadKey) } answers {
            assertTrue(StreamingCacheReaders.isReading(downloadCache, downloadKey))
            sortedSetOf(CacheSpan(downloadKey, 0, bytes.size.toLong(), 0, spanFile))
        }
        coEvery { FfmpegModule.ensureReady() } returns ModuleState.READY
        val audio = mockk<StreamInformation>()
        every { audio.type } returns "audio"
        every { audio.codec } returns "aac"
        val information = mockk<MediaInformation>()
        every { information.streams } returns listOf(audio)
        val probe = mockk<MediaInformationSession>()
        every { probe.mediaInformation } returns information
        mockkStatic(FFprobeKit::class)
        every { FFprobeKit.getMediaInformation(any()) } answers {
            assertArrayEquals(bytes, File(firstArg<String>()).readBytes())
            probe
        }
        mockkStatic(DocumentsContract::class)
        every { DocumentsContract.createDocument(any(), any(), any(), any()) } returns null
        val progress = mutableListOf<String>()
        var result: Pair<Int, Int>? = null

        ExportCacheDialog.batchExport(
            Uri.parse("content://test.documents/tree/root"), listOf(song), binder,
            onProgress = { _, _, title -> progress += title },
            onComplete = { success, failed -> result = success to failed },
        ).join()

        assertEquals(listOf("Title: live"), progress)
        verify(exactly = 1) { FFprobeKit.getMediaInformation(any()) }
        verify(exactly = 1) { DocumentsContract.createDocument(any(), any(), "audio/mp4", "Title_ live - Artist.m4a") }
        verify(exactly = 1) { formatTable.findBySongId("modified:source-id") }
        assertFalse(StreamingCacheReaders.isReading(downloadCache, downloadKey))
        assertEquals(0 to 1, result)
        assertEquals("modified:e:Title: live", song.title)
        assertEquals("modified:Artist", song.artistsText)
    }
    // Join the export jobs to check the output type chosen when the probe has no codec.
    @Test fun `legacy cache export uses the Room MIME hint only when the verified length matches`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val song = Song("legacy-export", "Cached song", "Artist", "3:00", null)
        val bytes = ByteArray(100) { it.toByte() }
        val cacheDatabase = StandaloneDatabaseProvider(context)
        val cache = SimpleCache(tempFolder.newFolder(), NoOpCacheEvictor(), cacheDatabase)
        try {
            val hole = cache.startReadWrite(song.id, 0, bytes.size.toLong())
            try {
                val span = cache.startFile(song.id, 0, bytes.size.toLong())
                span.writeBytes(bytes)
                cache.commitFile(span, bytes.size.toLong())
            } finally {
                cache.releaseHoleSpan(hole)
            }
            cache.applyContentMetadataMutations(song.id, ContentMetadataMutations().also {
                ContentMetadataMutations.setContentLength(it, bytes.size.toLong())
            })

            val binder = mockk<PlayerServiceModern.Binder>()
            val formatTable = mockk<FormatTable>()
            var roomLength = bytes.size.toLong()
            every { binder.cache } returns cache
            mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
            every { appContext() } returns context
            mockkObject(Database, FfmpegModule)
            every { Database.formatTable } returns formatTable
            every { formatTable.findBySongId(song.id) } answers {
                flowOf(Format(song.id, mimeType = "audio/ogg", contentLength = roomLength))
            }
            coEvery { FfmpegModule.ensureReady() } returns ModuleState.READY
            val probe = mockk<MediaInformationSession>()
            every { probe.mediaInformation } returns null
            mockkStatic(FFprobeKit::class)
            every { FFprobeKit.getMediaInformation(any()) } answers {
                assertArrayEquals(bytes, File(firstArg<String>()).readBytes())
                probe
            }
            mockkStatic(DocumentsContract::class)
            every { DocumentsContract.createDocument(any(), any(), any(), any()) } returns null

            suspend fun export() {
                ExportCacheDialog.batchExport(
                    Uri.parse("content://test.documents/tree/root"), listOf(song), binder,
                    onProgress = { _, _, _ -> },
                    onComplete = { _, _ -> },
                ).join()
            }

            export()
            verify(exactly = 1) { DocumentsContract.createDocument(any(), any(), "audio/ogg", "Cached song - Artist.ogg") }
            roomLength++
            export()
            verify(exactly = 1) { DocumentsContract.createDocument(any(), any(), "audio/mp4", "Cached song - Artist.m4a") }
        } finally {
            cache.release()
            cacheDatabase.close()
        }
    }

}
