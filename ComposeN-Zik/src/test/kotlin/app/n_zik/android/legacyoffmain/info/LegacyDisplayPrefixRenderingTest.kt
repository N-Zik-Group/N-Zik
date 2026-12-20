package app.n_zik.android.legacyoffmain.info

import android.app.Application
import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import app.n_zik.innertube.models.VideoOrSongInfo
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.ui.screens.info.VideoOrSongInfoResult
import app.n_zik.android.ui.screens.info.VideoOrSongInfoScreen
import app.n_zik.android.ui.screens.info.loadVideoOrSongInfo
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.Typography
import app.n_zik.android.utils.activeProfileKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.profilePreferences
import app.n_zik.android.utils.setActiveProfile
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.menu.album.AlbumMenuMetadata
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.PlaylistTable

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "w400dp-h800dp")
class LegacyDisplayPrefixRenderingTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var previousProfile: String? = null

    @Before
    fun isolateProfile() {
        previousProfile = context.profilePreferences.getString(activeProfileKey, null)
        setActiveProfile("legacy_display_prefix_test", context)
        context.preferences.edit().clear().putBoolean(glassEnabledKey, false).commit()
        GlassStore(context).reset()
    }

    @After
    fun restoreProfile() {
        unmockkAll()
        context.preferences.edit().clear().commit()
        GlassStore(context).reset()
        context.profilePreferences.edit().putString(activeProfileKey, previousProfile).commit()
    }

    @Test
    fun `information rows hide local metadata prefixes without changing loader input or playback`() {
        val rawArtist = "modified:local:Test artist"
        mockkStatic("app.n_zik.android.ui.screens.info.VideoOrSongInfoScreenKt")
        coEvery { loadVideoOrSongInfo(any(), any(), null) } returns VideoOrSongInfoResult(
            info = null,
            finalArtists = listOf("artist-id" to rawArtist),
        )
        var playCount = 0
        showContent {
            VideoOrSongInfoScreen(
                videoId = "prefix-info-local",
                songTitle = "modified:e:Local title: subtitle",
                songArtist = rawArtist,
                albumId = "album-id",
                albumTitle = "modified:account:Test album",
                onNavigateUp = {},
                onClose = {},
                onPlay = { playCount++ },
            )
        }

        waitForText("Local title: subtitle")
        composeRule.onNodeWithText("Test artist").assertIsDisplayed()
        composeRule.onNodeWithText("Test album").assertIsDisplayed()
        composeRule.onNodeWithText("modified:e:Local title: subtitle").assertDoesNotExist()
        composeRule.onNodeWithText(rawArtist).assertDoesNotExist()
        composeRule.onNodeWithText("modified:account:Test album").assertDoesNotExist()
        composeRule.onNodeWithText("Local title: subtitle").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, playCount) }
        coVerify(exactly = 1) { loadVideoOrSongInfo("prefix-info-local", rawArtist, null) }
    }

    @Test
    fun `information rows clean loaded titles and multiple artists while retaining ordinary colon text`() {
        mockkStatic("app.n_zik.android.ui.screens.info.VideoOrSongInfoScreenKt")
        coEvery { loadVideoOrSongInfo(any(), any(), null) } returns VideoOrSongInfoResult(
            info = VideoOrSongInfo(videoId = "prefix-info-online", title = "e:modified:Online title"),
            finalArtists = listOf("one" to "modified:First artist", "two" to "Artist: second"),
        )
        showContent {
            VideoOrSongInfoScreen(
                videoId = "prefix-info-online",
                songTitle = "Local fallback",
                albumId = "album-id",
                albumTitle = "Album: deluxe",
                onNavigateUp = {},
                onClose = {},
            )
        }

        waitForText("Online title")
        composeRule.onNodeWithText("First artist").assertIsDisplayed()
        composeRule.onNodeWithText("Artist: second").assertIsDisplayed()
        composeRule.onNodeWithText("Album: deluxe").assertIsDisplayed()
        composeRule.onNodeWithText("e:modified:Online title").assertDoesNotExist()
        composeRule.onNodeWithText("Local fallback").assertDoesNotExist()
    }

    @Test
    fun `information keeps the unknown local album label inert until the title is available`() {
        mockkStatic("app.n_zik.android.ui.screens.info.VideoOrSongInfoScreenKt")
        coEvery { loadVideoOrSongInfo(any(), any(), null) } returns VideoOrSongInfoResult(null, emptyList())
        val title = mutableStateOf(" ")
        val albumLabel = context.getString(R.string.library_sort_album)
        val unknownAlbum = context.getString(R.string.metadata_unknown_album)
        showContent {
            VideoOrSongInfoScreen(
                videoId = "local:track-with-unnamed-album",
                songTitle = "Track with unnamed album",
                albumId = "album-id",
                albumTitle = title.value,
                navController = mockk(relaxed = true),
                onNavigateUp = {},
                onClose = {},
            )
        }

        waitForText(unknownAlbum)
        composeRule.onAllNodesWithText(albumLabel, useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithText(unknownAlbum).assertHasNoClickAction()
        composeRule.runOnIdle { title.value = "Known album" }
        waitForText("Known album")
        composeRule.onNodeWithText("Known album").assertHasClickAction()
        composeRule.onNodeWithText(context.getString(R.string.metadata_unknown_artist)).assertExists()
    }

    @Test
    fun `album menu uses metadata fallbacks only after loading`() {
        val loading = mutableStateOf(true)
        val unknownArtist = context.getString(R.string.metadata_unknown_artist)
        val unknownYear = context.getString(R.string.metadata_unknown_year)
        showContent {
            AlbumMenuMetadata(title = "Known album", authors = " ", year = null, loading = loading.value)
        }

        waitForText("Known album")
        composeRule.onNodeWithText(unknownArtist).assertDoesNotExist()
        composeRule.onNodeWithText(unknownYear).assertDoesNotExist()

        composeRule.runOnIdle { loading.value = false }
        waitForText(unknownYear)
        composeRule.onNodeWithText(unknownArtist).assertExists()
        composeRule.onNodeWithText("Known album").assertExists()
    }

    @Test
    fun `album menu shows identical title and artist once and keeps the year`() {
        showContent {
            AlbumMenuMetadata(
                title = "Grand Theft Auto VI",
                authors = "modified:grand theft auto vi ",
                year = "2027",
            )
        }

        waitForText("2027")
        composeRule.onAllNodesWithText("Grand Theft Auto VI", ignoreCase = true, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.onNodeWithText(context.getString(R.string.metadata_unknown_artist)).assertDoesNotExist()
    }

    @Test
    fun `playlist selector hides stacked prefixes and preserves a marker inside a real name`() {
        val previews = listOf(
            PlaylistPreview(Playlist(id = 1, name = "pinned:modified:Favorites"), songCount = 1),
            PlaylistPreview(Playlist(id = 2, name = "modified:account:Local picks"), songCount = 2),
            PlaylistPreview(Playlist(id = 3, name = "Mix pinned:After hours"), songCount = 3),
        )
        val table = mockk<PlaylistTable>()
        mockkObject(Database)
        every { Database.playlistTable } returns table
        every { Database.songPlaylistMapTable } returns mockk {
            every { observeDeviceTrackMappings() } returns flowOf(emptyList())
            every { onDeviceOnlyPlaylistIds() } returns flowOf(emptyList())
        }
        every { table.sortPreviews(any(), any()) } returns flowOf(previews)
        val navController = mockk<NavController>(relaxed = true)
        showContent {
            PlaylistsMenu.init(
                navController = navController,
                mediaItems = { emptyList() },
                onFailure = { error, _ -> throw error },
                finalAction = {},
            ).MenuComponent()
        }

        waitForText("Favorites")
        composeRule.onNodeWithText("Local picks").assertIsDisplayed()
        composeRule.onNodeWithText("Mix pinned:After hours").assertIsDisplayed()
        composeRule.onNodeWithText("modified:Favorites").assertDoesNotExist()
        composeRule.onNodeWithText("modified:account:Local picks").assertDoesNotExist()
        composeRule.onNodeWithText("After hours").assertDoesNotExist()
    }

    private fun showContent(content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(24.dp)
        val appearance = Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, content = content)
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(10_000) {
            // The DATA dispatcher completes independently of the frozen Compose clock.
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
