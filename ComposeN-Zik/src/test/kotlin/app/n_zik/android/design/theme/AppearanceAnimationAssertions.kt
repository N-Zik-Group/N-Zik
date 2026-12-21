package app.n_zik.android.design.theme

import kotlin.math.abs
import androidx.compose.material3.ExperimentalMaterial3Api
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue

@OptIn(ExperimentalMaterial3Api::class)
internal class AppearanceAnimationAssertions(
    private val red: Appearance,
    private val blue: Appearance,
    private val green: Appearance,
) {

    fun assertIntermediate(value: Appearance, from: Appearance, target: Appearance) {
        assertNotEquals(from.colorPalette.background0, value.colorPalette.background0)
        assertNotEquals(target.colorPalette.background0, value.colorPalette.background0)
        assertEquals(value.colorPalette.text, value.typography.s.color)
        assertTrue(value.colorPalette.background0.alpha > 0f)
    }

    fun assertPaletteColorsNear(expected: Appearance, actual: Appearance) {
        val expectedColor = expected.colorPalette.background0
        val actualColor = actual.colorPalette.background0
        assertEquals(expectedColor.red, actualColor.red, 2f / 255f)
        assertEquals(expectedColor.green, actualColor.green, 2f / 255f)
        assertEquals(expectedColor.blue, actualColor.blue, 2f / 255f)
    }

    fun assertRetargetContinuity(previous: Appearance, origin: Appearance, oldTarget: Appearance) {
        val before = previous.colorPalette.background0
        val after = origin.colorPalette.background0
        val endpoint = oldTarget.colorPalette.background0
        // The old animation can deliver one final frame before target recomposition cancels it.
        assertTrue(abs(before.red - after.red) <= 0.16f)
        assertTrue(abs(before.green - after.green) <= 0.16f)
        assertTrue(abs(before.blue - after.blue) <= 0.16f)
        assertNotEquals(endpoint, after)
        assertEquals(after, origin.typography.s.color)
    }
}
