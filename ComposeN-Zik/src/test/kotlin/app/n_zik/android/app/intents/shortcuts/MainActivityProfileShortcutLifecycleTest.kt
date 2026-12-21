package app.n_zik.android.app.intents.shortcuts

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.MainActivity
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profileLastUsed
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.app.intents.entry.profileShortcutTarget

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MainActivityProfileShortcutLifecycleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun profileIntent(profileId: String): Intent =
        Intent().apply {
            action = MainActivity.action_profile
            putExtra(MainActivity.EXTRA_PROFILE_ID, profileId)
        }

    private fun profilesIntent(): Intent =
        Intent().apply { action = MainActivity.action_profiles }

    @Before
    fun setUpProfiles() {
        // One user profile exists, the base profile is active, the names file is fresh.
        setActiveProfile(DEFAULT_PROFILE_ID, context)
        context.filesDir.resolve(PROFILE_NAMES_FILE_NAME).writeText("work\tWork\n")
    }

    @Test
    fun `a direct profile intent decodes to its profile id`() {
        assertEquals("work", profileShortcutTarget(profileIntent("work")))
    }

    @Test
    fun `a direct profile intent without the id extra decodes to nothing`() {
        val intent = Intent().apply { action = MainActivity.action_profile }
        assertNull(profileShortcutTarget(intent))
    }

    @Test
    fun `the generic profiles intent decodes to no direct profile`() {
        // Its consumption is the navigation target (openProfilesShortcut), not a profile.
        assertNull(profileShortcutTarget(profilesIntent()))
        assertNull(profileShortcutTarget(Intent(Intent.ACTION_MAIN)))
        assertNull(profileShortcutTarget(null))
    }

    @Test
    fun `cold start on a different valid profile launches in that profile and strips the extra`() {
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, profileIntent("work"))
            .create()
            .get()

        // The active profile is set BEFORE startApp runs, so the first per-profile state read
        // already sees the tapped profile (COLD_PROFIL_NOUVEAU).
        assertEquals("work", getActiveProfile(activity))
        // The tap counts as a use from this launch (spec-profiles-page-face semantics).
        assertTrue((activity.profileLastUsed("work") ?: 0L) > 0L)
        // One-shot: the kept intent carries the extra no more (singleTask re-delivery is inert).
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
        // A direct profile shortcut launches, it does not open the profiles page.
        assertFalse(activity.openProfilesShortcut)
    }

    @Test
    fun `cold start on the base profile from a user profile switches back to the base`() {
        // COLD_BACK_TO_BASE: a user profile is active; tapping the base shortcut sets the base
        // active before launch, so the launch lands in the base.
        setActiveProfile("work", context)
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, profileIntent(DEFAULT_PROFILE_ID))
            .create()
            .get()

        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
        assertFalse(activity.openProfilesShortcut)
    }

    @Test
    fun `cold start on the already active profile is a bare launch`() {
        // COLD_MEME_PROFIL: no switch, no restart - just a normal launch in the current profile.
        setActiveProfile("work", context)
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, profileIntent("work"))
            .create()
            .get()

        assertEquals("work", getActiveProfile(activity))
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
    }

    @Test
    fun `cold start on a deleted profile is ignored and the extra is still stripped`() {
        // COLD_PROFIL_PARTI: the profile no longer exists - the tap is ignored (no crash), the
        // extra is stripped anyway, so the re-delivery decodes to nothing.
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, profileIntent("gone"))
            .create()
            .get()

        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
        assertFalse(activity.openProfilesShortcut)
    }

    @Test
    fun `cold start on the generic profiles shortcut records the navigation target`() {
        // GENERIC_OPEN (cold): the profiles page opens after the normal start - the intent only
        // records the target, the active profile is untouched.
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, profilesIntent())
            .create()
            .get()

        assertTrue(activity.openProfilesShortcut)
        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
    }

    @Test
    fun `cold start from the launcher icon does not record any profile shortcut target`() {
        val activity = Robolectric
            .buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN))
            .create()
            .get()

        assertFalse(activity.openProfilesShortcut)
        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
    }

    @Test
    fun `warm start on the active profile consumes without switching`() {
        // WARM_MEME_PROFIL: bare consumption - no switch, no restart, extra stripped.
        setActiveProfile("work", context)
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(profileIntent("work"))
        val activity = controller.get()

        assertEquals("work", getActiveProfile(activity))
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
        assertFalse(activity.openProfilesShortcut)
    }

    @Test
    fun `warm start on the already active base consumes without switching`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(profileIntent(DEFAULT_PROFILE_ID))
        val activity = controller.get()

        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
    }

    @Test
    fun `a warm profile tap never feeds the home-tab shortcut state`() {
        setActiveProfile("work", context)
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(profileIntent("work"))

        assertNull(controller.get().shortcutIntentAction)
    }

    @Test
    fun `warm start on an unknown profile consumes without switching`() {
        // The profile does not exist (deleted since the shortcut was registered): bare
        // consumption, no switch, no crash, extra stripped.
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(profileIntent("gone"))
        val activity = controller.get()

        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
        assertFalse(activity.intent.hasExtra(MainActivity.EXTRA_PROFILE_ID))
    }

    @Test
    fun `warm start on the generic profiles shortcut records the navigation target`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        controller.newIntent(profilesIntent())
        val activity = controller.get()

        assertTrue(activity.openProfilesShortcut)
        assertEquals(DEFAULT_PROFILE_ID, getActiveProfile(activity))
    }

    @Test
    fun `warm foreign intents do not clobber a pending generic profiles target`() {
        // The pending target is held until the navigation effect runs (gated on onboarding):
        // a foreign tap in between must preserve it, or the profiles page would be lost.
        val controller = Robolectric
            .buildActivity(MainActivity::class.java, profilesIntent())
            .create()
        assertTrue(controller.get().openProfilesShortcut)

        controller.newIntent(Intent().setAction(Intent.ACTION_VIEW))

        assertTrue(controller.get().openProfilesShortcut)
    }
}
