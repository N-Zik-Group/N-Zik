package app.n_zik.android.extensions.discord

import app.n_zik.android.extensions.discord.presence.DiscordActivityBuilder
import app.n_zik.android.extensions.discord.settings.DiscordAdvancedSettings
import app.n_zik.android.extensions.discord.templates.DiscordTemplateRenderer

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import app.n_zik.android.core.database.AlbumTable
import app.n_zik.android.core.database.Database

internal class DiscordImageTooltipTest : DiscordImageTooltipTestBase() {
    @Test
    fun `custom image tooltips are rendered from the templates in advanced mode`() = runTest {
        val connection = newConnection()
        val manager = newManager(
            UnconfinedTestDispatcher(testScheduler),
            connection,
            DiscordAdvancedSettings.DEFAULTS.copy(
                advancedMode = true,
                largeImageTextTemplate = "{album.name} v{app.version}",
                smallImageTextTemplate = "{song.id} {app.version}",
            ),
        )
        try {
            play(manager, this)

            val args = lastImages(connection)
            assertEquals("Album v2.3.4", args.largeText, "the large image template must be rendered")
            assertEquals("dQw4w9WgXcQ 2.3.4", args.smallText, "the small image template must be rendered")
            assertNotNull(args.largeImage, "the template does not hide the artwork itself")
            assertNotNull(args.smallImage, "the template does not hide the app logo itself")
        } finally {
            manager.onStop()
        }
    }

    @Test
    fun `empty templates keep the built-in image text defaults in advanced mode`() = runTest {
        val connection = newConnection()
        val manager = newManager(
            UnconfinedTestDispatcher(testScheduler),
            connection,
            DiscordAdvancedSettings.DEFAULTS.copy(advancedMode = true),
        )
        try {
            play(manager, this)

            val args = lastImages(connection)
            assertEquals("Album", args.largeText, "default = the album value when the app knows it")
            assertEquals("v2.3.4", args.smallText, "default = v{app.version}")
        } finally {
            manager.onStop()
        }
    }

    @Test
    fun `normal mode keeps the built-in image text defaults (templates ignored)`() = runTest {
        val connection = newConnection()
        val manager = newManager(
            UnconfinedTestDispatcher(testScheduler),
            connection,
            DiscordAdvancedSettings.DEFAULTS.copy(
                // advancedMode = false: the templates must not apply.
                largeImageTextTemplate = "custom large",
                smallImageTextTemplate = "custom small",
            ),
        )
        try {
            play(manager, this)

            val args = lastImages(connection)
            assertEquals("Album", args.largeText, "normal mode keeps the album-first default")
            assertEquals("v2.3.4", args.smallText, "normal mode keeps the default small text")
        } finally {
            manager.onStop()
        }
    }

    @Test
    fun `the default large image text template is the album name`() {
        assertEquals("{album.name}", DiscordActivityBuilder.DEFAULT_LARGE_IMAGE_TEXT_TEMPLATE)
        assertEquals(
            "My Album",
            DiscordTemplateRenderer.render(
                DiscordActivityBuilder.DEFAULT_LARGE_IMAGE_TEXT_TEMPLATE,
                "Title", "Artist", "My Album", "id", "Unknown Album", "1.0",
            ),
        )
    }

    @Test
    fun `unknown album falls back to the details-state combination for the large image default`() = runTest {
        // No albumTitle in the metadata and no DB row: the built-in default keeps the
        // previous "details - state" combination (same principle as before).
        mockkObject(Database)
        val albumTable = mockk<AlbumTable>()
        every { Database.albumTable } returns albumTable
        coEvery { albumTable.findBySongIdDirect("dQw4w9WgXcQ") } returns null
        val connection = newConnection()
        val manager = newManager(
            UnconfinedTestDispatcher(testScheduler),
            connection,
            DiscordAdvancedSettings.DEFAULTS,
        )
        try {
            manager.onPlayingStateChanged(
                MediaItem.Builder()
                    .setMediaId("dQw4w9WgXcQ")
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("Song")
                            .setArtist("Artist")
                            .build()
                    )
                    .build(),
                isPlaying = true,
                position = 10_000,
                duration = 100_000,
                getCurrentPosition = { 10_000 },
                isPlayingProvider = { true },
            )
            advanceTimeBy(5_001)

            val args = lastImages(connection)
            assertEquals("Song - Artist", args.largeText, "unknown album keeps the previous details - state default")
        } finally {
            manager.onStop()
        }
    }
}
