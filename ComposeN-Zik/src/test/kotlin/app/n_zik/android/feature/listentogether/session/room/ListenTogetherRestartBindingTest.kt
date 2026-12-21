package app.n_zik.android.feature.listentogether.session.room

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import app.n_zik.android.playback.services.PlayerServiceModern
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ListenTogetherRestartBindingTest {
    @After
    fun releaseBridge() {
        ListenTogetherPlayerBridge.release()
    }

    @Test
    fun reconnectsAfterTheRestartEvenWhenTheStopFails() = runTest {
        val context = BindingContext(RuntimeEnvironment.getApplication())
        ListenTogetherPlayerBridge.ensureBound(context)
        val failure = IllegalStateException("Stop failed")

        val thrown = runCatching {
            ListenTogetherPlayerBridge.withoutPlayerServiceBinding {
                assertEquals(listOf("bind", "unbind"), context.events)
                throw failure
            }
        }.exceptionOrNull()

        assertSame(failure, thrown)
        assertEquals(listOf("bind", "unbind", "bind"), context.events)
    }

    @Test
    fun requestsRoomStateOnceAfterTheReplacementConnection() = runTest {
        val context = BindingContext(RuntimeEnvironment.getApplication())
        ListenTogetherPlayerBridge.ensureBound(context)
        val oldConnection = context.connection
        var requests = 0

        ListenTogetherPlayerBridge.withoutPlayerServiceBinding(onReconnect = { requests++ }) {
            assertEquals(listOf("bind", "unbind"), context.events)
            assertEquals(0, requests)
        }
        assertEquals(listOf("bind", "unbind", "bind"), context.events)
        assertEquals(0, requests)

        val replacement = mockk<PlayerServiceModern>(relaxed = true)
        every { replacement.playerUpdateTrigger } returns MutableStateFlow(0)
        val binder = mockk<PlayerServiceModern.Binder>()
        every { binder.service } returns replacement
        val name = ComponentName(context, PlayerServiceModern::class.java)
        oldConnection.onServiceConnected(name, binder)
        assertEquals(0, requests)
        context.connection.onServiceConnected(name, binder)
        context.connection.onServiceConnected(name, binder)
        assertEquals(1, requests)
    }

    private class BindingContext(base: Context) : ContextWrapper(base) {
        val events = mutableListOf<String>()
        lateinit var connection: ServiceConnection
            private set

        override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
            events += "bind"
            connection = conn
            return true
        }

        override fun unbindService(conn: ServiceConnection) {
            events += "unbind"
        }
    }
}
