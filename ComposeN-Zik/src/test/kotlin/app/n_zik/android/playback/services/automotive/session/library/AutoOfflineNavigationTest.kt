package app.n_zik.android.playback.services.automotive.session.library

import java.util.concurrent.TimeUnit

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.test.core.app.ApplicationProvider
import io.mockk.Called
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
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

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.session.selection.AutoPlaylistPlaybackSource
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.EventTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.getProfileLocalSongs
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.home.screen.songs.historySongsFlow
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.collections.DislikedExclusion
import app.n_zik.android.playback.services.automotive.browse.handlers.PlaylistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.QuickPicksBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.RootBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.SongsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoEncryptedHomeBrowsePreference
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoHomeBrowsePreference
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeAlbums
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeArtists
import app.n_zik.android.playback.services.automotive.browse.handlers.loadAutoHomeSongs
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.session.library.AutoOfflineNavigationTestFixtures.assertSearch
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.excludeDislikedAlbumsKey
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.playEventsTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showFavoritesArtistKey
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.settings.showHistoryPlaylistsKey
import app.n_zik.android.data.settings.showOnDevicePlaylistKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.data.settings.ytCookieExpiredKey
import app.n_zik.android.data.settings.ytCookieKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoOfflineNavigationTest {
    internal lateinit var app: Application
        private set
    internal lateinit var callback: AutoSessionCallback
    internal val downloads = mockk<MyDownloadHelper>()
    internal val database = mockk<Database>()
    internal val session = mockk<MediaLibrarySession>(relaxed = true)
    internal val controller = mockk<MediaSession.ControllerInfo>(relaxed = true)

    @Before fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        app.preferences.edit().remove(fullOfflineModeKey).commit()
        callback = AutoSessionCallback(app, database, downloads)
        setPhysicalOnline(true)
    }

    @After fun cleanup() {
        callback.release()
        app.preferences.edit().remove(fullOfflineModeKey).commit()
        setPhysicalOnline(true)
        unmockkAll()
    }

    internal fun setPhysicalOnline(online: Boolean) {
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = ShadowNetworkCapabilities.newInstance()
        val shadow = shadowOf(capabilities)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
        if (online) {
            shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        shadowOf(manager).setNetworkCapabilities(checkNotNull(manager.activeNetwork), capabilities)
    }

    // JUnit is synchronous; bridge the suspend browse handler without touching playback.
    private fun rootIds() = runBlocking {
        RootBrowseHandler().getChildren(PlayerServiceModern.ROOT, app, database, downloads, null).map { it.mediaId }
    }

    private fun assertLocalRoots() {
        assertEquals(listOf(PlayerServiceModern.SONG, PlayerServiceModern.ARTIST,
            PlayerServiceModern.ALBUM, PlayerServiceModern.PLAYLIST), rootIds())
    }

    @Test fun `physical offline preserves discovery and local library search`() =
        assertPolicyRoundTrip(forced = false)

    @Test fun `forced offline with validated wifi removes discovery and disabling restores capabilities`() =
        assertPolicyRoundTrip(forced = true)

    @Test fun `root respects saved phone tab order and visibility`() {
        val preferences = app.preferences
        val disabledArtistKey = "hometab_artists_enabled"
        preferences.edit()
            .putString(homeTabsOrderKey, """["playlists","artists","albums","songs","quickpicks"]""")
            .putBoolean(enableQuickPicksPageKey, false)
            .putBoolean(disabledArtistKey, false)
            .commit()
        try {
            assertEquals(listOf(PlayerServiceModern.PLAYLIST, PlayerServiceModern.ALBUM, PlayerServiceModern.SONG), rootIds())
            preferences.edit().putBoolean(disabledArtistKey, true).commit()
            assertEquals(
                listOf(PlayerServiceModern.PLAYLIST, PlayerServiceModern.ARTIST, PlayerServiceModern.ALBUM, PlayerServiceModern.SONG),
                rootIds(),
            )
        } finally {
            preferences.edit().remove(homeTabsOrderKey).remove(enableQuickPicksPageKey).remove(disabledArtistKey).commit()
        }
    }

    @Test fun `disabled phone categories cannot be opened through a retained automotive route`() {
        val prefs = app.preferences
        prefs.edit()
            .putString(excludeDislikedSongsKey, DislikeMode.Disabled.name)
            .putString(excludeDislikedAlbumsKey, DislikeMode.Disabled.name)
            .putBoolean(showFavoritesArtistKey, false)
            .commit()
        try {
            // Exercise the suspend category loaders used by browse and queue fallback.
            runBlocking {
                assertTrue(loadAutoHomeSongs(app, database, downloads, null, AutoSessionConstants.ID_SONGS_DISLIKED, emptySet()).isEmpty())
                assertTrue(loadAutoHomeAlbums(app, database, AutoSessionConstants.ID_ALBUMS_DISLIKED).isEmpty())
                assertTrue(loadAutoHomeArtists(app, database, AutoSessionConstants.ID_ARTISTS_FAVORITES).isEmpty())
            }
            verify { database wasNot Called }
        } finally {
            prefs.edit().remove(excludeDislikedSongsKey).remove(excludeDislikedAlbumsKey).remove(showFavoritesArtistKey).commit()
        }
    }

    @Test fun `home preference changes invalidate automotive browse while unrelated settings do not`() {
        assertTrue(isAutoHomeBrowsePreference(homeTabsOrderKey))
        assertTrue(isAutoHomeBrowsePreference(showHistoryAlbumsKey))
        assertTrue(isAutoHomeBrowsePreference(showHistoryArtistsKey))
        assertTrue(isAutoHomeBrowsePreference(showHistoryPlaylistsKey))
        assertTrue(isAutoHomeBrowsePreference(Preference.HOME_ON_DEVICE_ALBUMS_SORT_ORDER.key))
        assertTrue(isAutoHomeBrowsePreference("PlaylistSongsSortBy_42"))
        assertTrue(isAutoHomeBrowsePreference(excludeDislikedSongsKey))
        assertTrue(isAutoHomeBrowsePreference(playEventsTypeKey))
        assertTrue(isAutoHomeBrowsePreference("LocalRecommandationsNumber"))
        assertFalse(isAutoHomeBrowsePreference("homeSongsToolbarOrder"))
        assertFalse(isAutoHomeBrowsePreference("coverDimmingOpacity"))
    }

    @Test fun `YouTube source availability changes invalidate automotive browse from both preference stores`() {
        assertTrue(isAutoHomeBrowsePreference(useLoginForBrowseKey))
        assertTrue(isAutoHomeBrowsePreference(ytCookieExpiredKey))
        assertTrue(isAutoEncryptedHomeBrowsePreference(enableYouTubeLoginKey))
        assertTrue(isAutoEncryptedHomeBrowsePreference(enableYouTubeSyncKey))
        assertTrue(isAutoEncryptedHomeBrowsePreference(ytCookieKey))
        assertTrue(isAutoEncryptedHomeBrowsePreference(null))
        assertFalse(isAutoEncryptedHomeBrowsePreference(useLoginForBrowseKey))
    }

    @Test fun `Android Auto All uses the saved device priority and reevaluates available files`() {
        val songs = mockk<SongTable>()
        every { database.songTable } returns songs
        val candidates = listOf("abcdefghij1", "local:2", "cdefghijkl2", "local:4").map { id ->
            Song(id, id, null, null, null, totalPlayTimeMs = 120_000L)
        }
        every { songs.sortAll(SongSortBy.Title, SortOrder.Ascending, any(), false, false) } returns flowOf(candidates)
        var snapshot = DeviceLibrarySnapshot(songIds = setOf("local:2", "local:4"))
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        coEvery { app.scanDeviceLibrary(false) } answers { snapshot }

        val by = Preference.HOME_SONGS_SORT_BY.key
        val order = Preference.HOME_SONGS_SORT_ORDER.key
        val prefs = app.preferences
        prefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).putString(by, SongSortBy.OnDevice.name).commit()
        try {
            // The test invokes the same suspend loader used by Auto browse and playback.
            fun load(direction: SortOrder): List<String> {
                prefs.edit().putString(order, direction.name).commit()
                return runBlocking {
                    loadAutoHomeSongs(app, database, downloads, null, AutoSessionConstants.ID_SONGS_ALL, emptySet())
                        .map(Song::id)
                }
            }
            assertEquals(listOf("local:2", "local:4", "abcdefghij1", "cdefghijkl2"), load(SortOrder.Ascending))
            assertEquals(listOf("abcdefghij1", "cdefghijkl2", "local:2", "local:4"), load(SortOrder.Descending))
            snapshot = DeviceLibrarySnapshot(songIds = setOf("local:4"))
            assertEquals(listOf("local:4", "abcdefghij1", "cdefghijkl2"), load(SortOrder.Ascending))
        } finally {
            prefs.edit().remove(DEVICE_LIBRARY_ENABLED_KEY).remove(by).remove(order).commit()
        }
    }

    // JUnit waits for the same suspend loader that backs browse, queue and folder counts.
    private fun songTest(block: suspend () -> Unit) = runBlocking { block() }

    @Test fun `invalid song routes reject the request before library or download reads`() = songTest {
        val by = Preference.HOME_SONGS_SORT_BY.key
        app.preferences.edit().putString(by, SongSortBy.Downloaded.name).commit()
        try {
            for (id in listOf("SONGS_UNKNOWN", "SONGS_ALL_ORIGIN_invalid", "SONGS_ALL_ORIGIN_YoutubeLibrary")) {
                assertTrue(SongsBrowseHandler().getChildren(id, app, database, downloads, null).isEmpty())
                assertTrue(loadAutoHomeSongs(app, database, downloads, null, id, emptySet()).isEmpty())
            }
            verify { database wasNot Called }
            verify { downloads wasNot Called }
        } finally {
            app.preferences.edit().remove(by).commit()
        }
    }

    @Test fun `disabled or malformed device folders skip exclusions and stored and scanned songs`() = songTest {
        val root = AutoSessionConstants.ID_SONGS_DEVICE_FOLDERS
        val prefs = app.preferences
        val device = profileDataPrefs(app, getActiveProfile(app))
        mockkObject(DislikedExclusion)
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt", "app.n_zik.android.data.ondevice.ProfileLocalSongsKt")
        val handler = SongsBrowseHandler()
        suspend fun reject(id: String) {
            assertTrue(id, handler.getChildren(id, app, database, downloads, null).isEmpty())
        }
        try {
            prefs.edit().putBoolean(showOnDevicePlaylistKey, true).putBoolean(showFoldersOnDeviceKey, true).commit()
            device.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, false).commit()
            reject(root)
            device.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).commit()
            for (key in listOf(showOnDevicePlaylistKey, showFoldersOnDeviceKey)) {
                prefs.edit().putBoolean(key, false).commit()
                reject("$root/Music%2FLive")
                prefs.edit().putBoolean(key, true).commit()
            }
            for (token in listOf("Music/Live", "/Music", "Music/", "/")) reject("$root/$token")
            coVerify(exactly = 0) { DislikedExclusion.excludedSongIds(any(), any()) }
            verify { database wasNot Called }
            verify(exactly = 0) { any<Context>().getProfileLocalSongs(any(), any(), any()) }
            coVerify(exactly = 0) { any<Context>().scanDeviceLibrary(any()) }
        } finally {
            device.edit().remove(DEVICE_LIBRARY_ENABLED_KEY).commit()
            prefs.edit().remove(showOnDevicePlaylistKey).remove(showFoldersOnDeviceKey).commit()
        }
    }

    @Test fun `all songs count skips download ordering but keeps browse eligibility and queue exclusions`() = songTest {
        val table = mockk<SongTable>()
        every { database.songTable } returns table
        val track = Song("abcdefghij1", "Track", null, null, null, totalPlayTimeMs = 20L)
        val disliked = track.copy(id = "abcdefghij2", likedAt = -1L)
        val excluded = track.copy(id = "abcdefghij3")
        val candidates = listOf(disliked, track, excluded, track.copy(id = "local:4"))
        every { table.sortAll(SongSortBy.DateAdded, SortOrder.Ascending, excludeHidden = true) } returns flowOf(candidates)
        every { table.sortAll(SongSortBy.Title, SortOrder.Ascending, excludeHidden = true) } returns flowOf(candidates)
        val by = Preference.HOME_SONGS_SORT_BY.key
        app.preferences.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, false).putString(by, SongSortBy.Downloaded.name).commit()
        try {
            suspend fun load(count: Boolean = false, queue: Boolean = false) = loadAutoHomeSongs(
                app, database, downloads, null, AutoSessionConstants.ID_SONGS_ALL, setOf(excluded.id),
                queueAction = queue, countOnly = count,
            )
            val counted = load(count = true)
            assertEquals(listOf(track), counted)
            verify { downloads wasNot Called }
            every { downloads.getDownloadManager(app) } returns mockk()
            every { downloads.boundDownloadCache() } returns null
            every { downloads.downloads } returns MutableStateFlow(emptyMap())
            assertEquals(counted, load())
            assertEquals(listOf(disliked, track), load(queue = true))
            verify(exactly = 2) { downloads.boundDownloadCache() }
        } finally {
            app.preferences.edit().remove(DEVICE_LIBRARY_ENABLED_KEY).remove(by).commit()
        }
    }

    @Test fun `custom History count uses the same filtered history flow as browse`() = songTest {
        val song = Song("abcdefghij1", "Track", null, null, null)
        val by = Preference.HOME_SONGS_HISTORY_SORT_BY.key
        val order = Preference.HOME_SONGS_HISTORY_SORT_ORDER.key
        app.preferences.edit().putString(by, SongSortBy.Title.name).putString(order, SortOrder.Ascending.name).commit()
        mockkStatic(::historySongsFlow)
        every { historySongsFlow(SongSortBy.Title, SortOrder.Ascending, emptySet()) } returns flowOf(listOf(song))
        try {
            for (count in listOf(true, false)) {
                assertEquals(listOf(song), loadAutoHomeSongs(
                    app, database, downloads, null, AutoSessionConstants.ID_SONGS_HISTORY, emptySet(), countOnly = count,
                ))
            }
            verify { downloads wasNot Called }
        } finally {
            app.preferences.edit().remove(by).remove(order).commit()
        }
    }

    @Test fun `offline Top skips unavailable leaders before taking the ten playable downloads`() = songTest {
        val events = mockk<EventTable>()
        every { database.eventTable } returns events
        val candidates = (1..21).map { Song("song-$it", "Track $it", null, null, null) }
        every { events.findSongsMostPlayedBetween(any(), any(), any()) } answers {
            flowOf(candidates.take(thirdArg()))
        }
        val completed = candidates.drop(10).associate { it.id to AutoPlaylistActionTestFixtures.download(it.id) }
        every { downloads.downloads } returns MutableStateFlow(completed)
        every { downloads.boundDownloadCache() } returns null
        setPhysicalOnline(false)
        val rows = loadAutoHomeSongs(app, database, downloads, null, AutoSessionConstants.ID_SONGS_TOP, emptySet())
        assertEquals(candidates.subList(10, 20), rows)
        assertEquals(rows, loadAutoHomeSongs(
            app, database, downloads, null, AutoSessionConstants.ID_SONGS_TOP, emptySet(), countOnly = true,
        ))
    }

    @Test fun `Android Auto Top fills ten eligible slots after dropping two unavailable local leaders`() {
        val events = mockk<EventTable>()
        every { database.eventTable } returns events
        val local = Song("local:1", "Local track", null, null, null)
        val remote = (1..10).map { Song("online-$it", "Track $it", null, null, null) }
        every { events.findSongsMostPlayedBetween(any(), any(), any()) } answers {
            flowOf((listOf(local, local.copy(id = "local:2")) + remote).take(thirdArg()))
        }
        app.preferences.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, false).commit()
        try {
            // JUnit awaits the complete Top selection before restoring the device preference.
            val songs = runBlocking {
                loadAutoHomeSongs(app, database, downloads, null, AutoSessionConstants.ID_SONGS_TOP, emptySet())
            }
            assertEquals(remote.map(Song::id).toSet(), songs.map(Song::id).toSet())
        } finally {
            app.preferences.edit().remove(DEVICE_LIBRARY_ENABLED_KEY).commit()
        }
    }

    private fun assertPolicyRoundTrip(forced: Boolean) {
        assertTrue(NetworkQualityHelper.isNetworkConnected(app))
        assertTrue(rootIds().contains(AutoSessionConstants.ID_QUICK_PICKS))
        assertSearch(callback.onConnectAsync(session, controller).get().availableSessionCommands, true)
        if (forced) app.preferences.edit().putBoolean(fullOfflineModeKey, true).commit()
        else setPhysicalOnline(false)
        assertEquals(forced, OfflineMode.enabled(app))
        assertFalse(NetworkQualityHelper.isNetworkConnected(app))
        if (forced) assertLocalRoots() else assertTrue(rootIds().contains(AutoSessionConstants.ID_QUICK_PICKS))
        callback.invalidateAccess(session)
        verify { session.setAvailableCommands(controller, match { commands ->
            commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH) &&
                commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT) &&
                !commands.contains(AutoSessionConstants.CommandSearch)
        }, any()) }
        verify { session.notifyChildrenChanged(PlayerServiceModern.ROOT, if (forced) 4 else 5, null) }
        assertSearch(callback.onConnectAsync(session, controller).get().availableSessionCommands, false)
        assertEquals(0, callback.onSearch(session, controller, "queen", null).get().resultCode)
        val results = callback.onGetSearchResult(session, controller, "queen", 0, 20, null).get().value.orEmpty()
        assertEquals(listOf("${AutoSessionConstants.ID_SEARCH_SONGS}/queen"), results.map { it.mediaId })
        verify { session.notifySearchResultChanged(controller, "queen", 1, null) }
        if (forced) app.preferences.edit().putBoolean(fullOfflineModeKey, false).commit()
        else setPhysicalOnline(true)
        callback.invalidateAccess(session)
        verify { session.setAvailableCommands(controller, match { commands ->
            commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_SEARCH) &&
                commands.contains(SessionCommand.COMMAND_CODE_LIBRARY_GET_SEARCH_RESULT) &&
                commands.contains(AutoSessionConstants.CommandSearch)
        }, any()) }
        verify { session.notifyChildrenChanged(PlayerServiceModern.ROOT, 5, null) }
        assertSearch(callback.onConnectAsync(session, controller).get().availableSessionCommands, true)
        assertTrue(rootIds().contains(AutoSessionConstants.ID_QUICK_PICKS))
    }

    @Test fun `artwork refresh derives offline counts after online root browse and recovers online`() {
        val root = callback.onGetChildren(session, controller, PlayerServiceModern.ROOT, 0, 20, null)
            .get(15, TimeUnit.SECONDS)
        assertEquals(5, root.value?.size)
        // Retain a previously browsed Quick Picks count without fetching provider content.
        val parents = AutoSessionCallback::class.java.getDeclaredField("browsedParents").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (parents.get(callback) as MutableMap<String, Int>)[AutoSessionConstants.ID_QUICK_PICKS] = 8
        setPhysicalOnline(false)
        callback.invalidateAccess(session)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ROOT, 5, null) }
        verify(exactly = 1) { session.notifyChildrenChanged(AutoSessionConstants.ID_QUICK_PICKS, Int.MAX_VALUE, null) }
        verify(exactly = 0) { session.notifyChildrenChanged(PlayerServiceModern.ROOT, 4, null) }
        setPhysicalOnline(true)
        clearMocks(session, answers = false)
        callback.refreshArtwork(session)
        verify(exactly = 1) { session.notifyChildrenChanged(PlayerServiceModern.ROOT, 5, null) }
    }

    @Test fun `forced offline callback Quick Picks zero becomes unknown on online access and artwork refresh`() {
        assertOfflineQuickPicksCount(AutoSessionConstants.ID_QUICK_PICKS)
    }

    @Test fun `forced offline callback paged Quick Picks zero becomes unknown on online artwork refresh`() {
        assertOfflineQuickPicksCount(AutoMediaIdContract.page(AutoSessionConstants.ID_QUICK_PICKS, 0))
    }

    private fun assertOfflineQuickPicksCount(parent: String) {
        // The full tree needs real download state even when the direct handler exits early.
        callback.release()
        val originalDownloads = MyDownloadHelper.downloads
        MyDownloadHelper.downloads = MutableStateFlow(emptyMap())
        callback = AutoSessionCallback(app, database, MyDownloadHelper)
        try {
            app.preferences.edit().putBoolean(fullOfflineModeKey, true).commit()
            val result = callback.onGetChildren(session, controller, parent, 0, 20, null)
                .get(15, TimeUnit.SECONDS)
            assertTrue(result.value.orEmpty().isEmpty())
            callback.refreshArtwork(session)
            verify { session.notifyChildrenChanged(parent, 0, null) }
            app.preferences.edit().putBoolean(fullOfflineModeKey, false).commit()
            clearMocks(session, answers = false)
            // Even an art refresh before the access observer fires must not repeat offline zero.
            callback.refreshArtwork(session)
            verify(exactly = 1) { session.notifyChildrenChanged(parent, Int.MAX_VALUE, null) }
            verify(exactly = 0) { session.notifyChildrenChanged(parent, 0, null) }
            clearMocks(session, answers = false)
            callback.invalidateAccess(session)
            callback.refreshArtwork(session)
            verify(exactly = 2) { session.notifyChildrenChanged(parent, Int.MAX_VALUE, null) }
            verify(exactly = 0) { session.notifyChildrenChanged(parent, 0, null) }
            verify { database wasNot Called }
        } finally {
            MyDownloadHelper.downloads = originalDownloads
        }
    }

    @Test fun `first cold artist page survives an unchanged initial network emission`() =
        assertColdArtistPageSurvivesNetworkObservation(roundTrip = false)

    @Test fun `first cold artist page reloads after a network round trip`() =
        assertColdArtistPageSurvivesNetworkObservation(roundTrip = true)


    @Test fun `access invalidation announces unknown for actual previously browsed artist categories`() = previouslyBrowsedCategories()

    @Test fun `invalidated delayed artist browse cannot replace unknown count with rejected empty result`() =
        delayedBrowseAfterInvalidation()

    @Test fun `first in flight artist parent is notified unknown and rejects stale completion before fresh retry`() =
        firstInflightParent()

    @Test fun `access change after nonempty tree publication rejects callback rows and preserves unknown count`() =
        publishedRowsAfterAccessChange()

    @Test fun `stale direct quick picks does no database or download work during physical offline`() =
        assertStaleQuickPicks(forced = false)

    @Test fun `stale direct quick picks does no database or download work during forced offline`() =
        assertStaleQuickPicks(forced = true)

    // The handler must exit before local trending, account/provider access or artwork mapping.
    private fun assertStaleQuickPicks(forced: Boolean) = runBlocking {
        if (forced) app.preferences.edit().putBoolean(fullOfflineModeKey, true).commit()
        else setPhysicalOnline(false)
        assertTrue(QuickPicksBrowseHandler().getChildren(AutoSessionConstants.ID_QUICK_PICKS,
            app, database, downloads, null).isEmpty())
        verify { database wasNot Called }
        verify { downloads wasNot Called }
    }

    @Test
    fun `legacy Top playback and sorted detail fill all slots after local and import exclusions`() = songTest {
        val events = mockk<EventTable>()
        val table = mockk<SongTable>()
        every { database.eventTable } returns events
        every { database.songTable } returns table
        val remote = (1..10).map { Song("abcdefghij$it".takeLast(11), "Track $it", null, null, null, totalPlayTimeMs = 20L) }
        val candidates = listOf(
            remote.first().copy(id = "local:1"), remote.first().copy(id = "local:2"),
            remote.first().copy(id = "import", totalPlayTimeMs = 1L),
        ) + remote
        every { events.findSongsMostPlayedBetween(any(), any(), any()) } answers { flowOf(candidates.take(thirdArg())) }
        every { table.sortAll(any(), any(), any(), true, false) } returns flowOf(candidates.reversed())
        mockkStatic("app.n_zik.android.data.ondevice.DeviceLibraryKt")
        coEvery { app.scanDeviceLibrary(false) } returns DeviceLibrarySnapshot()
        val source = AutoPlaylistPlaybackSource(
            app, database, downloads, mockk(), { AutoAccessPolicy(app, database, downloads, null) },
        ) { false }
        assertEquals(remote, source.songs(AutoSessionConstants.ID_TOP))
        val parent = "${PlayerServiceModern.PLAYLIST}/${AutoSessionConstants.ID_TOP}"
        val detail = PlaylistDetailHandler().getChildren(parent, app, database, downloads, null)
        assertEquals(remote.asReversed().map(Song::id), detail.drop(1).map { AutoAccessPolicy.canonicalId(it) })
    }
}
