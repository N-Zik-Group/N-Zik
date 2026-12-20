package app.n_zik.android.shortcuts

import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.components.dialog.settings.navigation.defaultShortcutsOrder
import app.n_zik.android.components.ui.screens.rescue.RescueActivity

class ShortcutIconSyncTest {

    private val shortcutPreferenceScenarios by lazy { ShortcutPreferenceScenarios(everyId) }

    @After
    fun tearDown() {
        // The dynamic-valid-set tests statically stub the profile entries; never leak them.
        unmockkAll()
    }

    @Test
    fun `google launcher package is detected`() {
        assertTrue(isGoogleLauncher(GOOGLE_LAUNCHER_PACKAGE))
        assertTrue(isGoogleLauncher("com.google.android.apps.nexuslauncher"))
    }

    @Test
    fun `other launchers are not detected`() {
        assertFalse(isGoogleLauncher("com.miui.home"))
        assertFalse(isGoogleLauncher("com.huawei.launcher"))
        assertFalse(isGoogleLauncher("com.google.android.googlequicksearchbox"))
        assertFalse(isGoogleLauncher(""))
        assertFalse(isGoogleLauncher(null))
    }

    /** Plain JVM (no Robolectric needed): resource ids are compile-time constants, so this maps each shortcut id to its resources/action without ever touching a `Context`. */
    @Test
    fun `each shortcut id maps to its own action and distinct resources`() {
        val specs = ALL_SHORTCUT_IDS.associateWith { shortcutSpec(it) }

        assertEquals(SHORTCUT_SEARCH_ID to MainActivity.action_search, SHORTCUT_SEARCH_ID to specs.getValue(SHORTCUT_SEARCH_ID).third)
        assertEquals(SHORTCUT_ALBUMS_ID to MainActivity.action_albums, SHORTCUT_ALBUMS_ID to specs.getValue(SHORTCUT_ALBUMS_ID).third)
        assertEquals(SHORTCUT_ARTISTS_ID to MainActivity.actions_artists, SHORTCUT_ARTISTS_ID to specs.getValue(SHORTCUT_ARTISTS_ID).third)
        assertEquals(SHORTCUT_LIBRARY_ID to MainActivity.action_library, SHORTCUT_LIBRARY_ID to specs.getValue(SHORTCUT_LIBRARY_ID).third)
        assertEquals(SHORTCUT_PROFILES_ID to MainActivity.action_profiles, SHORTCUT_PROFILES_ID to specs.getValue(SHORTCUT_PROFILES_ID).third)
        assertEquals(SHORTCUT_RESCUE_ID to ACTION_RESCUE, SHORTCUT_RESCUE_ID to specs.getValue(SHORTCUT_RESCUE_ID).third)
        // Every fixed id gets its own label and its own drawable -- no two shortcuts silently
        // share one (the per-profile shortcuts are dynamic and not part of this set).
        assertEquals(ALL_SHORTCUT_IDS.size, specs.values.map { it.first }.distinct().size)
        assertEquals(ALL_SHORTCUT_IDS.size, specs.values.map { it.second }.distinct().size)
    }

    @Test
    fun `6 shortcut IDs are available`() {
        assertEquals(6, ALL_SHORTCUT_IDS.size)
        assertTrue(SHORTCUT_RESCUE_ID in ALL_SHORTCUT_IDS)
        assertTrue(SHORTCUT_SEARCH_ID in ALL_SHORTCUT_IDS)
        assertTrue(SHORTCUT_PROFILES_ID in ALL_SHORTCUT_IDS)
    }

    @Test
    fun `the generic profiles shortcut maps to the profiles icon and action`() {
        val (labelRes, drawableRes, action) = shortcutSpec(SHORTCUT_PROFILES_ID)

        assertEquals(R.string.profile_title, labelRes)
        assertEquals(R.drawable.shortcut_profiles, drawableRes)
        assertEquals("app.n_zik.android.action.profiles", action)
    }

    @Test
    fun `default active shortcuts has 4 entries and includes rescue`() {
        assertEquals(MAX_ACTIVE_SHORTCUTS, DEFAULT_ACTIVE_SHORTCUT_IDS.size)
        assertTrue(SHORTCUT_RESCUE_ID in DEFAULT_ACTIVE_SHORTCUT_IDS)
        assertFalse(SHORTCUT_SEARCH_ID in DEFAULT_ACTIVE_SHORTCUT_IDS)
    }

    @Test
    fun `rescue shortcut uses ACTION_RESCUE intent action`() {
        val (_, _, action) = shortcutSpec(SHORTCUT_RESCUE_ID)
        assertEquals(ACTION_RESCUE, action)
        assertEquals("app.n_zik.android.action.rescue", action)
    }

    @Test
    fun `rescue shortcut uses rescue icon drawable`() {
        val (_, drawableRes, _) = shortcutSpec(SHORTCUT_RESCUE_ID)
        assertEquals(R.drawable.shortcut_rescue, drawableRes)
    }

    // AppShortcutsSettingsDialog order/enabled parsing

    @Test
    fun `parseOrder with empty string returns default order`() {
        val order = AppShortcutsSettingsDialog.parseOrder("")
        assertEquals(defaultShortcutsOrder, order)
    }

    @Test
    fun `parseOrder with valid string preserves order and adds missing`() {
        val order = AppShortcutsSettingsDialog.parseOrder("rescue,albums")
        assertEquals("rescue", order[0])
        assertEquals("albums", order[1])
        // The remaining IDs are appended
        assertTrue(order.containsAll(ALL_SHORTCUT_IDS))
        assertEquals(ALL_SHORTCUT_IDS.size, order.size)
    }

    @Test
    fun `parseOrder ignores unknown IDs`() {
        val order = AppShortcutsSettingsDialog.parseOrder("rescue,nonexistent,albums")
        assertFalse("nonexistent" in order)
        assertEquals(ALL_SHORTCUT_IDS.size, order.size)
    }

    @Test
    fun `parseEnabled with empty string returns defaults`() {
        val enabled = AppShortcutsSettingsDialog.parseEnabled("")
        assertEquals(DEFAULT_ACTIVE_SHORTCUT_IDS.toSet(), enabled)
    }

    @Test
    fun `parseEnabled always includes rescue even if not in string`() {
        val enabled = AppShortcutsSettingsDialog.parseEnabled("search,albums")
        assertTrue(SHORTCUT_RESCUE_ID in enabled)
    }

    @Test
    fun `parseEnabled with valid string includes specified IDs plus rescue`() {
        val enabled = AppShortcutsSettingsDialog.parseEnabled("search,albums")
        assertTrue(SHORTCUT_SEARCH_ID in enabled)
        assertTrue(SHORTCUT_ALBUMS_ID in enabled)
        assertTrue(SHORTCUT_RESCUE_ID in enabled) // always included
        assertFalse(SHORTCUT_ARTISTS_ID in enabled)
    }

    // resolveActiveShortcutIds: the pure function that decides what gets registered

    private val everyId = ALL_SHORTCUT_IDS.joinToString(",")

    @Test
    fun `resolve with nothing stored gives the defaults in order`() {
        assertEquals(
            listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_LIBRARY_ID, SHORTCUT_RESCUE_ID),
            resolveActiveShortcutIds(null, null)
        )
    }

    @Test
    fun `resolve caps at the maximum and gives way to rescue, not the other way round`() {
        val active = resolveActiveShortcutIds(everyId, everyId)

        assertEquals(MAX_ACTIVE_SHORTCUTS, active.size)
        assertTrue(SHORTCUT_RESCUE_ID in active)
        // Survivors keep their stored order; the shortcut that gives way is the last non-rescue one.
        assertEquals(
            listOf(SHORTCUT_SEARCH_ID, SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_RESCUE_ID),
            active
        )
    }

    @Test
    fun `resolve keeps rescue when the enabled list does not mention it`() {
        val active = resolveActiveShortcutIds("albums,artists", "albums,artists")
        assertTrue(SHORTCUT_RESCUE_ID in active)
        assertEquals(listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_RESCUE_ID), active)
    }

    @Test
    fun `resolve keeps rescue when the stored order does not mention it`() {
        // An order missing ids used to make rescue vanish from the launcher.
        val active = resolveActiveShortcutIds("search,albums", "search,albums")
        assertEquals(listOf(SHORTCUT_SEARCH_ID, SHORTCUT_ALBUMS_ID, SHORTCUT_RESCUE_ID), active)
    }

    @Test
    fun `resolve with a blank order still registers the enabled shortcuts`() {
        assertEquals(
            listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_RESCUE_ID),
            resolveActiveShortcutIds("", "albums")
        )
    }

    @Test
    fun `resolve never returns duplicates`() {
        val active = resolveActiveShortcutIds("albums,albums,rescue", "albums,albums,rescue")
        assertEquals(active.distinct(), active)
        assertEquals(listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_RESCUE_ID), active)
    }

    @Test
    fun `resolve ignores unknown ids and falls back to defaults on unusable input`() {
        val defaults = listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_LIBRARY_ID, SHORTCUT_RESCUE_ID)
        assertEquals(defaults, resolveActiveShortcutIds("nope,nada", ""))
        assertEquals(defaults, resolveActiveShortcutIds(",,", ","))
    }

    @Test
    fun `the dialog shows exactly the shortcuts the launcher registers, cap included`() =
        shortcutPreferenceScenarios.`the dialog shows exactly the shortcuts the launcher registers, cap included`()

    @Test
    fun `the dialog falls back to the defaults when the stored values have the wrong type`() =
        shortcutPreferenceScenarios.`the dialog falls back to the defaults when the stored values have the wrong type`()

    @Test
    fun `the dialog keeps a stored per-profile shortcut when the valid id set is dynamic`() =
        shortcutPreferenceScenarios.`the dialog keeps a stored per-profile shortcut when the valid id set is dynamic`()

    @Test
    fun `registration falls back to the defaults when the stored values have the wrong type`() =
        shortcutPreferenceScenarios.`registration falls back to the defaults when the stored values have the wrong type`()

    // Per-profile shortcuts (spec-profile-shortcuts)

    @Test
    fun `profile shortcut id is built from the stable profile id`() {
        assertEquals("profile_work", profileShortcutId("work"))
        assertTrue(isProfileShortcut(profileShortcutId("work")))
        assertEquals("work", profileIdOfShortcut(profileShortcutId("work")))
        // A rename never re-creates the shortcut: the id only depends on the stable id.
        assertEquals("profile_work", profileShortcutId("work"))
    }

    @Test
    fun `fixed shortcut ids are not profile shortcuts`() {
        ALL_SHORTCUT_IDS.forEach {
            assertFalse(isProfileShortcut(it))
            assertEquals(null, profileIdOfShortcut(it))
        }
        // The bare prefix carries no profile id (unreachable through registration - ids only
        // come from real profiles - pinned anyway).
        assertEquals(null, profileIdOfShortcut(PROFILE_SHORTCUT_PREFIX))
    }

    @Test
    fun `dynamic valid ids are the fixed set plus one per user profile`() {
        val ids = dynamicShortcutIds(listOf("work" to "Work", "home" to ""))

        assertTrue(ALL_SHORTCUT_IDS.all { it in ids })
        assertTrue("profile_work" in ids)
        assertTrue("profile_home" in ids)
    }

    @Test
    fun `the base profile gets a direct shortcut only alongside at least one user profile`() {
        // With at least one user profile, the base gets its own direct shortcut (profile_default),
        // so the launcher can switch back to it from a user profile.
        val withUser = dynamicShortcutIds(listOf("default" to "", "work" to "Work"))
        assertTrue("profile_work" in withUser)
        assertTrue("profile_default" in withUser)

        // With only the base, the launcher icon already starts it - no base shortcut. The names
        // file never lists the base, so "base only" is an empty (or corrupt base-line) entry list.
        val baseOnly = dynamicShortcutIds(listOf("default" to ""))
        val none = dynamicShortcutIds(emptyList())
        assertFalse("profile_default" in baseOnly)
        assertFalse("profile_default" in none)
    }

    private val fixedPlusWork = ALL_SHORTCUT_IDS.toSet() + setOf(profileShortcutId("work"))

    @Test
    fun `resolve accepts a live profile shortcut id`() {
        val active = resolveActiveShortcutIds("profile_work,albums", "profile_work", fixedPlusWork)

        assertEquals(listOf("profile_work", SHORTCUT_RESCUE_ID), active)
    }

    @Test
    fun `resolve rejects a profile shortcut id whose profile no longer exists`() {
        // "profile_gone" was valid when stored, but the profile was deleted: the valid set no
        // longer knows it, so it drops out of both order and enabled - and a dead enabled id

        // does not count against the "nothing usable" fallback.
        val active = resolveActiveShortcutIds("profile_gone,albums", "profile_gone", ALL_SHORTCUT_IDS)

        assertFalse("profile_gone" in active)
        assertEquals(
            listOf(SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_LIBRARY_ID, SHORTCUT_RESCUE_ID),
            active
        )
    }

    @Test
    fun `resolve trims at the maximum when profile shortcuts are enabled, keeping rescue`() {
        val valid = ALL_SHORTCUT_IDS.toSet() + setOf(profileShortcutId("work"), profileShortcutId("home"))
        val order = "search,albums,artists,library,profiles,rescue,profile_work,profile_home"
        val active = resolveActiveShortcutIds(order, order, valid)

        assertEquals(MAX_ACTIVE_SHORTCUTS, active.size)
        assertTrue(SHORTCUT_RESCUE_ID in active)
        assertEquals(
            listOf(SHORTCUT_SEARCH_ID, SHORTCUT_ALBUMS_ID, SHORTCUT_ARTISTS_ID, SHORTCUT_RESCUE_ID),
            active
        )
    }

    @Test
    fun `resolve keeps profile shortcuts that come first in the stored order when trimming`() {
        val valid = ALL_SHORTCUT_IDS.toSet() + setOf(profileShortcutId("work"), profileShortcutId("home"))
        val order = "profile_work,profile_home,search,albums,artists,library,profiles,rescue"
        val active = resolveActiveShortcutIds(order, order, valid)

        assertEquals(MAX_ACTIVE_SHORTCUTS, active.size)
        // The first non-rescue ids in the stored order survive, whatever their kind.
        assertEquals(listOf("profile_work", "profile_home", SHORTCUT_SEARCH_ID, SHORTCUT_RESCUE_ID), active)
    }

    // Where each shortcut goes

    @Test
    fun `rescue opens RescueActivity and every other shortcut opens MainActivity`() {
        // Pointing rescue at MainActivity would send the user into the crash it exists for.
        assertEquals(RescueActivity::class.java, shortcutTargetClass(SHORTCUT_RESCUE_ID))
        ALL_SHORTCUT_IDS.filter { it != SHORTCUT_RESCUE_ID }.forEach {
            assertEquals(MainActivity::class.java, shortcutTargetClass(it))
        }
    }
}
