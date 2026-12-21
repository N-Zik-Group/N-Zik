package app.n_zik.android.feature.player.components.actions

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.Density
import app.n_zik.android.feature.library.options.SongsNumber
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerMiniQueuePageSizeTest {
    @Test
    fun configuredTracksShareTheWholeViewport() {
        val limit = mutableStateOf(SongsNumber.`2`)
        val pager = PagerState(pageCount = { 9 })
        val viewPort = PagerViewPort(limit, pager)
        fun size(space: Int) = with(viewPort) { Density(1f).calculateMainAxisPageSize(space, 10) }

        assertEquals(145, size(300))
        limit.value = SongsNumber.`3`
        assertEquals(100, size(320))
        limit.value = SongsNumber.`9`
        assertEquals(0, size(50))
    }

    @Test
    fun singleAvailableTrackUsesTheWholeViewport() {
        val pager = PagerState(pageCount = { 1 })
        val viewPort = PagerViewPort(mutableStateOf(SongsNumber.`2`), pager)
        assertEquals(300, with(viewPort) { Density(1f).calculateMainAxisPageSize(300, 10) })
    }
}
