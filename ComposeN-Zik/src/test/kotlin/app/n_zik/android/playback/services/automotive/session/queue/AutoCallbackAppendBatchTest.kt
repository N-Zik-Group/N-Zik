package app.n_zik.android.playback.services.automotive.session.queue

import java.util.concurrent.TimeUnit

import android.app.Application
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.session.MediaSession
import io.mockk.mockkStatic
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoCallbackAppendBatchTest {
    private lateinit var callback: AutoSessionCallback
    private lateinit var tree: AutoBrowseTree
    private lateinit var songs: SongTable
    @get:Rule val files = TemporaryFolder()
    private lateinit var cacheDatabase: StandaloneDatabaseProvider
    private lateinit var cache: SimpleCache
    private var excluded = listOf("blocked")
    private var originalDownloads: MutableStateFlow<Map<String, Download>>? = null

    @Before fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context
        mockkObject(NetworkQualityHelper, Database)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns false
        songs = mockk()
        every { Database.songTable } returns songs
        coEvery { songs.getAllDislikedIds() } answers { excluded }
        coEvery { songs.getSongsByDislikedArtists() } returns emptyList()
        coEvery { songs.getSongsByDislikedAlbums() } returns emptyList()
        cacheDatabase = StandaloneDatabaseProvider(context)
        cache = SimpleCache(files.newFolder(), NoOpCacheEvictor(), cacheDatabase)
        for (id in listOf("kept", "blocked")) {
            val metadata = ContentMetadataMutations()
            ContentMetadataMutations.setContentLength(metadata, 100L)
            cache.applyContentMetadataMutations(id, metadata)
            val hole = cache.startReadWrite(id, 0, 100)
            try {
                val file = cache.startFile(id, 0, 100)
                file.writeBytes(ByteArray(100))
                cache.commitFile(file, 100)
            } finally {
                cache.releaseHoleSpan(hole)
            }
        }
        // Use the mutable state seam rather than mocking this singleton getter: JVM
        // instrumentation of the trivial accessor is unreliable in the combined suite.
        originalDownloads = MyDownloadHelper.downloads
        MyDownloadHelper.downloads = MutableStateFlow(emptyMap())
        callback = AutoSessionCallback(context, Database, MyDownloadHelper)
        callback.binder = mockk<PlayerServiceModern.Binder>(relaxed = true).also {
            every { it.cache } returns cache
        }
        tree = AutoSessionCallback::class.java.getDeclaredField("autoBrowseTree").apply {
            isAccessible = true
        }.get(callback) as AutoBrowseTree
    }

    @After fun tearDown() {
        if (::callback.isInitialized) callback.release()
        if (::cache.isInitialized) cache.release()
        if (::cacheDatabase.isInitialized) cacheDatabase.close()
        originalDownloads?.let { MyDownloadHelper.downloads = it }
        unmockkAll()
    }

    @Test fun `bulk mixed append bounds policy queries and preserves canonical occurrences and fresh request policy`() {
        val parents = listOf(AutoSessionConstants.ID_SONGS_ALL, "${AutoSessionConstants.ID_SEARCH_SONGS}/AC/DC",
            "album/A", "playlist/VL42", "artist/A/videos", AutoSessionConstants.ID_SONGS_DISLIKED,
            AutoSessionConstants.ID_QUICK_PICKS, AutoSessionConstants.ID_SEARCH_VIDEOS)
        val request = mutableListOf<MediaItem>()
        val expected = mutableListOf<Int>()
        val captures = parents.mapIndexed { parentIndex, parent ->
            val rows = (0 until 80).map { index ->
                val key = listOf("blocked", "kept", "cold", "kept")[index % 4]
                val number = (index / 4 * parents.size + parentIndex) * 4 + index % 4
                MediaItem.Builder().setMediaId("context/$key").setUri("https://example.test/$key")
                    .setCustomCacheKey(key).setMediaMetadata(MediaMetadata.Builder().setIsPlayable(true)
                        .setIsBrowsable(false).setTrackNumber(number).build()).build()
            }
            tree.selectionStore.capture(parent, rows)
        }
        repeat(20) { batch ->
            captures.forEachIndexed { parentIndex, rows ->
                (0 until 4).forEach { offset ->
                    val number = (batch * parents.size + parentIndex) * 4 + offset
                    if (offset != 2 && (offset != 0 || parentIndex >= 2)) expected += number
                    request += rows[batch * 4 + offset]
                }
            }
        }
        fun append() = callback.onAddMediaItems(mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(), request)
            .get(15, TimeUnit.SECONDS)
        val first = append()
        assertEquals(expected, first.map { it.mediaMetadata.trackNumber })
        assertEquals(expected.size, first.size)
        coVerify(exactly = 1) { songs.getAllDislikedIds() }
        coVerify(exactly = 1) { songs.getSongsByDislikedArtists() }
        coVerify(exactly = 1) { songs.getSongsByDislikedAlbums() }
        excluded = emptyList()
        val fresh = append()
        assertEquals(request.indices.filter { it % 4 != 2 }, fresh.map { it.mediaMetadata.trackNumber })
        coVerify(exactly = 2) { songs.getAllDislikedIds() }
    }

    @Test fun `mixed append rechecks scanned tracks and preserves direct and captured occurrences`() {
        val context = RuntimeEnvironment.getApplication()
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        var scannedIds = setOf("local:42", "local:43")
        coEvery { context.scanDeviceLibrary(false) } answers { DeviceLibrarySnapshot(songIds = scannedIds) }
        fun track(id: String) = MediaItem.Builder().setMediaId("context/$id")
            .setUri("https://example.test/$id").setCustomCacheKey(id)
            .setMediaMetadata(MediaMetadata.Builder().setIsPlayable(true).setIsBrowsable(false).build())
            .build()
        val scanned = tree.selectionStore.capture(
            AutoSessionConstants.ID_SONGS_ALL, listOf(track("local:42"), track("local:43")),
        )
        val remote = tree.selectionStore.capture("album/A", listOf(track("kept"))).single()
        every { songs.findById("blocked") } returns flowOf(null)
        val direct = track("blocked")
        val request = mutableListOf(remote, scanned[0], direct, scanned[1], remote, direct)
        fun append() = callback.onAddMediaItems(mockk(), mockk(), request)
            .get(15, TimeUnit.SECONDS).map(MediaItem::mediaId)

        assertEquals(listOf("kept", "local:42", "blocked", "local:43", "kept", "blocked"), append())
        scannedIds = setOf("local:43")
        assertEquals(listOf("kept", "blocked", "local:43", "kept", "blocked"), append())
    }
}
