package app.n_zik.android.feature.player.components.miniplayer

import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MiniPlayerBottomAnchorTest {
    @Test
    fun `standalone mini adds four dp to the Android safe inset`() {
        assertEquals(4.dp, landscapeMiniPlayerBottomPadding(0.dp))
        assertEquals(16.dp, landscapeMiniPlayerBottomPadding(12.dp))
    }

    @Test
    fun `each visible dock retains its existing padding and folds into the same standalone gap`() {
        val standalonePadding = 16.dp
        for (dockPadding in listOf(76.dp, 90.dp)) {
            assertEquals(standalonePadding, landscapeMiniPlayerBottomPadding(12.dp, dockPadding, 0f))
            assertEquals((standalonePadding + dockPadding) / 2f, landscapeMiniPlayerBottomPadding(12.dp, dockPadding, .5f))
            assertEquals(dockPadding, landscapeMiniPlayerBottomPadding(12.dp, dockPadding, 1f))
        }
    }
}
