package app.n_zik.android.app.navigation.tabs.playback

import androidx.media3.common.util.UnstableApi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.playback.services.PlayerServiceModern

@UnstableApi
class CollectionRadioTest {
    @Test fun `disconnected radio is disabled and keeps its menu open`() {
        val menu = MenuState().apply { display { } }
        val radio = Radio(null, menu) { error("Disconnected radio must not resolve a seed") }

        assertFalse(radio.isEnabled)
        radio.onShortClick()
        assertTrue(menu.isDisplayed)
    }

    @Test fun `connected radio stops the active station and closes the menu`() {
        val menu = MenuState().apply { display { } }
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.isRadioActive } returnsMany listOf(true, false)
        every { binder.player.currentMediaItem } returns null
        val radio = Radio(binder, menu) { error("Stopping radio must not need a seed") }

        assertTrue(radio.isEnabled)
        radio.onShortClick()
        verify(exactly = 1) { binder.stopRadio(showToast = true) }
        assertFalse(menu.isDisplayed)
    }

    @Test fun `a lost binder skips target resolution and declines the action`() {
        val binder: PlayerServiceModern.Binder? = null

        assertFalse(binder.toggleCollectionRadio { error("Targets require a connected radio service") })
    }

    @Test fun `refused radio commands keep the menu open`() {
        val menu = MenuState().apply { display { } }
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val seed = mockk<androidx.media3.common.MediaItem>()
        every { binder.isRadioActive } returns false

        Radio(binder, menu) { seed }.onShortClick()
        verify(exactly = 1) { binder.startRadio(seed, isExplicit = true) }
        assertTrue(menu.isDisplayed)

        every { binder.isRadioActive } returns true
        assertFalse(binder.toggleCollectionRadio { error("Stopping radio must not need a seed") })
        verify(exactly = 1) { binder.stopRadio(showToast = true) }
    }

    @Test fun `an active radio stops without resolving any targets`() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.isRadioActive } returnsMany listOf(true, false)
        every { binder.player.currentMediaItem } returns null

        assertTrue(binder.toggleCollectionRadio { error("Stopping radio must not need a seed") })
        verify(exactly = 1) { binder.stopRadio(showToast = true) }
    }
}
