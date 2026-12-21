package app.n_zik.android.app.intents.shortcuts

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.n_zik.android.MainActivity
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.app.intents.entry.isSelfConsumedShortcutAction
import app.n_zik.android.app.intents.entry.profileSwitchTarget

class MainActivityProfileShortcutDecisionTest {
    @Test
    fun `a tap on a different live profile is a switch to that profile`() {
        assertEquals("work", profileSwitchTarget("work", "default", listOf("work", "home")))
    }

    @Test
    fun `a tap on the base profile while a user profile is active is a switch back to the base`() {
        // The base is a valid target alongside the user profiles (validProfileIds includes it),
        // so the launcher can switch back to the base from a user profile.
        assertEquals(DEFAULT_PROFILE_ID, profileSwitchTarget(DEFAULT_PROFILE_ID, "work", listOf(DEFAULT_PROFILE_ID, "work")))
    }

    @Test
    fun `a tap on the active profile is a bare launch`() {
        assertNull(profileSwitchTarget("work", "work", listOf("work", "home")))
    }

    @Test
    fun `a tap on an unknown or deleted profile is ignored`() {
        // The app never points itself at a profile that does not exist (cold: bare launch,
        // warm: bare consumption - both driven by this decision).
        assertNull(profileSwitchTarget("gone", "default", listOf("work")))
        assertNull(profileSwitchTarget(null, "default", listOf("work")))
        assertNull(profileSwitchTarget("", "default", listOf("work")))
    }

    @Test
    fun `the self-consumed shortcut actions are the ones excluded from the home-tab shortcut state`() {
        // Feeding them to shortcutIntentAction would pop the back stack to home, which is not
        // their job (they have their own consumption paths).
        assertTrue(isSelfConsumedShortcutAction(MainActivity.action_profiles))
        assertTrue(isSelfConsumedShortcutAction(MainActivity.action_profile))
        assertTrue(isSelfConsumedShortcutAction(MainActivity.action_debug_open_updater))
        assertFalse(isSelfConsumedShortcutAction(MainActivity.action_search))
        assertFalse(isSelfConsumedShortcutAction(MainActivity.action_library))
        assertFalse(isSelfConsumedShortcutAction(null))
        assertFalse(isSelfConsumedShortcutAction(Intent.ACTION_MAIN))
    }
}
