package app.n_zik.android.feature.library.playlists.actions

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.image.PosixAtomicFileShadow
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.playlists.components.PlaylistRefreshOnOpenAction
import app.n_zik.android.feature.library.playlists.components.RefreshPlaylistOnOpening
import app.n_zik.android.feature.library.playlists.components.playlistRefreshOnOpenAction
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.swipe.SwipeableContent
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.menu.actions.Synchronize
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
@androidx.media3.common.util.UnstableApi
class PlaylistSourceRefreshUiTest {
    @get:Rule val compose = createComposeRule()
    private val fixture = PlaylistSourceRefreshFixture()
    private val context get() = fixture.context

    @Before fun setup() = fixture.setup()

    @After fun cleanup() = fixture.cleanup()

    private fun saved(id: String = "PLsource", editable: Boolean = false): Playlist =
        fixture.saved(id, editable)

    @Test fun `opening waits for row refreshes once and reopening respects persisted switch`() {
        val row = saved()
        val loaded = mutableStateOf<Playlist?>(null)
        val visible = mutableStateOf(true)
        var requests = 0
        compose.setContent {
            if (visible.value) RefreshPlaylistOnOpening(row.id, loaded.value, offline = false) { requests++ }
        }
        compose.runOnIdle { assertEquals(0, requests); loaded.value = row }
        compose.runOnIdle { assertEquals(1, requests); loaded.value = row.copy(name = "Changed") }
        compose.runOnIdle { assertEquals(1, requests); PlaylistRefreshPreferences(context).set(row.id, false) }
        compose.runOnIdle { assertEquals(1, requests); visible.value = false }
        compose.runOnIdle { visible.value = true }
        compose.runOnIdle { assertEquals(1, requests); visible.value = false }
        compose.runOnIdle { PlaylistRefreshPreferences(context).set(row.id, true); visible.value = true }
        compose.runOnIdle { assertEquals(2, requests) }
    }

    @Test fun `manual refresh toolbar leaves completion feedback to the source refresh`() {
        mockkObject(Toaster)
        every { Toaster.done() } just Runs
        var refreshes = 0
        lateinit var refresh: MenuIcon
        compose.setContent { refresh = Synchronize { refreshes++ } }

        compose.runOnIdle {
            refresh.onShortClick()
            assertEquals(1, refreshes)
            verify(exactly = 0) { Toaster.done() }
        }
    }

    @Test fun `toolbar action reads live state and keeps the menu open`() {
        val row = saved()
        var action: PlaylistRefreshOnOpenAction? = null
        var retained: PlaylistRefreshOnOpenAction? = null
        var color: Color? = null
        var title: String? = null
        val menu = MenuState()
        val appearance = appearance()
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalMenuState provides menu) {
                action = playlistRefreshOnOpenAction(row)
                color = requireNotNull(action).color
                title = requireNotNull(action).menuIconTitle
            }
        }
        compose.runOnIdle {
            retained = action
            assertTrue(requireNotNull(action).enabled)
            assertEquals(R.drawable.sync_off, requireNotNull(action).iconId)
            assertEquals(appearance.colorPalette.accent, color)
            assertEquals(context.getString(R.string.playlist_refresh_on_open_disable), title)
            menu.display { }
            requireNotNull(action).onShortClick()
            assertTrue(menu.isDisplayed)
        }
        compose.runOnIdle {
            assertSame(retained, action)
            assertFalse(requireNotNull(retained).enabled)
            assertEquals(R.drawable.sync, requireNotNull(retained).iconId)
            assertEquals(appearance.colorPalette.text, color)
            assertEquals(context.getString(R.string.playlist_refresh_on_open_enable), title)
            assertFalse(PlaylistRefreshPreferences(context).get(row))
            requireNotNull(retained).onShortClick()
            requireNotNull(retained).onShortClick()
            assertFalse(requireNotNull(retained).enabled)
            assertFalse(PlaylistRefreshPreferences(context).get(row))
            assertFalse(context.preferences.getBoolean("playlist_refresh_on_open_999", false))
        }
        compose.runOnIdle { PlaylistRefreshPreferences(context).set(row.id, true) }
        compose.runOnIdle {
            assertSame(retained, action)
            assertTrue(requireNotNull(retained).enabled)
            assertEquals(R.drawable.sync_off, requireNotNull(retained).iconId)
            assertEquals(appearance.colorPalette.accent, color)
        }
    }


    @Test fun `no action swipe direction never invokes callback while opposite configured action works`() {
        var removed = 0
        var played = 0
        val appearance = appearance()
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                SwipeableContent(
                    swipeToLeftIcon = null,
                    swipeToRightIcon = R.drawable.play_skip_forward,
                    onSwipeToLeft = { removed++ },
                    onSwipeToRight = { played++ },
                    modifier = Modifier.testTag("swipe").size(300.dp, 64.dp),
                ) { Box(Modifier.size(300.dp, 64.dp)) }
            }
        }
        compose.onNodeWithTag("swipe").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(0, played) }
        compose.onNodeWithTag("swipe").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(1, played) }
        compose.onNodeWithTag("swipe").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(2, played) }
        compose.onNodeWithTag("swipe").performTouchInput {
            down(center)
            moveTo(center + Offset(10f, 0f))
            cancel()
        }
        compose.onNodeWithTag("swipe").performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(2, played) }
        compose.onNodeWithTag("swipe").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(3, played) }
    }

    @Test fun `radio keeps live binder state exact start action and menu dismissal with the shared base`() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val active = mutableStateOf(false)
        every { binder.isRadioActive } answers { active.value }
        every { binder.startRadio(any<MediaItem>(), false, null, true) } answers { active.value = true }
        every { binder.stopRadio(showToast = true) } answers { active.value = false }
        every { binder.radioActionTextRes } answers {
            if (active.value) R.string.radio_action_stop else R.string.radio_action_start
        }
        val song = Song(id = "radio-song", title = "Radio song", durationText = null, thumbnailUrl = null)
        val menu = MenuState()
        var radio: Radio? = null
        var color: Color? = null
        var title: String? = null
        val appearance = appearance()
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalMenuState provides menu,
                LocalPlayerServiceBinder provides binder,
            ) {
                radio = Radio { listOf(song) }
                color = requireNotNull(radio).color
                title = requireNotNull(radio).menuIconTitle
            }
        }
        compose.runOnIdle {
            assertEquals(R.drawable.radio, requireNotNull(radio).iconId)
            assertEquals(appearance.colorPalette.text, color)
            assertEquals(context.getString(R.string.radio_action_start), title)
            menu.display { }
            requireNotNull(radio).onShortClick()
            assertFalse(menu.isDisplayed)
            verify(exactly = 1) {
                binder.startRadio(match<MediaItem> { it.mediaId == song.id }, false, null, true)
            }
            every { binder.player.currentMediaItem } returns null
        }
        compose.runOnIdle {
            assertEquals(R.drawable.radio_stop, requireNotNull(radio).iconId)
            assertEquals(appearance.colorPalette.accent, color)
            assertEquals(context.getString(R.string.radio_action_stop), title)
            menu.display { }
            requireNotNull(radio).onShortClick()
            assertFalse(menu.isDisplayed)
            verify(exactly = 1) { binder.stopRadio(showToast = true) }
        }
    }

    private fun appearance(): Appearance {
        val shape = RoundedCornerShape(20.dp)
        return Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape,
            uiRoundnessShape = shape,
            artistThumbnailShape = shape,
        )
    }

}
