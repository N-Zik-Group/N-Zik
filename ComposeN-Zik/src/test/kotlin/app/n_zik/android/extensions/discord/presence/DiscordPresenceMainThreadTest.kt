package app.n_zik.android.extensions.discord.presence

import java.util.concurrent.atomic.AtomicLong
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.extensions.discord.discordTestContext
import app.n_zik.android.extensions.discord.presence.DiscordPresenceMainThreadTestBase.Companion.DRAIN_BUDGET_MS
import app.n_zik.android.extensions.discord.settings.DiscordAdvancedSettings
import com.metrolist.music.discordrpc.DiscordRpcConnection

@OptIn(ExperimentalCoroutinesApi::class)
internal class DiscordPresenceMainThreadTest : DiscordPresenceMainThreadTestBase() {
    @Test
    fun `live providers are always invoked on the main thread (refresh tick and speed re-send)`() {
        val mainScheduler = TestCoroutineScheduler()
        Dispatchers.setMain(StandardTestDispatcher(mainScheduler))

        val ioScope = CoroutineScope(Dispatchers.IO) // real workers, like production
        ioScopes += ioScope

        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkAvailable(any()) } returns true

        val manager = DiscordPresenceManager(
            context = discordTestContext(),
            getToken = { "test-token" },
            getAdvancedSettings = { DiscordAdvancedSettings.DEFAULTS },
            externalScope = ioScope,
            connectionFactory = {
                val connection = mockk<DiscordRpcConnection>(relaxed = true)
                every { connection.reconnectAbandoned } returns MutableStateFlow(false)
                every { connection.terminalCloseCode } returns MutableStateFlow(null)
                connection
            },
            tokenValidator = { true },
            refreshIntervalMs = 10L,
        )
        managers += manager

        try {
            manager.onPlayingStateChanged(
                mediaItem = mediaItem(),
                isPlaying = true,
                position = 10_000L,
                duration = 100_000L,
                getCurrentPosition = {
                    providerThreads += Thread.currentThread()
                    42_000L
                },
                isPlayingProvider = {
                    providerThreads += Thread.currentThread()
                    true
                },
            )

            // Drain the main "looper" until a full tick has run (one tick calls BOTH
            // providers). The tick body itself runs on an IO worker.
            drainUntil(mainScheduler, calls = 2)
            assertTrue(
                providerThreads.size >= 2,
                "expected at least one full refresh tick (isPlaying + position) within ${DRAIN_BUDGET_MS} ms, got ${providerThreads.size} provider calls",
            )

            // The speed-change re-send must hop to main as well (its production caller
            // runs on the DATA scope).
            val callsBeforeSpeedChange = providerThreads.size
            manager.onPlaybackSpeedChanged(1.5f)
            drainUntil(mainScheduler, calls = callsBeforeSpeedChange + 1)
            assertTrue(
                providerThreads.size > callsBeforeSpeedChange,
                "expected the speed re-send to read the live position within ${DRAIN_BUDGET_MS} ms, got no new provider call",
            )

            assertTrue(
                providerThreads.all { it == Thread.currentThread() },
                "live providers must run on the main thread, got: ${providerThreads.distinct().map { it.name }}",
            )
        } finally {
            manager.onStop()
        }
    }

    @Test
    fun `the refresh interval is re-read from the advanced settings at every tick (hot apply)`() {
        val mainScheduler = TestCoroutineScheduler()
        Dispatchers.setMain(StandardTestDispatcher(mainScheduler))

        val ioScope = CoroutineScope(Dispatchers.IO) // real workers, like production
        ioScopes += ioScope

        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkAvailable(any()) } returns true

        val intervalMs = AtomicLong(10L)

        val manager = DiscordPresenceManager(
            context = discordTestContext(),
            getToken = { "test-token" },
            // No refreshIntervalMs override - the production path (settings-driven).
            getAdvancedSettings = { DiscordAdvancedSettings.DEFAULTS.copy(refreshIntervalMs = intervalMs.get()) },
            externalScope = ioScope,
            connectionFactory = {
                val connection = mockk<DiscordRpcConnection>(relaxed = true)
                every { connection.reconnectAbandoned } returns MutableStateFlow(false)
                every { connection.terminalCloseCode } returns MutableStateFlow(null)
                connection
            },
            tokenValidator = { true },
        )
        managers += manager

        try {
            manager.onPlayingStateChanged(
                mediaItem = mediaItem(),
                isPlaying = true,
                position = 10_000L,
                duration = 100_000L,
                getCurrentPosition = {
                    providerThreads += Thread.currentThread()
                    42_000L
                },
                isPlayingProvider = {
                    providerThreads += Thread.currentThread()
                    true
                },
            )

            val firstTickStart = System.currentTimeMillis()
            drainUntil(mainScheduler, calls = 2)
            assertTrue(
                System.currentTimeMillis() - firstTickStart < 2500,
                "the settings-driven 10 ms interval must tick within tens of ms, took ${System.currentTimeMillis() - firstTickStart} ms (a fixed 5 s tick would not)",
            )

            intervalMs.set(2000L)
            val settleDeadline = System.currentTimeMillis() + 100
            while (System.currentTimeMillis() < settleDeadline) {
                mainScheduler.runCurrent()
                Thread.sleep(5)
            }
            val callsAtChange = providerThreads.size
            val quietDeadline = System.currentTimeMillis() + 500
            while (System.currentTimeMillis() < quietDeadline) {
                mainScheduler.runCurrent()
                Thread.sleep(5)
            }
            assertTrue(
                providerThreads.size - callsAtChange <= 1,
                "with a 2 s interval no tick may fire within the 500 ms quiet window, got ${providerThreads.size - callsAtChange} extra provider calls",
            )

            val callsAtRestart = providerThreads.size
            intervalMs.set(10L)
            drainUntil(mainScheduler, calls = callsAtRestart + 2)
            assertTrue(
                providerThreads.size >= callsAtRestart + 2,
                "after the interval goes back to 10 ms the same refresh loop must tick again within ${DRAIN_BUDGET_MS} ms, got ${providerThreads.size - callsAtRestart} provider calls",
            )
        } finally {
            manager.onStop()
        }
    }

}
