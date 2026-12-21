package app.n_zik.android.feature.library.artists.menu

import android.app.Application
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.preferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class ArtistMenuPlaybackAvailabilityTest {
    @get:Rule val compose = createComposeRule()

    @After fun releaseDatabase() = unmockkObject(Database)

    @Test fun listUpdatesWhileOpen() = verifyPlaybackAction(MenuStyle.List)
    @Test fun gridUpdatesWhileOpen() = verifyPlaybackAction(MenuStyle.Grid)

    private fun verifyPlaybackAction(style: MenuStyle) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        context.preferences.edit().putString(menuStyleKey, style.name).commit()
        val artist = Artist(id = "UCmenu", name = "Menu artist")
        val songs = MutableStateFlow(emptyList<Song>())
        val artists = mockk<ArtistTable>()
        every { artists.findById(artist.id) } returns flowOf(artist)
        every { artists.likeState(artist.id) } returns flowOf(null)
        every { artists.isFollowing(artist.id) } returns flowOf(false)
        mockkObject(Database)
        every { Database.artistTable } returns artists
        every { Database.artistSongs(artist.id) } returns songs
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val shape = RoundedCornerShape(8.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalPlayerServiceBinder provides binder) {
                LocalArtistItemMenu(rememberNavController(), artist).MenuComponent()
            }
        }
        fun awaitCount(count: Int) {
            val label = context.resources.getQuantityString(R.plurals.library_song_count, count, count)
            compose.waitUntil(5_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        }
        val play = compose.onNodeWithText(context.getString(R.string.artist_action_play_library_songs))
        awaitCount(0)
        play.assertIsNotEnabled()
        songs.value = listOf(Song("track", "Track", durationText = null, thumbnailUrl = null))
        awaitCount(1)
        play.assertIsEnabled()
        songs.value = emptyList()
        awaitCount(0)
        play.assertIsNotEnabled()
    }
}
