package app.n_zik.android.components.glass.policy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlassAreaModesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences get() = context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE)

    @Before fun clear() { preferences.edit().clear().commit() }

    @Test fun `each legacy area retains enabled and disabled appearance without rewriting preferences`() {
        // These areas were introduced with typed modes, not legacy booleans.
        GlassArea.entries.filterNot {
            it == GlassArea.SettingsCards || it == GlassArea.Images ||
                it == GlassArea.MoodCards || it == GlassArea.Switches ||
                it == GlassArea.LoadingIndicators || it == GlassArea.PullToRefresh ||
                it == GlassArea.TopBar || it == GlassArea.SystemStatusBar || it == GlassArea.SystemNavigationBar
        }.forEach { area ->
            preferences.edit().clear().putBoolean(area.legacyKey, false).commit()
            assertEquals(area.name, GlassAreaMode.Disabled, GlassStore(context).read().mode(area))
            preferences.edit().putBoolean(area.legacyKey, true).commit()
            assertEquals(area.name, GlassAreaMode.GlassAndContour, GlassStore(context).read().mode(area))
            assertFalse(preferences.contains(area.preferenceKey))
        }
    }

    @Test fun `all four legacy card combinations migrate to one independent mode`() {
        listOf(
            Triple(false, false, GlassAreaMode.Disabled),
            Triple(false, true, GlassAreaMode.ContourOnly),
            Triple(true, false, GlassAreaMode.GlassOnly),
            Triple(true, true, GlassAreaMode.GlassAndContour),
        ).forEach { (material, contour, expected) ->
            preferences.edit().clear().putBoolean(glassSettingsCardsKey, material)
                .putBoolean(glassSettingsCardRimsKey, contour).commit()
            assertEquals(expected, GlassStore(context).read().mode(GlassArea.SettingsCards))
        }
    }

    @Test fun `typed modes persist independently and explicit button mode overrides legacy dialog coupling`() {
        val store = GlassStore(context)
        store.setBoolean(glassDialogsKey, false)
        assertEquals(GlassAreaMode.Disabled, store.read().mode(GlassArea.DialogButtons))
        store.setAreaMode(GlassArea.DialogButtons, GlassAreaMode.GlassOnly)
        assertEquals(GlassAreaMode.GlassOnly, GlassStore(context).read().mode(GlassArea.DialogButtons))
        GlassArea.entries.filterNot { it == GlassArea.Images }.forEach { area ->
            GlassAreaMode.entries.forEach { mode ->
                store.setAreaMode(area, mode)
                assertEquals(mode.name, preferences.getString(area.preferenceKey, null))
                assertEquals(mode, GlassStore(context).read().mode(area))
            }
        }
        store.setAreaMode(GlassArea.Nav, GlassAreaMode.ContourOnly)
        store.setAreaMode(GlassArea.SearchBars, GlassAreaMode.GlassOnly)
        assertEquals(GlassAreaMode.ContourOnly, store.read().mode(GlassArea.Nav))
        assertEquals(GlassAreaMode.GlassOnly, store.read().mode(GlassArea.SearchBars))
    }

    @Test fun `glass without contour keeps full optical settings while master and rim remain authoritative`() {
        val original = GlassSettings(enabled = true, rim = .8f, blur = 12f, depth = .7f,
            amount = .9f, dispersion = true, depthEffect = true,
            areaModes = mapOf(GlassArea.Nav to GlassAreaMode.GlassOnly))
        val scoped = original.forArea(GlassArea.Nav)
        assertTrue(original.usesGlassMaterial(GlassArea.Nav))
        assertFalse(original.usesGlassContour(GlassArea.Nav))
        assertEquals(original.copy(rim = 0f), scoped)
        assertEquals(GlassRenderer.Refraction, selectGlassRenderer(scoped, 33, false))
        val contour = original.copy(areaModes = mapOf(GlassArea.Nav to GlassAreaMode.ContourOnly))
        assertFalse(contour.usesGlassMaterial(GlassArea.Nav))
        assertTrue(contour.usesGlassContour(GlassArea.Nav))
        assertFalse(contour.copy(rim = 0f).usesGlassContour(GlassArea.Nav))
        assertFalse(original.copy(enabled = false).usesGlassMaterial(GlassArea.Nav))
        assertFalse(contour.copy(enabled = false).usesGlassContour(GlassArea.Nav))
    }

    @Test fun `player Glass zone pairs keep independent modes and the shared fallback`() {
        val playerScopes = GlassScope.entries.filter { it.name.startsWith("Player") ||
            it == GlassScope.Lyrics || it == GlassScope.Visualizer || it == GlassScope.Queue }
        val zones = playerScopes.flatMap { scope -> scope.areas.map { GlassContextArea(scope, it) } }
        for ((index, first) in zones.withIndex()) for (second in zones.drop(index + 1)) {
            for (firstMode in GlassAreaMode.entries) for (secondMode in GlassAreaMode.entries) {
                for (shared in GlassAreaMode.entries) for (masterEnabled in listOf(false, true)) {
                    val settings = GlassSettings(enabled = masterEnabled, rim = .55f,
                        areaModes = mapOf(first.area to shared, second.area to shared),
                        contextModes = mapOf(first to firstMode, second to secondMode))
                    val label = "$first=$firstMode/$second=$secondMode/shared=$shared/enabled=$masterEnabled"
                    for ((zone, expected) in listOf(first to firstMode, second to secondMode)) {
                        val scoped = settings.inScope(zone.scope)
                        assertEquals(label, expected, scoped.mode(zone.area))
                        assertEquals(label, masterEnabled && expected.hasMaterial, scoped.usesGlassMaterial(zone.area))
                        assertEquals(label, masterEnabled && expected.hasContour, scoped.usesGlassContour(zone.area))
                        assertEquals(label, shared, settings.mode(zone.area))
                    }
                }
            }
        }
        assertEquals(11, zones.size)
    }

    @Test fun `images normalize unsupported material modes and invalid saved values retain legacy fallback`() {
        val store = GlassStore(context)
        assertEquals(GlassAreaMode.ContourOnly, store.read().mode(GlassArea.Images))
        store.setAreaMode(GlassArea.Images, GlassAreaMode.GlassAndContour)
        assertEquals(GlassAreaMode.ContourOnly, GlassStore(context).read().mode(GlassArea.Images))
        store.setAreaMode(GlassArea.Images, GlassAreaMode.Disabled)
        assertEquals(GlassAreaMode.Disabled, GlassStore(context).read().mode(GlassArea.Images))
        preferences.edit().putString(GlassArea.Nav.preferenceKey, "future-mode").putBoolean(glassNavKey, false).commit()
        assertEquals(GlassAreaMode.Disabled, GlassStore(context).read().mode(GlassArea.Nav))
        store.reset()
        assertEquals(emptyMap<GlassArea, GlassAreaMode>(), store.read().areaModes)
        assertEquals(GlassAreaMode.GlassAndContour, store.read().mode(GlassArea.Nav))
    }
}
