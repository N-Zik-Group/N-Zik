package app.n_zik.android.playback.services.cache

import android.app.Application
import android.content.ContextWrapper
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.streaming.createBackgroundMusicDataSourceFactory
import app.n_zik.android.playback.services.streaming.createDataSourceFactory
import app.n_zik.android.playback.services.streaming.storeStreamingRendition
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.profiles.storage.mediaCacheDir
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.core.media.options.AudioQualityFormat
import app.n_zik.android.models.Format
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ActiveStreamingCleanupTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `cache spans resolve through a verified physical alias only`() {
        val root = temporary.newFolder("canonical").canonicalFile
        val alias = temporary.newFolder("alias").canonicalFile
        val unrelated = temporary.newFolder("unrelated").canonicalFile
        val span = "2/10.0.1.v3.exo"
        val physicalIds = mapOf(
            root to "dev:100", alias to "dev:100", unrelated to "dev:300",
            root.resolve("2") to "dev:101", alias.resolve("2") to "dev:101", unrelated.resolve("2") to "dev:301",
            root.resolve(span) to "dev:102", alias.resolve(span) to "dev:102", unrelated.resolve(span) to "dev:302",
        )
        fun normalized(file: File) = ActiveStreamingCleanup.normalizeSpanFile(root, file) { path, _ ->
            physicalIds.getValue(path)
        }

        assertEquals(root.resolve(span), normalized(alias.resolve(span)))
        assertThrows(IllegalStateException::class.java) { normalized(unrelated.resolve(span)) }
        assertThrows(IllegalStateException::class.java) {
            ActiveStreamingCleanup.normalizeSpanFile(root, alias.resolve(span)) { path, _ ->
                if (path == alias.resolve(span)) "dev:303" else physicalIds.getValue(path)
            }
        }
    }

    @Test
    fun `cleanup excludes open and playing keys and rechecks keys opened after confirmation`() {
        val files = temporary.newFolder("files")
        val cache = temporary.newFolder("cache")
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir(): File = files
            override fun getCacheDir(): File = cache
        }
        val owner = checkNotNull(profileStorageIdentity(context, DEFAULT_PROFILE_ID))
        val root = checkNotNull(mediaCacheDir(context, owner.id)).canonicalFile
        val database = StandaloneDatabaseProvider(context)
        val streaming = SimpleCache(root, NoOpCacheEvictor(), database)
        val downloads = SimpleCache(temporary.newFolder("downloads"), NoOpCacheEvictor(), database)
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        val service = mockk<PlayerServiceModern>()
        every { service.cache } returns streaming
        every { service.downloadCache } returns downloads
        every { service.applicationContext } returns context
        every { service.audioQualityFormat } returns AudioQualityFormat.High
        val priorDownloads = MyDownloadHelper.downloads
        MyDownloadHelper.downloads = MutableStateFlow(emptyMap())
        try {
            for (key in listOf("open", "playing", "old")) addSpan(streaming, key)
            streaming.storeStreamingRendition(
                "old", PlaybackRendition("251|audio/webm|5|0", "HIGH", Format("old", contentLength = 5)),
            )
            val bound = ActiveStreamingCleanup.BoundCache(owner, root, streaming)
            StreamingCacheReaders.acquire(streaming, "open").use {
                val target = checkNotNull(ActiveStreamingCleanup.capture(context, owner, bound, "playing"))
                assertTrue(target.spans.keys == setOf("old"))
                val spec = DataSpec.Builder().setUri("https://example.test/watch?v=old").setKey("old").setLength(5).build()
                for (factory in listOf(service.createDataSourceFactory(), service.createBackgroundMusicDataSourceFactory())) {
                    val source = factory.createDataSource()
                    try {
                        assertTrue(source.open(spec) == 5L)
                        assertTrue(StreamingCacheReaders.isReading(streaming, "old"))
                        assertFalse(StreamingCacheReaders.isReading(downloads, "old"))
                        assertFalse(ActiveStreamingCleanup.execute(context, target, bound, "playing"))
                        assertTrue(streaming.isCached("old", 0, 5))
                    } finally {
                        source.close()
                    }
                    assertFalse(StreamingCacheReaders.isReading(streaming, "old"))
                }
                assertTrue(ActiveStreamingCleanup.execute(context, target, bound, "playing"))
                assertFalse(streaming.isCached("old", 0, 5))
                assertTrue(streaming.isCached("playing", 0, 5))
                assertTrue(streaming.isCached("open", 0, 5))
            }
            val stoppedTarget = checkNotNull(
                ActiveStreamingCleanup.capture(context, owner, bound, "playing", includeReading = true),
            )
            assertEquals(setOf("open", "playing"), stoppedTarget.spans.keys)
            addSpan(streaming, "new")
            StreamingCacheReaders.acquire(streaming, "playing").use {
                assertEquals(
                    ActiveStreamingCleanup.Outcome.BUSY,
                    ActiveStreamingCleanup.removeConfirmed(context, stoppedTarget, bound, playing = null),
                )
            }
            addSpan(downloads, "playing")
            val request = DownloadRequest.Builder("playing", Uri.parse("https://example.test/watch?v=playing")).build()
            MyDownloadHelper.downloads.value = mapOf("playing" to Download(
                request, Download.STATE_COMPLETED, 0L, 0L, 5L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
            ))
            val downloadedSource = service.createDataSourceFactory().createDataSource()
            try {
                val spec = DataSpec.Builder().setUri("https://example.test/watch?v=playing")
                    .setKey("playing").setLength(5).build()
                assertEquals(5L, downloadedSource.open(spec))
                assertTrue(StreamingCacheReaders.isReading(downloads, "playing"))
                assertFalse(StreamingCacheReaders.isReading(streaming, "playing"))
                assertEquals(
                    ActiveStreamingCleanup.Outcome.COMPLETED,
                    ActiveStreamingCleanup.removeConfirmed(context, stoppedTarget, bound, playing = null),
                )
                assertTrue(downloads.isCached("playing", 0, 5))
            } finally {
                downloadedSource.close()
            }
            assertTrue(streaming.isCached("new", 0, 5))
            assertFalse(streaming.isCached("playing", 0, 5))
        } finally {
            MyDownloadHelper.downloads = priorDownloads
            downloads.release()
            streaming.release()
            database.close()
        }
    }

    @Test
    fun `confirmed cleanup keeps new spans for a confirmed key and clears touched old spans`() {
        val cacheDirectory = temporary.newFolder("owner-cache")
        val filesDirectory = temporary.newFolder("owner-files")
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir(): File = filesDirectory
            override fun getCacheDir(): File = cacheDirectory
        }
        val owner = checkNotNull(profileStorageIdentity(context, DEFAULT_PROFILE_ID))
        val root = checkNotNull(mediaCacheDir(context, owner.id)).canonicalFile
        val database = StandaloneDatabaseProvider(context)
        val changes = StreamingCacheChanges()
        val streaming = SimpleCache(root, changes.evictor(LeastRecentlyUsedCacheEvictor(100)), database)
        val bound = ActiveStreamingCleanup.BoundCache(owner, root, streaming, changes::originOf)
        try {
            addSpan(streaming, "append")
            addSpan(streaming, "replace")
            val target = checkNotNull(ActiveStreamingCleanup.capture(context, owner, bound, playing = null, includeReading = true))
            val touched = streaming.startReadWrite("append", 0, 5)
            assertSame(target.spans.getValue("append").single().origin, synchronized(streaming) { changes.originOf(touched) })
            addSpan(streaming, "append", position = 5)
            streaming.removeResource("replace")
            addSpan(streaming, "replace")
            assertEquals(ActiveStreamingCleanup.Outcome.TARGET_CHANGED,
                ActiveStreamingCleanup.removeConfirmed(context, target, bound = null, playing = null))
            assertEquals(15L, streaming.cacheSpace)

            assertEquals(ActiveStreamingCleanup.Outcome.COMPLETED,
                ActiveStreamingCleanup.removeConfirmed(context, target, bound, playing = null))
            assertFalse(streaming.isCached("append", 0, 5))
            assertTrue(streaming.isCached("append", 5, 5))
            assertTrue(streaming.isCached("replace", 0, 5))
        } finally {
            synchronized(streaming) {
                changes.close()
                streaming.release()
            }
            database.close()
        }
    }

    private fun addSpan(cache: SimpleCache, key: String, position: Long = 0) {
        val hole = cache.startReadWrite(key, position, 5)
        try {
            val file = cache.startFile(key, position, 5)
            file.writeText("audio")
            cache.commitFile(file, 5)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
