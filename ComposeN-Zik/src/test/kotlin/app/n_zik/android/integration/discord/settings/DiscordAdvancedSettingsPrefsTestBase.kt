package app.n_zik.android.integration.discord.settings

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import org.junit.jupiter.api.AfterEach
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.integration.discord.presence.discordTestContext
import app.n_zik.android.integration.discord.presence.DiscordPresenceManager
import app.n_zik.android.discordrpc.connection.ActivityType
import app.n_zik.android.discordrpc.connection.DiscordRpcConnection
import app.n_zik.android.discordrpc.entities.activity.Timestamps

internal abstract class DiscordAdvancedSettingsPrefsTestBase {
    private val managers = mutableListOf<DiscordPresenceManager>()

    @AfterEach
    fun tearDown() {
        managers.forEach { it.onStop() }
        managers.clear()
        unmockkAll()
        DiscordUiState.currentRoute.value = null
    }

    protected fun newManager(
        dispatcher: TestDispatcher,
        connection: DiscordRpcConnection,
        advanced: () -> DiscordAdvancedSettings,
    ): DiscordPresenceManager {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkAvailable(any()) } returns true
        every { connection.reconnectAbandoned } returns MutableStateFlow(false)
        every { connection.terminalCloseCode } returns MutableStateFlow(null)
        val manager = DiscordPresenceManager(
            context = discordTestContext(),
            getToken = { "test-token" },
            getAdvancedSettings = advanced,
            externalScope = CoroutineScope(dispatcher),
            connectionFactory = { connection },
            tokenValidator = { true },
            playerStateDispatcher = dispatcher
        )
        managers += manager
        return manager
    }

    protected fun mediaItem() = MediaItem.Builder()
        .setMediaId("dQw4w9WgXcQ")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Song")
                .setArtist("Artist")
                .setAlbumTitle("Album")
                .build()
        )
        .build()

    /** Captured arguments of the last [DiscordRpcConnection.setActivity] call. */
    protected data class ActivityArgs(
        val type: ActivityType,
        val status: String,
        val since: Long?,
        val name: String?,
        val state: String?,
        val details: String?,
        val timestamps: Timestamps?,
    )

    protected fun lastActivity(connection: DiscordRpcConnection): ActivityArgs {
        // List captures (not slots): a playing event produces several sends (debounce +
        // refresh tick), and MockK refuses slot captures on multiple matching calls.
        val types = mutableListOf<ActivityType>()
        val statuses = mutableListOf<String>()
        val sinces = mutableListOf<Long>()
        val names = mutableListOf<String>()
        val states = mutableListOf<String>()
        val details = mutableListOf<String>()
        val timestamps = mutableListOf<Timestamps>()
        coVerify {
            connection.setActivity(
                capture(names),
                capture(types),
                capture(states),
                capture(details),
                capture(timestamps),
                any(),
                any(),
                any(),
                any(),
                any(),
                capture(statuses),
                capture(sinces),
                any(),
            )
        }
        return ActivityArgs(
            type = types.last(),
            status = statuses.last(),
            since = sinces.last(),
            name = names.last(),
            state = states.last(),
            details = details.last(),
            timestamps = timestamps.last(),
        )
    }
}
