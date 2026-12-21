package app.n_zik.android.extensions.discord.presence

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.extensions.discord.discordTestContext
import app.n_zik.android.extensions.discord.settings.DiscordAdvancedSettings
import app.n_zik.android.extensions.discord.settings.DiscordUiState
import com.metrolist.music.discordrpc.DiscordRpcConnection

internal abstract class DiscordInactivityTimersTestBase {
    private val managers = mutableListOf<DiscordPresenceManager>()
    protected val createdConnections = mutableListOf<DiscordRpcConnection>()

    @AfterEach
    fun tearDown() {
        managers.forEach { it.onStop() }
        managers.clear()
        createdConnections.clear()
        unmockkAll()
        DiscordUiState.currentRoute.value = null
    }

    protected fun newManager(
        dispatcher: TestDispatcher,
        settings: DiscordAdvancedSettings = DiscordAdvancedSettings.DEFAULTS,
        networkAvailable: () -> Boolean = { true },
    ): DiscordPresenceManager {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkAvailable(any()) } answers { networkAvailable() }
        val manager = DiscordPresenceManager(
            context = discordTestContext(),
            getToken = { "test-token" },
            getAdvancedSettings = { settings },
            externalScope = CoroutineScope(dispatcher),
            connectionFactory = {
                val connection = mockk<DiscordRpcConnection>(relaxed = true)
                // The manager watches both gateway signals on every connection it creates.
                every { connection.reconnectAbandoned } returns MutableStateFlow(false)
                every { connection.terminalCloseCode } returns MutableStateFlow(null)
                createdConnections += connection
                connection
            },
            tokenValidator = { true },
            playerStateDispatcher = dispatcher
        )
        managers += manager
        return manager
    }

    protected fun mediaItem(
        id: String = "dQw4w9WgXcQ",
        title: String = "Song",
        artist: String = "Artist",
        album: String = "Album",
    ) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build()
        )
        .build()

    protected fun requireSingleConnection(): DiscordRpcConnection {
        assertEquals(1, createdConnections.size, "exactly one connection expected so far")
        return createdConnections.first()
    }
}
