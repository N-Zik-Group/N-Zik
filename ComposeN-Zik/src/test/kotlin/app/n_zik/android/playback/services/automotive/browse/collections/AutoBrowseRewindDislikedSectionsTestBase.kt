package app.n_zik.android.playback.services.automotive.browse.collections

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.browse.collections.AutoRewindDislikedBrowseTestFixtures.onDatabase
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.PlaylistsBrowseHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.SongsBrowseHandler
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.automotive.browse.TestApplication

internal abstract class AutoBrowseRewindDislikedSectionsTestBase {
    protected val scenarios
        get() = AutoDislikedCollectionsScenarios(context, downloadHelper, albumsHandler, artistsHandler, albumDetailHandler, artistDetailHandler)

    private var originalDeviceLibraryEnabled: Boolean? = null
    protected lateinit var context: Context
    protected val downloadHelper = mockk<MyDownloadHelper>(relaxed = true)
    protected val playlistsHandler = PlaylistsBrowseHandler()
    protected val songsHandler = SongsBrowseHandler()
    private val albumsHandler = AlbumsBrowseHandler()
    private val artistsHandler = ArtistsBrowseHandler()
    private val albumDetailHandler = AlbumDetailHandler()
    private val artistDetailHandler = ArtistDetailHandler()

    @Before
    fun setUp() {
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        context = app
        mockkStatic("app.n_zik.android.feature.settings.components.accounts.AccountsSettingsKt")
        every { isYouTubeSyncEnabled() } returns false
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val devicePrefs = profileDataPrefs(context, getActiveProfile(context))
        originalDeviceLibraryEnabled = if (devicePrefs.contains(DEVICE_LIBRARY_ENABLED_KEY))
            devicePrefs.getBoolean(DEVICE_LIBRARY_ENABLED_KEY, false) else null
        devicePrefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).commit()
        // Browsing fixtures must not start a process-wide Media3 manager or network observer.
        every { downloadHelper.downloads } returns MutableStateFlow(emptyMap())
        every { downloadHelper.boundDownloadCache() } returns null
        // Start from a clean chip value: the default order must apply.
        context.preferences.edit().remove(RewindPlaylists.REWIND_PLAYLISTS_FILTER_KEY).apply()
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    @After
    fun tearDown() {
        unmockkObject(NetworkQualityHelper)
        unmockkStatic("app.n_zik.android.feature.settings.components.accounts.AccountsSettingsKt")
        profileDataPrefs(context, getActiveProfile(context)).edit().apply {
            originalDeviceLibraryEnabled?.let { putBoolean(DEVICE_LIBRARY_ENABLED_KEY, it) }
                ?: remove(DEVICE_LIBRARY_ENABLED_KEY)
        }.commit()
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
    }

    protected suspend fun playlistsRoot(): List<androidx.media3.common.MediaItem> =
        onDatabase { playlistsHandler.getChildren(PlayerServiceModern.PLAYLIST, context, Database, downloadHelper, null) }

    protected suspend fun songsRoot(): List<androidx.media3.common.MediaItem> =
        onDatabase { songsHandler.getChildren(PlayerServiceModern.SONG, context, Database, downloadHelper, null) }
}
