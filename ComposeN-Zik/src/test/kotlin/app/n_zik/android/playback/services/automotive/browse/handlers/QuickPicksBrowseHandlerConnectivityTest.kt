package app.n_zik.android.playback.services.automotive.browse.handlers

import java.time.Duration
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowSystemClock
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import app.n_zik.android.feature.home.screen.shortcuts.quickPickQueue
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.EventTable
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.settings.options.LocalRecommendationsNumber
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.playEventsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.integration.widgets.refreshQuickPicksWidget
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.relatedPage

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class QuickPicksBrowseHandlerConnectivityTest {
    private lateinit var context: Application
    private lateinit var prefs: SharedPreferences
    private lateinit var originalPreferences: Map<String, *>
    private lateinit var originalCapabilities: NetworkCapabilities
    private val eventTable = mockk<EventTable>()
    private val downloads = MyDownloadHelper
    private var originalDownloads: MutableStateFlow<Map<String, Download>>? = null
    private val relatedSeed = "4NRXx6U8ABQ"
    private val local = Song.makePlaceholder("local:quick-pick").copy(title = "Local candidate")
    private val localItem = MediaItem.Builder().setMediaId("QUICK_PICKS/${local.id}").build()
    private val preferenceKeys = listOf(fullOfflineModeKey, playEventsTypeKey, parentalControlEnabledKey)

    @Before fun setUp() {
        QuickPicksRepository.clearSnapshotForTests()
        context = ApplicationProvider.getApplicationContext()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns context
        Dependencies.init(mainApplication)
        prefs = context.preferences
        originalPreferences = prefs.all.toMap()
        prefs.edit().apply { preferenceKeys.forEach(::remove) }.commit()
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        originalCapabilities = checkNotNull(manager.getNetworkCapabilities(manager.activeNetwork))
        setPhysicalOnline(true)

        mockkObject(Database, CancellableAutoMediaItemMapper)
        every { Database.eventTable } returns eventTable
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns flowOf(listOf(local))
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        coEvery { context.scanDeviceLibrary(false) } returns DeviceLibrarySnapshot(songIds = setOf(local.id))
        originalDownloads = downloads.downloads
        downloads.downloads = MutableStateFlow(emptyMap())
        mockkStatic("app.n_zik.android.integration.youtubelogin.YouTubeLoginStateKt")
        every { isYouTubeLoggedIn() } returns false
        mockkStatic("app.n_zik.innertube.requests.discovery.RelatedPageKt")
        coEvery { Innertube.relatedPage(any(), any()) } returns emptyRelatedPage()
        coEvery {
            CancellableAutoMediaItemMapper.mapSongToMediaItem(local, AutoSessionConstants.ID_QUICK_PICKS, true)
        } returns localItem
    }

    @After fun tearDown() {
        QuickPicksRepository.clearSnapshotForTests()
        prefs.edit().apply {
            preferenceKeys.forEach { key ->
                when (val value = originalPreferences[key]) {
                    is Boolean -> putBoolean(key, value)
                    is String -> putString(key, value)
                    null -> remove(key)
                    else -> error("Unexpected preference type for $key")
                }
            }
        }.commit()
        originalDownloads?.let { downloads.downloads = it }
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        shadowOf(manager).setNetworkCapabilities(checkNotNull(manager.activeNetwork), originalCapabilities)
        unmockkAll()
    }

    private fun setPhysicalOnline(online: Boolean) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = ShadowNetworkCapabilities.newInstance()
        shadowOf(capabilities).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            if (online) {
                addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
        }
        shadowOf(manager).setNetworkCapabilities(checkNotNull(manager.activeNetwork), capabilities)
    }

    // MockK's nullable suspend Result needs the same extra wrapper as QuickPicksBrowseHandlerTest.
    @Suppress("UNCHECKED_CAST")
    private fun emptyRelatedPage(): Result<Innertube.RelatedPage?>? =
        Result.success(Result.success(Innertube.RelatedPage(songs = emptyList()))) as Result<Innertube.RelatedPage?>?

    private suspend fun fetch(): List<MediaItem> = QuickPicksBrowseHandler().getChildren(
        AutoSessionConstants.ID_QUICK_PICKS, context, Database, downloads, null,
    )

    private suspend fun assertLocalStillEligibleOffline() {
        assertTrue(local.isLocal)
        assertTrue(localItem.isLocal)
        assertEquals(listOf(localItem), AutoAccessPolicy(context, Database, downloads, null)
            .eligible(listOf(localItem)).map { it.value })
    }

    // JUnit bridges the three suspend consumers with the same simulated device.
    @Test(timeout = 15_000)
    fun `Home publication replaces cold picks in Auto and widget order without refetching`() = runBlocking {
        mockkStatic("app.n_zik.android.integration.widgets.HomeWidgetReceiverKt")
        every { refreshQuickPicksWidget(any()) } returns Unit
        val remote = Song.makePlaceholder("remote-pick").copy(title = "Remote")
        val remoteItem = MediaItem.Builder().setMediaId("QUICK_PICKS/${remote.id}").build()
        coEvery {
            CancellableAutoMediaItemMapper.mapSongToMediaItem(remote, AutoSessionConstants.ID_QUICK_PICKS, false)
        } returns remoteItem
        assertEquals(listOf(local), QuickPicksRepository.widgetSongs(context))
        val source = QuickPicksRepository.Source(PlayEventsType.MostPlayed, LocalRecommendationsNumber.SixQ.value, false)
        fun publish(slots: List<Song?>) {
            QuickPicksRepository.publishHome(
                currentHomeAccountIdentity(), Innertube.browseSessionGeneration.value, getActiveProfile(context),
                source, true, listOf(local), slots, pending = slots.contains(null),
                onChanged = ::refreshQuickPicksWidget,
            )
        }
        val middle = Song.makePlaceholder("middle").copy(title = "Second")
        val middleItem = MediaItem.Builder().setMediaId("QUICK_PICKS/${middle.id}").build()
        coEvery {
            CancellableAutoMediaItemMapper.mapSongToMediaItem(middle, AutoSessionConstants.ID_QUICK_PICKS, false)
        } returns middleItem
        publish(listOf(remote, null, local))
        val auto = async(start = CoroutineStart.UNDISPATCHED) { fetch() }
        val widget = async { QuickPicksRepository.widgetSongs(context) }
        assertFalse(auto.isCompleted)
        publish(listOf(remote, middle, local))
        assertEquals(listOf(remote, middle, local), widget.await())
        assertEquals(listOf(remoteItem, middleItem, localItem), auto.await())
        publish(listOf(local, remote))
        publish(listOf(local, remote))
        assertEquals(listOf(local, remote), QuickPicksRepository.widgetSongs(context))
        assertEquals(listOf(localItem, remoteItem), fetch())
        verify(exactly = 3) { refreshQuickPicksWidget(any()) }
        coVerify(exactly = 1) { Innertube.relatedPage(any(), any()) }
        prefs.edit().putBoolean(parentalControlEnabledKey, true).commit()
        assertTrue(QuickPicksRepository.currentSongs(true).isEmpty())
    }

    // Bridge the suspend widget and tap paths on the same Robolectric clock.
    @Test(timeout = 15_000)
    fun `widget and tap queue drop remote rows on disconnect and refresh expired history`() = runBlocking {
        val local = Song.makePlaceholder("local:101").copy(title = "First")
        val second = Song.makePlaceholder("local:102").copy(title = "Second")
        val remote = Song.makePlaceholder("stream-only").copy(title = "Remote")
        coEvery { context.scanDeviceLibrary(false) } returns DeviceLibrarySnapshot(songIds = setOf(local.id, second.id))
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns flowOf(listOf(remote, second, local))
        assertTrue(remote in QuickPicksRepository.widgetSongs(context))
        setPhysicalOnline(false)
        val offline = QuickPicksRepository.widgetSongs(context)
        assertEquals(setOf(second, local), offline.toSet())
        assertEquals(offline.map { it.id }, quickPickQueue(context).map { it.mediaId })
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns flowOf(listOf(local))
        assertEquals(offline, QuickPicksRepository.widgetSongs(context))
        ShadowSystemClock.advanceBy(Duration.ofMinutes(30))
        assertEquals(listOf(local), QuickPicksRepository.widgetSongs(context))
        assertEquals(listOf(local.id), quickPickQueue(context).map { it.mediaId })
        coVerify(exactly = 1) { Innertube.relatedPage(any(), any()) }
    }

    // JUnit bridges the suspend widget loader with a bounded offline test.
    @Test(timeout = 15_000)
    fun `offline widget keeps scanned files and skips undownloaded history and providers`() = runBlocking {
        prefs.edit().putBoolean(fullOfflineModeKey, true).commit()
        every { eventTable.findSongsMostPlayedBetween(any(), any(), any()) } returns
            flowOf(listOf(Song.makePlaceholder("stream-only"), local))
        assertEquals(listOf(local), QuickPicksRepository.widgetSongs(context))
        coVerify(exactly = 0) { Innertube.relatedPage(any(), any()) }
    }

    // JUnit bridges the suspend handler for a missing device file.
    @Test(timeout = 15_000)
    fun `online discovery omits missing local files from old history`() = runBlocking {
        coEvery { context.scanDeviceLibrary(false) } returns DeviceLibrarySnapshot(songIds = emptySet())

        assertEquals(emptyList<String>(), fetch().map { it.mediaId })
        coVerify(exactly = 0) {
            CancellableAutoMediaItemMapper.mapSongToMediaItem(any(), any<String>(), any())
        }
    }

    // JUnit is synchronous; bridge the suspend handler with a bounded coroutine scope.
    @Test(timeout = 15_000)
    fun `online discovery keeps the local candidate without synthetic actions`() = runBlocking {
        withTimeout(5_000) {
            assertTrue(NetworkQualityHelper.isNetworkConnected(context))
            assertEquals(listOf(localItem.mediaId), fetch().map { it.mediaId })
            coVerify(exactly = 1) { Innertube.relatedPage(videoId = relatedSeed, setLogin = false) }
            coVerify(exactly = 1) {
                CancellableAutoMediaItemMapper.mapSongToMediaItem(local, AutoSessionConstants.ID_QUICK_PICKS, true)
            }
        }
    }

    // JUnit is synchronous; bridge the gated provider without sleeping or creating an unowned scope.
    @Test(timeout = 15_000)
    fun `physical connectivity loss during provider fetch drops even eligible local discovery before artwork`() = runBlocking {
        withTimeout(5_000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            coEvery { Innertube.relatedPage(videoId = relatedSeed, setLogin = false) } coAnswers {
                assertTrue(NetworkQualityHelper.isNetworkConnected(context))
                entered.complete(Unit)
                release.await()
                emptyRelatedPage()
            }
            val result = async { fetch() }
            entered.await()
            assertFalse(result.isCompleted)
            setPhysicalOnline(false)
            assertFalse(NetworkQualityHelper.isNetworkConnected(context))
            assertLocalStillEligibleOffline()
            release.complete(Unit)
            assertTrue(result.await().isEmpty())
            coVerify(exactly = 1) { Innertube.relatedPage(videoId = relatedSeed, setLogin = false) }
            coVerify(exactly = 0) {
                CancellableAutoMediaItemMapper.mapSongToMediaItem(any(), any<String>(), any())
            }
        }
    }

    // JUnit is synchronous; bridge the gated artwork mapper with structured, bounded cancellation.
    @Test(timeout = 15_000)
    fun `forced offline during local artwork mapping drops discovery despite physical connectivity`() = runBlocking {
        withTimeout(5_000) {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            coEvery {
                CancellableAutoMediaItemMapper.mapSongToMediaItem(local, AutoSessionConstants.ID_QUICK_PICKS, true)
            } coAnswers {
                assertTrue(NetworkQualityHelper.isNetworkConnected(context))
                entered.complete(Unit)
                release.await()
                localItem
            }
            val result = async { fetch() }
            entered.await()
            assertFalse(result.isCompleted)
            prefs.edit().putBoolean(fullOfflineModeKey, true).commit()
            assertFalse(NetworkQualityHelper.isNetworkConnected(context))
            assertLocalStillEligibleOffline()
            release.complete(Unit)
            assertTrue(result.await().isEmpty())
            prefs.edit().remove(fullOfflineModeKey).commit()
            assertTrue(NetworkQualityHelper.isNetworkConnected(context))
            coVerify(exactly = 1) {
                CancellableAutoMediaItemMapper.mapSongToMediaItem(local, AutoSessionConstants.ID_QUICK_PICKS, true)
            }
        }
    }
}
