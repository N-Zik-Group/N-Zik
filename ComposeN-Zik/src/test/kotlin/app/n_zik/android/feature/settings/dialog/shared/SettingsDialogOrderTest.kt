package app.n_zik.android.feature.settings.dialog.shared

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class SettingsDialogOrderTest {
    private val defaults = listOf("a", "b", "c")

    @Test fun savedOrderKeepsFirstKnownIdsThenAppendsMissingDefaults() {
        assertSame(defaults, dialogOrder("  ", defaults))
        assertSame(defaults, dialogOrder("invalid", defaults))
        assertSame(defaults, dialogOrder("""["c",42]""", defaults))
        assertEquals(listOf("c", "a", "b"), dialogOrder("""["c","removed","c","a"]""", defaults))
        assertEquals(defaults, dialogOrder("[]", defaults))
    }

    @Test fun movesRequireBothKeysFromTheSameTab() {
        assertNull(movedDialogOrder(defaults, "a", "pl_c", "pl_"))
        assertNull(movedDialogOrder(defaults, "pl_b", "pl_x", "pl_"))
        assertEquals(listOf("b", "c", "a"), movedDialogOrder(defaults, "pl_a", "pl_c", "pl_"))
        assertEquals(listOf("c", "a", "b"), movedDialogOrder(defaults, "c", "a"))
        assertEquals(listOf("a", "b", "c"), defaults)
    }

    @Test fun checkedValuesTravelWithTheirIds() {
        val checked = listOf(false, true, true)
        var calls = 0
        moveDialogToggle(defaults, checked, "a", "removed") { _, _ -> error("Unknown target") }
        moveDialogToggle(defaults, checked, "a", "c") { order, toggles ->
            calls++
            assertEquals(listOf("b", "c", "a"), order)
            assertEquals(listOf(true, true, false), toggles)
            assertEquals(dialogTogglesById(defaults, checked), dialogTogglesById(order, toggles))
        }
        assertEquals(1, calls)
        assertEquals(listOf(false, true, true), checked)
    }
}
