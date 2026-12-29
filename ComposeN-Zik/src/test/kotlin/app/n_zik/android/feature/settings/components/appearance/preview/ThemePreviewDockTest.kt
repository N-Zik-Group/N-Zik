package app.n_zik.android.feature.settings.components.appearance.preview

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.feature.player.components.miniplayer.APP_HEADER_HEIGHT
import app.n_zik.android.feature.player.components.miniplayer.MINI_PLAYER_TOP_GAP

class ThemePreviewDockTest {
    @Test
    fun `preview reserves only visible top tabs and leaves side rails below the safe area`() {
        val safe = PaddingValues(top = 27.dp)
        val horizontal = 27.dp + APP_HEADER_HEIGHT + MINI_PLAYER_TOP_GAP
        assertEquals(horizontal + 45.dp, previewTopInset(NavigationBarPosition.Top, true, safe, 45.dp))
        assertEquals(horizontal, previewTopInset(NavigationBarPosition.Top, false, safe, 45.dp))
        assertEquals(horizontal, previewTopInset(NavigationBarPosition.BottomFloating, true, safe, 45.dp))
        assertEquals(27.dp, previewTopInset(NavigationBarPosition.Left, true, safe, 45.dp))
        assertEquals(27.dp, previewTopInset(NavigationBarPosition.Right, false, safe, 45.dp))
    }
}
