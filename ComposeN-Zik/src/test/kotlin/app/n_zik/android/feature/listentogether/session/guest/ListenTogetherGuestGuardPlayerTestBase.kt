package app.n_zik.android.feature.listentogether.session.guest

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Before

import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock

@OptIn(UnstableApi::class)
internal abstract class ListenTogetherGuestGuardPlayerTestBase {
    protected val upstream = mockk<Player>(relaxed = true)
    protected val context = mockk<Context>(relaxed = true)
    protected val toasts = mutableListOf<String>()
    protected var now = 0L
    protected lateinit var guard: ListenTogetherGuestGuardPlayer

    @Before
    fun setup() {
        toasts.clear()
        now = 0L
        every { context.getString(any()) } returns "The host controls playback"
        guard = ListenTogetherGuestGuardPlayer(
            upstream = upstream,
            appContext = context,
            clock = { now },
            toastSink = { message -> toasts.add(message) },
        )
        listenTogetherGuestLock.value = false
    }

    @After
    fun teardown() {
        listenTogetherGuestLock.value = false
    }

    protected fun item() = item("video1")

    protected fun item(id: String) = MediaItem.Builder().setMediaId(id).build()
}
