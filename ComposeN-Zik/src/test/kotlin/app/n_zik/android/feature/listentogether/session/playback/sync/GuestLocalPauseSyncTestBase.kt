package app.n_zik.android.feature.listentogether.session.playback.sync

import app.n_zik.android.feature.listentogether.session.playback.guest.ListenTogetherGuestPlayback

import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Before

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.transport.SyncStatePayload
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo

internal abstract class GuestLocalPauseSyncTestBase {
    private val context: Context = ApplicationProvider.getApplicationContext()
    protected val client = mockk<ListenTogetherClient>(relaxed = true)
    protected val mockPlayer = mockk<ExoPlayer>(relaxed = true)

    private var originalSingleton: Any? = null
    private var originalBridgeService: Any? = null

    protected fun newManager(): ListenTogetherManager = ListenTogetherManager(client, context)

    @Before
    fun captureSingleton() {
        originalSingleton = singletonField().get(null)
        // The bridge resolves its player through the (private) service reference - point it at
        // a mock service exposing [mockPlayer] so sync applications become observable.
        originalBridgeService = bridgeServiceField().get(ListenTogetherPlayerBridge)
        val service = mockk<PlayerServiceModern>(relaxed = true)
        every { service.player } returns mockPlayer
        bridgeServiceField().set(ListenTogetherPlayerBridge, service)
    }

    @After
    fun restoreSingleton() {
        singletonField().set(null, originalSingleton)
        bridgeServiceField().set(ListenTogetherPlayerBridge, originalBridgeService)
    }

    private fun singletonField(): java.lang.reflect.Field =
        ListenTogetherManager::class.java.getDeclaredField("instance").apply { isAccessible = true }

    private fun bridgeServiceField(): java.lang.reflect.Field =
        ListenTogetherPlayerBridge::class.java.getDeclaredField("service").apply { isAccessible = true }

    protected fun guestPlayback(manager: ListenTogetherManager): ListenTogetherGuestPlayback =
        readPrivate(manager, "guestPlayback") as ListenTogetherGuestPlayback

    protected fun readPrivate(obj: Any, name: String): Any? {
        val field = obj::class.java.getDeclaredField(name).apply { isAccessible = true }
        return field.get(obj)
    }

    protected fun setPrivate(obj: Any, name: String, value: Any?) {
        val field = obj::class.java.getDeclaredField(name).apply { isAccessible = true }
        field.set(obj, value)
    }

    protected fun invokePrivate(obj: Any, name: String, vararg args: Any) {
        val types = args.map { it::class.javaPrimitiveType ?: it::class.java }.toTypedArray()
        val method = obj::class.java.getDeclaredMethod(name, *types).apply { isAccessible = true }
        method.invoke(obj, *args)
    }

    protected fun hostPlayingState(): SyncStatePayload =
        SyncStatePayload(
            currentTrack = TrackInfo(id = TRACK_ID, title = "title", artist = "artist", duration = 0L),
            isPlaying = true,
            position = 5000L,
            lastUpdate = 1234L,
        )

    protected fun track(): TrackInfo =
        TrackInfo(id = TRACK_ID, title = "title", artist = "artist", duration = 0L)

    companion object {
        const val TRACK_ID = "track-1"
    }
}
