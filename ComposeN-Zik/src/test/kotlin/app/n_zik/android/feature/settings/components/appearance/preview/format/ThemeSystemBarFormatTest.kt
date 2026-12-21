package app.n_zik.android.feature.settings.components.appearance.preview.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.glassSettingsFromPreferences
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.submissionMinimumVersionCode

class ThemeSystemBarFormatTest {
    @Test
    fun `only local debug authoring accepts V3 ahead of release without lowering the archive minimum`() {
        val appearance = encodeThemeAppearance(
            mapOf(backgroundProgressKey to BackgroundProgress.MiniPlayerLine.name), emptyMap<String, Any>(),
            schemaVersion = ThemeAppearanceV3,
        )
        val minimum = themeSchemaMinimumVersionCode(ThemeAppearanceV3)
        assertEquals(101, minimum)
        for (local in listOf(true, false)) for (debug in listOf(true, false)) {
            val capability = themeSubmissionCapability(100, local, debug)
            val allowed = submissionMinimumVersionCode("101", capability, null, minimum)
            assertEquals(local && debug, allowed == minimum)
            if (local && debug) assertEquals(appearance, localThemeAppearanceForVersion(appearance, capability))
        }
        assertEquals(101, themeSubmissionCapability(101, false, false))
    }

    @Test
    fun `V3 stores the top banner and dormant status style independently`() {
        for (mode in GlassAreaMode.entries) {
            val glass = mapOf(
                GlassArea.TopBar.preferenceKey to mode.name,
                GlassArea.SystemStatusBar.preferenceKey to GlassAreaMode.ContourOnly.name,
            )
            val encoded = encodeThemeAppearance(emptyMap<String, Any>(), glass, schemaVersion = ThemeAppearanceV3)
            assertTrue("top-bar" in encoded)
            val values = parseThemeAppearance(encoded).getValue(ThemeCategory.GLASS).glass
            val preview = glassSettingsFromPreferences(values, GlassQuality.Balanced)
            assertEquals(mode, preview.mode(GlassArea.TopBar))
            assertEquals(GlassAreaMode.ContourOnly, preview.mode(GlassArea.SystemStatusBar))
        }
    }

    @Test
    fun `V3 preserves independent system bars and the mini player line`() {
        val plain = mapOf(backgroundProgressKey to BackgroundProgress.MiniPlayerLine.name)
        assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, plain))
        for (status in GlassAreaMode.entries) for (navigation in GlassAreaMode.entries) {
            val glass = mapOf(
                GlassArea.SystemStatusBar.preferenceKey to status.name,
                GlassArea.SystemNavigationBar.preferenceKey to navigation.name,
            )
            val active = status != GlassAreaMode.Disabled || navigation != GlassAreaMode.Disabled
            assertEquals(if (active) ThemeAppearanceV3 else ThemeAppearanceV2, themeAppearanceSchemaFor(100, glass = glass))
            val encoded = encodeThemeAppearance(plain, glass, schemaVersion = ThemeAppearanceV3)
            assertTrue("mini-player-line" in encoded)
            assertTrue("system-status-bar" in encoded && "system-navigation-bar" in encoded)
            val decoded = parseThemeAppearance(encoded)
            val values = decoded.getValue(ThemeCategory.GLASS).glass
            val preview = glassSettingsFromPreferences(values, GlassQuality.Balanced)
            assertEquals(status, preview.mode(GlassArea.SystemStatusBar))
            assertEquals(navigation, preview.mode(GlassArea.SystemNavigationBar))
            assertEquals(plain[backgroundProgressKey], decoded.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[backgroundProgressKey])
        }
    }

    @Test
    fun `legacy themes keep both system bars disabled`() {
        val empty = emptyMap<String, Any>()
        for (schema in 1..2) {
            val encoded = encodeThemeAppearance(empty, empty, schemaVersion = schema)
            assertFalse("system-status-bar" in encoded || "system-navigation-bar" in encoded)
            val values = parseThemeAppearance(encoded).getValue(ThemeCategory.GLASS).glass
            val settings = glassSettingsFromPreferences(values, GlassQuality.Balanced)
            assertEquals(GlassAreaMode.Disabled, settings.mode(GlassArea.SystemStatusBar))
            assertEquals(GlassAreaMode.Disabled, settings.mode(GlassArea.SystemNavigationBar))
        }
    }
}
