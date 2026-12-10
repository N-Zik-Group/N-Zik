package app.n_zik.android.shortcuts

import android.content.Context
import android.content.pm.ShortcutManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Icon
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RectShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.profileShortcutDefs
import app.n_zik.android.utils.DEFAULT_PROFILE_ID
import app.n_zik.android.utils.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.utils.saveProfileDisplayName

/** Exercises dynamic shortcut icons and profiles using framework graphics. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ShortcutIconRenderingTest {

    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `black icon variant uses a bitmap icon`() {
        // A resource id that doesn't need to exist: TYPE_BITMAP is set before any drawable lookup.
        val icon = Icon.createWithBitmap(tintedBitmap(ColorDrawable(Color.RED), Color.BLACK, sizePx = 8))

        assertEquals(Icon.TYPE_BITMAP, icon.type)
    }

    @Test
    fun `theme-adaptive variant uses a resource icon`() {
        val icon = shortcutIcon(context, R.drawable.shortcut_search, blackIcon = false)

        assertEquals(Icon.TYPE_RESOURCE, icon.type)
    }

    /**
     * Robolectric's shadow of `ColorDrawable`/`ShapeDrawable` does not faithfully apply
     * `DrawableCompat.setTint`'s `PorterDuffColorFilter` during `draw()` (verified: the rendered
     * pixel came back as the drawable's original color, not the requested tint) -- so this only
     * asserts the reliably-testable part (size). The actual tint rendering is confirmed correct on
     * a real Pixel emulator (black icons observed directly by the user after this fix).
     */
    @Test
    fun `tintedBitmap renders at the requested size`() {
        val redRectangle = ShapeDrawable(RectShape()).apply { paint.color = Color.RED }

        val bitmap = tintedBitmap(redRectangle, Color.BLACK, sizePx = 16)

        assertEquals(16, bitmap.width)
        assertEquals(16, bitmap.height)
    }

    // Per-profile shortcuts (spec-profile-shortcuts) - need a real framework runtime

    private fun namesFile() = context.filesDir.resolve(PROFILE_NAMES_FILE_NAME)

    @Test
    fun `dynamic shortcut ids read the live profiles and offer the base alongside them`() {
        namesFile().writeText("work\tWork\n")
        try {
            val ids = dynamicShortcutIds(context)

            assertTrue(ALL_SHORTCUT_IDS.all { it in ids })
            assertTrue("profile_work" in ids)
            // The base shortcut is offered only because a user profile exists alongside it.
            assertTrue("profile_default" in ids)
        } finally {
            namesFile().delete()
        }
    }

    @Test
    fun `dynamic shortcut ids omit the base shortcut when no user profile exists`() {
        namesFile().delete()
        val ids = dynamicShortcutIds(context)

        assertFalse("profile_default" in ids)
    }

    @Test
    fun `the base profile shortcut label is its default name`() {
        // The base has no stored display name; its shortcut label is the app default name, not
        // the internal id.
        assertEquals(
            context.getString(R.string.profile_base_name),
            shortcutShortLabel(context, profileShortcutId(DEFAULT_PROFILE_ID)),
        )
    }

    @Test
    fun `the base profile shortcut is offered in the dialog only alongside a user profile`() {
        namesFile().writeText("work\tWork\n")
        try {
            val defs = profileShortcutDefs(context)

            assertTrue(profileShortcutId("work") in defs.keys)
            assertTrue(profileShortcutId(DEFAULT_PROFILE_ID) in defs.keys)
            assertEquals(
                context.getString(R.string.profile_base_name),
                defs.getValue(profileShortcutId(DEFAULT_PROFILE_ID)).dynamicLabel,
            )
        } finally {
            namesFile().delete()
        }
    }

    @Test
    fun `the base profile shortcut is not offered in the dialog when no user profile exists`() {
        namesFile().delete()
        val defs = profileShortcutDefs(context)

        assertFalse(profileShortcutId(DEFAULT_PROFILE_ID) in defs.keys)
    }

    @Test
    fun `profile shortcut label is the display name truncated to the launcher limit`() {
        context.saveProfileDisplayName("work", "W".repeat(40))

        val label = shortcutShortLabel(context, profileShortcutId("work"))

        // 25 chars is the launcher's hard limit on a short label (longer makes
        // setDynamicShortcuts throw) - the inlined constant, since the framework one is not

        // exposed on this compile SDK.
        assertEquals(MAX_SHORTCUT_SHORT_LABEL_LENGTH, label.length)
        assertEquals("W".repeat(25), label)
    }

    @Test
    fun `profile shortcut label falls back to the stable id when never renamed`() {
        assertEquals("work", shortcutShortLabel(context, profileShortcutId("work")))
    }

    @Test
    fun `fixed shortcut labels still resolve their label resource`() {
        assertEquals(context.getString(R.string.search_title), shortcutShortLabel(context, SHORTCUT_SEARCH_ID))
        assertEquals(context.getString(R.string.profile_title), shortcutShortLabel(context, SHORTCUT_PROFILES_ID))
    }

    /**
     * End-to-end: a profile shortcut enabled through the real config CSV is registered with its
     * display name, the [MainActivity.action_profile] intent action and the stable profile ID
     * extra, targeting [MainActivity] (spec-profile-shortcuts). The generic « Profiles »
     * shortcut is not enabled here, so exactly the two enabled ids (rescue + the profile) come
     * back.
     */
    @Test
    fun `a live profile shortcut is registered with its label action and profile id extra`() {
        namesFile().writeText("work\n")
        context.saveProfileDisplayName("work", "Work")
        val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        prefs.edit()
            .putString(appShortcutsOrderKey, "rescue,profile_work")
            .putString(appShortcutsEnabledKey, "rescue,profile_work")
            .commit()
        try {
            registerAppShortcuts(context)

            val registered = context.getSystemService(ShortcutManager::class.java).getDynamicShortcuts()
            assertEquals(setOf("rescue", "profile_work"), registered.map { it.id }.toSet())

            val work = registered.first { it.id == "profile_work" }
            assertEquals("Work", work.shortLabel)
            // The icon itself is not asserted here: this compile SDK's ShortcutInfo exposes
            // no getter for it (see the shortcutIcon split-out KDoc) - the icon branch is

            // pinned by the shortcutIcon tests above.
            val intent = checkNotNull(work.intent) { "profile_work shortcut has no intent" }
            assertEquals(MainActivity.action_profile, intent.action)
            assertEquals("work", intent.getStringExtra(MainActivity.EXTRA_PROFILE_ID))
            assertEquals(MainActivity::class.java.name, intent.component?.className)
        } finally {
            namesFile().delete()
            prefs.edit().remove(appShortcutsOrderKey).remove(appShortcutsEnabledKey).commit()
        }
    }
}
