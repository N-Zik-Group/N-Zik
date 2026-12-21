package app.n_zik.android.feature.settings.components.common.search

import java.util.concurrent.TimeUnit
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Looper
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowProcess
import app.n_zik.android.MainApplication
import app.n_zik.android.data.backup.startup.LibraryStartupState
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.innertube.Innertube
import app.n_zik.android.feature.settings.components.accounts.youtube.useLoginForSearchKey

/** Checks search preferences at startup with a saved session and an independent login switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class StartupSearchRestoreWiringTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val previousSession = Innertube.youtubeSessionSnapshot()
    private val previousSearch = Innertube.useLoginForSearch
    private val previousBrowse = Innertube.useLoginForBrowse

    @After
    fun tearDown() {
        unmockkAll()
        Innertube.replaceYouTubeSession(previousSession)
        Innertube.useLoginForSearch = previousSearch
        Innertube.useLoginForBrowse = previousBrowse
    }

    private fun launchApp(youtubeLoginEnabled: Boolean = true) {
        mockkObject(ListenTogetherPlayerBridge)
        every { ListenTogetherPlayerBridge.ensureBound(any()) } just runs
        mockkStatic("app.n_zik.android.data.settings.EncryptedPreferencesKt")
        val securePreferences = mockk<SharedPreferences>(relaxed = true)
        every { securePreferences.getBoolean(enableYouTubeLoginKey, false) } returns youtubeLoginEnabled
        every { securePreferences.getString(ytCookieKey, null) } returns "SAPISID=test"
        every { any<Context>().encryptedPreferences } returns securePreferences
        ShadowProcess.setProcessName(context.packageName)
        val app = MainApplication()
        ContextWrapper::class.java
            .getDeclaredMethod("attachBaseContext", Context::class.java)
            .apply { isAccessible = true }
            .invoke(app, context)
        app.onCreate()
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        val mainLooper = shadowOf(Looper.getMainLooper())
        while (System.nanoTime() < deadline) {
            try {
                mainLooper.idle()
            } catch (error: IllegalStateException) {
                // The session is restored before startup schedules the first WorkManager job.
                if (error.message?.startsWith("WorkManager is not initialized") == true) return
                throw error
            }
            when (val state = app.libraryStartup.state.value) {
                LibraryStartupState.Ready -> return
                is LibraryStartupState.Failed -> throw AssertionError("Library recovery failed", state.cause)
                LibraryStartupState.Waiting -> Thread.sleep(10)
            }
        }
        throw AssertionError("Main application did not restore its session in time")
    }

    @Test
    fun `onCreate restores a persisted OFF toggle`() {
        context.preferences.edit { putBoolean(useLoginForSearchKey, false) }
        Innertube.useLoginForSearch = true // stale in-memory value from before startup

        launchApp()

        assertFalse(Innertube.useLoginForSearch)
    }

    @Test
    fun `onCreate defaults an absent toggle to ON`() {
        context.preferences.edit { remove(useLoginForSearchKey) }
        Innertube.useLoginForSearch = false // stale in-memory value from before startup

        launchApp()

        assertTrue(Innertube.useLoginForSearch)
    }

    @Test
    fun `onCreate keeps authenticated search off when YouTube login is disabled`() {
        context.preferences.edit { remove(useLoginForSearchKey) }
        Innertube.useLoginForSearch = true

        launchApp(youtubeLoginEnabled = false)

        assertFalse(Innertube.useLoginForSearch)
    }
}
