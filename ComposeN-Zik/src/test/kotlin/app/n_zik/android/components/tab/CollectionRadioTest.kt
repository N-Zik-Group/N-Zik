package app.n_zik.android.components.tab

import androidx.media3.common.util.UnstableApi
import app.n_zik.android.playback.services.PlayerServiceModern
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@UnstableApi
class CollectionRadioTest {
    @Test fun `a lost binder skips target resolution and declines the action`() {
        val binder: PlayerServiceModern.Binder? = null

        assertFalse(binder.toggleCollectionRadio { error("Targets require a connected radio service") })
    }

    @Test fun `an active radio stops without resolving any targets`() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        every { binder.isRadioActive } returns true
        every { binder.player.currentMediaItem } returns null

        assertTrue(binder.toggleCollectionRadio { error("Stopping radio must not need a seed") })
        verify(exactly = 1) { binder.stopRadio() }
    }
}
