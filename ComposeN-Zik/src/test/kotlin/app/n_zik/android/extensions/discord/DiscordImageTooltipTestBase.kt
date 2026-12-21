package app.n_zik.android.extensions.discord

import app.n_zik.android.extensions.discord.presence.DiscordPresenceManager
import app.n_zik.android.extensions.discord.settings.DiscordAdvancedSettings
import app.n_zik.android.extensions.discord.settings.DiscordUiState

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.metrolist.music.discordrpc.DiscordRpcConnection
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.jupiter.api.AfterEach

import app.n_zik.android.core.network.utils.NetworkQualityHelper

internal abstract class DiscordImageTooltipTestBase {
    private val managers = mutableListOf<DiscordPresenceManager>()

    @AfterEach
    fun tearDown() {
        managers.forEach { it.onStop() }
        managers.clear()
        unmockkAll()
        DiscordUiState.currentRoute.value = null
    }

    /** [discordTestContext] plus a resolvable version name for `{app.version}`. */
    private fun contextWithVersion(): Context {
        val context = discordTestContext()
        val packageManager = mockk<PackageManager>()
        // PackageInfo.versionName is a public FIELD, not a getter - MockK cannot `every`
        // it; assign it in the mock construction block instead.
        val packageInfo = mockk<PackageInfo> { versionName = "2.3.4" }
        every { context.packageManager } returns packageManager
        every { context.packageName } returns "com.nevar.nzik.debug"
        every { packageManager.getPackageInfo("com.nevar.nzik.debug", 0) } returns packageInfo
        return context
    }

    protected fun newConnection(): DiscordRpcConnection {
        val connection = mockk<DiscordRpcConnection>(relaxed = true)
        every { connection.reconnectAbandoned } returns MutableStateFlow(false)
        every { connection.terminalCloseCode } returns MutableStateFlow(null)
        return connection
    }

    protected fun newManager(
        dispatcher: TestDispatcher,
        connection: DiscordRpcConnection,
        advanced: DiscordAdvancedSettings,
    ): DiscordPresenceManager {
        mockkObject(NetworkQualityHelper)
        every { NetworkQualityHelper.isNetworkAvailable(any()) } returns true
        val manager = DiscordPresenceManager(
            context = contextWithVersion(),
            getToken = { "test-token" },
            getAdvancedSettings = { advanced },
            externalScope = CoroutineScope(dispatcher),
            connectionFactory = { connection },
            tokenValidator = { true },
            playerStateDispatcher = dispatcher
        )
        managers += manager
        return manager
    }

    private fun mediaItem() = MediaItem.Builder()
        .setMediaId("dQw4w9WgXcQ")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle("Song")
                .setArtist("Artist")
                .setAlbumTitle("Album")
                .build()
        )
        .build()

    /** Captured image arguments of the LAST [DiscordRpcConnection.setActivity] call. */
    protected data class ImageArgs(
        val largeImage: String?,
        val largeText: String?,
        val smallImage: String?,
        val smallText: String?,
    )

    protected fun lastImages(connection: DiscordRpcConnection): ImageArgs {
        val largeImages = mutableListOf<String?>()
        val largeTexts = mutableListOf<String?>()
        val smallImages = mutableListOf<String?>()
        val smallTexts = mutableListOf<String?>()
        coVerify {
            connection.setActivity(
                any(), any(), any(), any(), any(),
                match { largeImages += it; true },
                match { largeTexts += it; true },
                match { smallImages += it; true },
                match { smallTexts += it; true },
                any(), any(), any(), any(),
            )
        }
        return ImageArgs(
            largeImage = largeImages.last(),
            largeText = largeTexts.last(),
            smallImage = smallImages.last(),
            smallText = smallTexts.last(),
        )
    }

    protected fun play(manager: DiscordPresenceManager, scope: TestScope) {
        manager.onPlayingStateChanged(
            mediaItem(),
            isPlaying = true,
            position = 10_000,
            duration = 100_000,
            getCurrentPosition = { 10_000 },
            isPlayingProvider = { true },
        )
        scope.advanceTimeBy(5_001)
    }
}
