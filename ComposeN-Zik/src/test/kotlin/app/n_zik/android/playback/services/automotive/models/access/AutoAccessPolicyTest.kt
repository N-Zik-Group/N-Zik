package app.n_zik.android.playback.services.automotive.models.access

import java.security.MessageDigest

import android.app.Application
import androidx.media3.common.MediaItem
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.playback.services.streaming.PlaybackRendition
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.storeStreamingRendition
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class AutoAccessPolicyTest {
    @get:Rule val files = TemporaryFolder()

    @After fun cleanup() = unmockkAll()

    private fun item(id: String, key: String = id) = MediaItem.Builder().setMediaId(id)
        .setUri("https://example.com/$key").setCustomCacheKey(key).build()

    @Test fun `offline radio commands can stop an active radio but cannot start one`() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        val binder = mockk<PlayerServiceModern.Binder>()
        every { binder.isRadioActive } returnsMany listOf(true, false)
        val policy = AutoAccessPolicy(RuntimeEnvironment.getApplication(), Database, MyDownloadHelper, binder)

        assertTrue(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
        assertFalse(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
        assertFalse(policy.allowsCommand(AutoSessionConstants.ACTION_TOGGLE_DOWNLOAD))
    }

    @Test fun `radio needs a remote seed only when starting`() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val binder = mockk<PlayerServiceModern.Binder>()
        val player = mockk<androidx.media3.common.Player>()
        every { binder.player } returns player
        every { binder.isRadioActive } returnsMany listOf(false, false, false, true)
        every { player.currentMediaItem } returnsMany listOf(null, item("local:9"), item("remote"))
        val policy = AutoAccessPolicy(RuntimeEnvironment.getApplication(), Database, MyDownloadHelper, binder)

        assertFalse(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
        assertFalse(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
        assertTrue(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
        assertTrue(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
    }

    // JUnit is synchronous; bridge the suspend access-policy query.
    @Test fun `offline accepts only completed downloads and local occurrences using canonical cache keys`() = runBlocking {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        val downloads = MyDownloadHelper
        val priorDownloads = downloads.downloads
        fun download(id: String, state: Int) = Download(DownloadRequest.Builder(id, Uri.parse("https://example.com/$id")).build(),
            state, 0L, 0L, 0L, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE)
        val complete = download("done", Download.STATE_COMPLETED)
        val pending = download("pending", Download.STATE_DOWNLOADING)
        downloads.downloads = MutableStateFlow(mapOf("done" to complete, "pending" to pending))
        try {
            val policy = AutoAccessPolicy(RuntimeEnvironment.getApplication(), Database, downloads, null)
            val rows = listOf(item("album/x/done", "done"), item("pending"), item("album/x/local:9", "local:9"), item("done"))
            assertEquals(listOf(0, 2, 3), policy.eligible(rows).map { it.index })
            val songs = listOf("done", "pending", "local:9", "done").map { app.n_zik.android.models.Song.makePlaceholder(it) }
            assertEquals(listOf("done", "local:9", "done"), policy.availableSongs(songs).map { it.id })
            assertFalse(policy.allowsCommand(AutoSessionConstants.ACTION_START_RADIO))
            assertFalse(policy.allowsCommand(AutoSessionConstants.ACTION_TOGGLE_DOWNLOAD))
            assertTrue(policy.allowsCommand(AutoSessionConstants.ACTION_TOGGLE_LIKE))
        } finally { downloads.downloads = priorDownloads }
    }

    // JUnit is synchronous; bridge the suspend access-policy query.
    @Test fun `offline accepts complete cache without looking up a Room format`() = runBlocking {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val cache = SimpleCache(files.newFolder(), NoOpCacheEvictor(), StandaloneDatabaseProvider(RuntimeEnvironment.getApplication()))
        every { binder.cache } returns cache
        val downloads = MyDownloadHelper
        val original = downloads.downloads
        downloads.downloads = MutableStateFlow(emptyMap())
        try {
            for ((id, bytes) in listOf("full" to 100, "partial" to 50, "unknown" to 100, "zero" to 100)) {
                val hole = requireNotNull(cache.startReadWriteNonBlocking(id, 0L, 100L))
                try {
                    val span = cache.startFile(id, 0L, bytes.toLong())
                    span.writeBytes(ByteArray(bytes))
                    cache.commitFile(span, bytes.toLong())
                } finally {
                    cache.releaseHoleSpan(hole)
                }
                if (id != "unknown") {
                    val metadata = ContentMetadataMutations()
                    ContentMetadataMutations.setContentLength(metadata, if (id == "zero") 0L else 100L)
                    cache.applyContentMetadataMutations(id, metadata)
                }
            }
            val policy = AutoAccessPolicy(RuntimeEnvironment.getApplication(), Database, downloads, binder)
            assertEquals(listOf(0, 4), policy.eligible(listOf(
                item("context/full", "full"), item("partial"), item("unknown"), item("zero"), item("full")
            )).map { it.index })
            val digest = MessageDigest.getInstance("SHA-256").digest(ByteArray(100)).toHexString()
            val identity = "251|audio/webm|100|sabr:123:$digest"
            cache.storeStreamingRendition("full", PlaybackRendition(
                identity, "HIGH", checkNotNull(formatFromRepresentation("full", identity)),
            ))
            val completed = Download(
                DownloadRequest.Builder("full", Uri.parse("https://example.com/full")).build(),
                Download.STATE_COMPLETED, 0, 0, 100, Download.STOP_REASON_NONE, Download.FAILURE_REASON_NONE,
            )
            cache.applyContentMetadataMutations("full", ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, identity))
            downloads.downloads.value = mapOf("full" to completed)
            assertEquals(setOf("full"), downloads.autoDownloads(cache).keys)
            val file = checkNotNull(cache.getCachedSpans("full").single().file)
            val modified = file.lastModified()
            file.writeBytes(ByteArray(100) { 1 })
            assertTrue(file.setLastModified(modified))
            assertTrue(downloads.autoDownloads(cache).isEmpty())
            downloads.downloads.value = emptyMap()
            assertTrue(policy.eligible(listOf(item("full"))).isEmpty())
            cache.removeResource("full")
            val replacement = checkNotNull(cache.startReadWriteNonBlocking("full", 0L, 100L))
            try {
                val repaired = cache.startFile("full", 0L, 100L)
                repaired.writeBytes(ByteArray(100))
                cache.storeStreamingRendition("full", PlaybackRendition(
                    identity, "HIGH", checkNotNull(formatFromRepresentation("full", identity)),
                ))
                cache.commitFile(repaired, 100L)
            } finally {
                cache.releaseHoleSpan(replacement)
            }
            assertEquals(1, policy.eligible(listOf(item("full"))).size)
        } finally {
            downloads.downloads = original
            cache.release()
        }
    }

    // JUnit is synchronous; bridge the suspend access-policy query.
    @Test fun `category actions reapply changing exclusions in captured order while detail disliked and quick picks retain policy`() = runBlocking {
        mockkObject(NetworkQualityHelper, DislikedExclusion)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        var excluded = setOf<String>()
        coEvery { DislikedExclusion.excludedSongIds(any(), any()) } answers { excluded }
        val policy = AutoAccessPolicy(RuntimeEnvironment.getApplication(), Database, mockk(), null)
        val rows = listOf(item("one"), item("context/two", "two"), item("one"))
        assertEquals(listOf(0, 1, 2), policy.eligible(rows, AutoSessionConstants.ID_SONGS_ALL).map { it.index })
        excluded = setOf("two")
        assertEquals(listOf(0, 2), policy.eligible(rows, AutoSessionConstants.ID_SONGS_ALL).map { it.index })
        for (parent in listOf("album/x", "artist/x", AutoSessionConstants.ID_SONGS_DISLIKED, AutoSessionConstants.ID_QUICK_PICKS)) {
            assertEquals(listOf(0, 1, 2), policy.eligible(rows, parent).map { it.index })
        }
    }
}
