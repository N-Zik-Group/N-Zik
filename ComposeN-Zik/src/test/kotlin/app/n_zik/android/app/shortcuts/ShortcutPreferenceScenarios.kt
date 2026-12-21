package app.n_zik.android.app.shortcuts

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import app.n_zik.android.feature.settings.dialog.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.data.profiles.preferences.currentProfileEntries

internal class ShortcutPreferenceScenarios(
    private val everyId: String,
) {

    private fun prefsHolding(order: String?, enabled: String?): SharedPreferences = mockk {
        every { getString(appShortcutsOrderKey, null) } returns order
        every { getString(appShortcutsEnabledKey, null) } returns enabled
    }

    private fun prefsWithWrongType(): SharedPreferences = mockk {
        every { getString(any(), any()) } throws ClassCastException()
    }

    fun `the dialog shows exactly the shortcuts the launcher registers, cap included`() {
        val (order, toggles) = AppShortcutsSettingsDialog.loadPrefs(prefsHolding(everyId, everyId))
        val shown = order.filterIndexed { index, _ -> toggles[index] }

        assertEquals(MAX_ACTIVE_SHORTCUTS, shown.size)
        assertTrue(SHORTCUT_RESCUE_ID in shown)
        assertEquals(resolveActiveShortcutIds(everyId, everyId).toSet(), shown.toSet())
    }

    fun `the dialog falls back to the defaults when the stored values have the wrong type`() {
        val (order, toggles) = AppShortcutsSettingsDialog.loadPrefs(prefsWithWrongType())
        val shown = order.filterIndexed { index, _ -> toggles[index] }

        assertEquals(ALL_SHORTCUT_IDS.toSet(), order.toSet())
        assertEquals(DEFAULT_ACTIVE_SHORTCUT_IDS.toSet(), shown.toSet())
    }

    fun `the dialog keeps a stored per-profile shortcut when the valid id set is dynamic`() {
        // A stored profile shortcut must survive loadPrefs against the live dynamic id set. A
        // regression to the fixed id set would drop it from the order, then silently disable it

        // on confirm (savePrefs rewrites the enabled set from the rows present).
        val prefs = prefsHolding("rescue,profile_work", "rescue,profile_work")

        val (order, toggles) = AppShortcutsSettingsDialog.loadPrefs(
            prefs,
            dynamicShortcutIds(listOf("work" to "Work")),
        )
        val shown = order.filterIndexed { index, _ -> toggles[index] }
        assertTrue("profile_work" in shown)

        // The fixed set (the pre-profile behavior) would have dropped the profile shortcut.
        val fixedOrder = AppShortcutsSettingsDialog.loadPrefs(prefs).first
        assertFalse("profile_work" in fixedOrder)
    }

    fun `registration falls back to the defaults when the stored values have the wrong type`() {
        // No user profile in this scenario: the dynamic valid-id set is the fixed one only.
        val context = mockk<Context> {
            every { getSharedPreferences("preferences", Context.MODE_PRIVATE) } returns prefsWithWrongType()
        }
        mockkStatic("app.n_zik.android.data.profiles.preferences.ProfilePreferencesKt")
        every { context.currentProfileEntries() } returns emptyList()

        assertEquals(
            listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_LIBRARY_ID, SHORTCUT_RESCUE_ID),
            resolveActiveShortcutIds(context)
        )
    }
}
