package app.n_zik.android.playback.utils

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.preferences

@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class ShufflerTestBase {
    protected lateinit var binder: PlayerServiceModern.Binder
    protected lateinit var player: ExoPlayer
    private lateinit var context: Context
    protected lateinit var sharedPreferences: SharedPreferences
    private lateinit var editor: SharedPreferences.Editor

    @BeforeEach
    fun setup() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        Shuffler.backgroundDispatcher = UnconfinedTestDispatcher()

        binder = mockk(relaxed = true)
        player = mockk(relaxed = true)
        every { binder.player } returns player

        context = mockk(relaxed = true)
        sharedPreferences = mockk(relaxed = true)
        editor = mockk(relaxed = true)

        mockkStatic("app.n_zik.android.app.runtime.ApplicationContextKt")
        every { appContext() } returns context

        mockkStatic("app.n_zik.android.data.settings.PreferencesKt")
        every { context.preferences } returns sharedPreferences
        every { sharedPreferences.edit() } returns editor
        every { editor.putString(any(), any()) } returns editor
        every { editor.apply() } just Runs

        mockkObject(Toaster)
        every { Toaster.i(any<Int>()) } just Runs
        every { Toaster.i(any<String>()) } just Runs
        every { Toaster.s(any<Int>()) } just Runs
        every { Toaster.s(any<String>()) } just Runs
        every { Toaster.s(any<Int>(), any()) } just Runs
        every { Toaster.e(any<Int>()) } just Runs
    }

    @AfterEach
    fun teardown() {
        Dispatchers.resetMain()
        Shuffler.backgroundDispatcher = NzikDispatchers.DATA
        unmockkAll()
    }

    protected fun mediaItem(id: String) = MediaItem.Builder().setMediaId(id).build()
    protected fun mediaItems(count: Int) = (1..count).map { mediaItem("song_$it") }
}
