package app.n_zik.android.playback.services.automotive.session.commands

import java.util.concurrent.TimeUnit

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.offline.Download
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.session.commands.AutoPlaylistActionTestFixtures.onDatabase
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.preferences

internal abstract class AutoLibraryPlaylistActionsTestBase {
    internal lateinit var context: Context
        private set
    internal lateinit var callback: AutoSessionCallback
    private lateinit var originalDownloads: MutableStateFlow<Map<String, Download>>
    internal var online = true
    protected var rewindEnabled = true
    protected var monthlyEnabled = true
    protected var yearlyEnabled = true

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        context.preferences.edit().clear().commit()
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } answers { online }
        mockkObject(DataStoreUtils)
        every { DataStoreUtils.getBoolean(any(), DataStoreUtils.KEY_REWIND_ENABLED, true) } answers { rewindEnabled }
        every { DataStoreUtils.getBoolean(any(), DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true) } answers { monthlyEnabled }
        every { DataStoreUtils.getBoolean(any(), DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true) } answers { yearlyEnabled }
        originalDownloads = MyDownloadHelper.downloads
        MyDownloadHelper.downloads = MutableStateFlow(emptyMap())
        onDatabase { DatabaseInitializer.Instance.clearAllTables() }
        callback = AutoSessionCallback(context, Database, MyDownloadHelper)
    }

    @After fun tearDown() {
        callback.release()
        onDatabase { DatabaseInitializer.Instance.clearAllTables() }
        MyDownloadHelper.downloads = originalDownloads
        context.preferences.edit().clear().commit()
        unmockkObject(DataStoreUtils, NetworkQualityHelper)
    }

    internal fun action(id: String): List<String> = actionItems(id).map { it.mediaId }

    internal fun actionItems(id: String): List<MediaItem> = resolveAction(id).mediaItems

    internal fun resolveAction(id: String) = callback.onSetMediaItems(
        mockk<MediaSession>(), mockk<MediaSession.ControllerInfo>(),
        mutableListOf(MediaItem.Builder().setMediaId(id).build()), 0, 0L,
    ).get(15, TimeUnit.SECONDS)
}
