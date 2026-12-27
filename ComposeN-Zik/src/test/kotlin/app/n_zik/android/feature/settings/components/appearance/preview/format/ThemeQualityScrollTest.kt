package app.n_zik.android.feature.settings.components.appearance.preview.format

import app.n_zik.android.app.navigation.header.ChromeCollapseChoices
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewPreferences
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreGroup
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeQualityScrollTest {
    private val flags = listOf(miniPlayerQualityKey, playerMenuQualityKey, playerTimelineQualityKey)
    private val empty = emptyMap<String, Any>()

    @Test fun v3RoundTripsIndependentFlagsAndAllDistances() {
        for (dp in ChromeCollapseChoices) {
            val values = mapOf(chromeCollapseDistanceKey to dp, miniPlayerQualityKey to false,
                playerMenuQualityKey to true, playerTimelineQualityKey to false)
            val doc = encodeThemeAppearance(values, empty, schemaVersion = ThemeAppearanceV3)
            val groups = parseThemeAppearance(doc).toStoreGroups()
            assertEquals(dp, groups.getValue(StoreGroup.Navigation).plain[chromeCollapseDistanceKey])
            for (key in flags) assertEquals(values[key], groups.getValue(StoreGroup.PlayerAndQueue).plain[key])
            for (glass in listOf(false, true)) {
                val preview = themePreviewPreferences(doc, glass).plain
                assertEquals(values, preview.filterKeys { it in values })
            }
        }
    }

    @Test fun stockAndOlderPreviewsUseDefaultsWithoutOverwritingLegacySettings() {
        val stock = encodeThemeAppearance(empty, empty, schemaVersion = ThemeAppearanceV3)
        val all = parseThemeAppearance(stock)
        assertEquals(1, all.getValue(ThemeCategory.NAVIGATION).plain[chromeCollapseDistanceKey])
        for (key in flags) assertEquals(true, all.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[key])
        for (schema in 1..2) {
            val doc = encodeThemeAppearance(empty, empty, schemaVersion = schema)
            assertTrue(parseThemeAppearance(doc).values.none { it.plain.keys.any(qualityAndScrollKeys::contains) })
            val preview = themePreviewPreferences(doc, false).plain
            assertEquals(1, preview[chromeCollapseDistanceKey])
            for (key in flags) assertEquals(true, preview[key])
            for (key in qualityAndScrollKeys) {
                val values = mapOf(key to if (key == chromeCollapseDistanceKey) 0 else false)
                assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, values))
                assertThrows(IllegalArgumentException::class.java) {
                    encodeThemeAppearance(values, empty, schemaVersion = schema)
                }
            }
        }
        val invalid = stock.replace("\"collapseDistanceDp\":1", "\"collapseDistanceDp\":999")
        assertTrue(invalid != stock)
        assertThrows(IllegalArgumentException::class.java) { parseThemeAppearance(invalid) }
    }
}
