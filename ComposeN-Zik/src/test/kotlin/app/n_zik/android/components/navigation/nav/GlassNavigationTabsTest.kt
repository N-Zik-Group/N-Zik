package app.n_zik.android.components.navigation.nav

import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GlassNavigationTabsTest {
    @Test fun `global clear and zero refraction remain zero throughout selector motion`() {
        val settings = app.n_zik.android.components.glass.GlassSettings(blur = 0f, vibrancy = 0f, depth = 0f, amount = 0f)
        for (press in listOf(0f, .5f, 1f)) for (exposure in listOf(0f, .5f, 1f)) {
            assertEquals(GlassTabOptics(0f, 1f, 0f, 0f), glassTabOptics(settings, press, exposure))
        }
    }

    @Test fun `selector retains press choreography at configured strengths`() {
        val settings = app.n_zik.android.components.glass.GlassSettings(blur = 12f, vibrancy = 2f, depth = .25f, amount = .5f)
        assertEquals(GlassTabOptics(12f, 2f, 0f, 0f), glassTabOptics(settings, 0f, 1f))
        assertEquals(GlassTabOptics(0f, 2f, 12f, 24f), glassTabOptics(settings, 1f, 1f))
        assertEquals(GlassTabOptics(3f, 1.5f, 3f, 6f), glassTabOptics(settings, .5f, .5f))
    }
    @Test
    fun `mini player clearance accommodates the expanded glass selector`() {
        val pressedHeight = (GlassNavigationBarHeight.value - 8f) * (78f / 56f)
        val topOverhang = (pressedHeight - GlassNavigationBarHeight.value) / 2f
        assertTrue(GlassNavigationPlayerGap.value >= topOverhang + 4f)
        val overshootHeight = (GlassNavigationBarHeight.value - 8f) * 1.45f
        assertTrue(GlassNavigationPlayerGap.value >= (overshootHeight - GlassNavigationBarHeight.value) / 2f + 4f)
    }

    @Test
    fun `dragging moves across actual tab extent and clamps at ends`() {
        assertEquals(1.5f, glassDraggedTab(1f, 40f, 320f, 4, false))
        assertEquals(3f, glassDraggedTab(1f, 1000f, 320f, 4, false))
        assertEquals(0f, glassDraggedTab(1f, -1000f, 320f, 4, false))
    }

    @Test
    fun `rtl reverses horizontal travel without reversing vertical navigation`() {
        assertEquals(0.5f, glassDraggedTab(1f, 40f, 320f, 4, true))
        assertEquals(1.5f, glassDraggedTab(1f, 40f, 320f, 4, false))
    }

    @Test
    fun `release selects nearest tab while incomplete measurement cannot create invalid positions`() {
        assertEquals(1, glassSettledTab(1.49f, 4))
        assertEquals(2, glassSettledTab(1.5f, 4))
        assertEquals(3, glassSettledTab(8f, 4))
        assertEquals(0, glassSettledTab(Float.NaN, 4))
        assertEquals(0, glassSettledTab(2f, 0))
        assertEquals(1f, glassDraggedTab(1f, 40f, 0f, 4, false))
        assertEquals(1f, glassDraggedTab(1f, Float.NaN, 320f, 4, false))
    }
    @Test
    fun `pressed selector stretches along travel and remains bounded at extreme velocity`() {
        val pressed = 78f / 56f
        assertEquals(pressed, glassTabStretch(pressed, 0f, true))
        assertEquals(pressed, glassTabStretch(pressed, 0f, false))
        assertEquals(pressed / 0.8f, glassTabStretch(pressed, 10000f, true))
        assertEquals(pressed * 0.8f, glassTabStretch(pressed, 10000f, false))
        assertEquals(pressed / 1.2f, glassTabStretch(pressed, -10000f, true))
        assertEquals(pressed * 1.2f, glassTabStretch(pressed, -10000f, false))
    }
    @Test
    fun `rail height reserves each tab and both edge insets`() {
        assertEquals(200.dp, glassRailTabsHeight(3))
        assertEquals(264.dp, glassRailTabsHeight(4))
    }
}
