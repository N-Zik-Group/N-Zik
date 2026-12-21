package app.n_zik.android.design.dialog.common.actions

import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.util.UnstableApi
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.models.Song

@UnstableApi
class DeleteSongDialogTest {
    @Test
    fun `dismissing song deletion allows reopening it from the same menu`() {
        val menuState = MenuState().apply { display {} }
        val song = Song(id = "track", title = "Track", durationText = null, thumbnailUrl = null)
        val dialog = DeleteSongDialog(mutableStateOf(false), menuState, binder = null, getSong = { song })
        dialog.onShortClick()
        assertTrue(dialog.isActive)

        dialog.onDismiss()

        assertFalse(dialog.isActive)
        assertTrue(menuState.isDisplayed)

        dialog.onShortClick()
        assertTrue(dialog.isActive)
    }
}
