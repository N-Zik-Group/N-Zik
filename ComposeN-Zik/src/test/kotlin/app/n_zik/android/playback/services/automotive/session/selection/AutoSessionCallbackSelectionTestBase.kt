package app.n_zik.android.playback.services.automotive.session.selection

import android.content.Context
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.playback.services.automotive.models.selection.AutoSearchState
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionTestFixtures.onDatabase

internal abstract class AutoSessionCallbackSelectionTestBase {
    protected val scenarios
        get() = AutoSelectionExclusionScenarios(context, callback)

    protected lateinit var context: Context
    private lateinit var callback: AutoSessionCallback

    @Before
    fun setUp() {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkConnected(any()) } returns true
        val app = ApplicationProvider.getApplicationContext<TestApplication>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
        context = app
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
        callback = AutoSessionCallback(context, Database, MyDownloadHelper)
        AutoSearchState.clear()
    }

    @After
    fun tearDown() {
        runBlocking { onDatabase { DatabaseInitializer.Instance.clearAllTables() } }
        AutoSearchState.clear()
    }

    protected fun setMediaItems(mediaId: String, startIndex: Int = 0): MediaSession.MediaItemsWithStartPosition =
        scenarios.setMediaItems(mediaId, startIndex)
}
