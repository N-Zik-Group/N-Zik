package app.n_zik.android.feature.settings.components.appearance.preview.format

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.hideMediaKey
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.theme.options.HomeItemSize
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog

class LibraryPresentationFormatTest {
    private val empty = emptyMap<String, Any>()
    private val layouts = mapOf(
        Preference.HOME_SONGS_DISPLAY.key to LibraryDisplay.GRID.name,
        Preference.HOME_SONGS_ITEM_SIZE.key to HomeItemSize.BIG.name,
        Preference.HOME_ARTIST_DISPLAY.key to LibraryDisplay.COMPACT.name,
        Preference.HOME_ALBUM_DISPLAY.key to LibraryDisplay.DETAILED.name,
        Preference.HOME_LIBRARY_DISPLAY.key to LibraryDisplay.STANDARD.name,
    )

    @Test
    fun onlyV3CarriesIndependentLibraryPresentationAndVisibilityRemainsPrivate() {
        val plain = layouts + mapOf(
            hideMediaKey to true,
            "all_ts_display" to false,
            Preference.QUEUE_DISPLAY.key to DisplayPreset.GRID_LARGE.name,
        )
        val document = encodeThemeAppearance(plain, empty, schemaVersion = ThemeAppearanceV3)
        assertFalse(hideMediaKey in document)
        val restored = parseThemeAppearance(document).getValue(ThemeCategory.NAVIGATION).plain
        for ((key, value) in plain - hideMediaKey) assertEquals(key, value, restored[key])
        assertFalse(hideMediaKey in restored)
        assertFalse("all_ts_item_size" in restored)
        for (version in 1..ThemeAppearanceV2) {
            assertThrows(IllegalArgumentException::class.java) {
                encodeThemeAppearance(layouts, empty, schemaVersion = version)
            }
            val legacy = encodeThemeAppearance(empty, empty, schemaVersion = version)
            val imported = parseThemeAppearance(legacy).getValue(ThemeCategory.NAVIGATION).plain
            assertTrue(Preference.libraryPresentationKeys.none(imported::containsKey))
            assertFalse("all_ts_display" in imported)
            assertFalse("all_ts_item_size" in imported)
        }
    }

    @Test
    fun displayVisibilityFallsBackToSizeOnlyWhenUnspecified() {
        for (explicit in listOf(null, true, false)) {
            val preferences = buildMap {
                for (prefix in listOf("all_ts_", "all_lib_", "all_art_", "all_alb_")) {
                    put(prefix + "item_size", explicit == false)
                    if (explicit != null) put(prefix + "display", explicit)
                }
            }
            val document = encodeThemeAppearance(preferences, empty, schemaVersion = ThemeAppearanceV3)
            val restored = parseThemeAppearance(document).getValue(ThemeCategory.NAVIGATION).plain
            for (key in preferences.keys.filter { it.endsWith("item_size") }) {
                assertFalse(key in restored)
                assertEquals(explicit ?: false, restored[key.removeSuffix("item_size") + "display"])
            }
        }
    }

    @Test
    fun allSixLayoutsRoundTripIndependentlyForSearchAndQueue() {
        val options = DisplayPreset.entries
        assertEquals(6, options.map { it.label }.distinct().size)
        assertEquals(6, options.map { it.icon }.distinct().size)
        for (preset in options) {
            assertEquals(preset, DisplayPreset.from(preset.layout, preset.gridSize ?: HomeItemSize.BIG))
            val plain = Preference.SEARCH_DISPLAYS.mapIndexed { index, key ->
                key.key to options[(index + preset.ordinal) % options.size].name
            }.toMap() + (Preference.QUEUE_DISPLAY.key to preset.name)
            val document = encodeThemeAppearance(plain, empty, schemaVersion = ThemeAppearanceV3)
            val restored = parseThemeAppearance(document).getValue(ThemeCategory.NAVIGATION).plain
            for ((key, value) in plain) assertEquals(key, value, restored[key])
        }
    }

    @Test
    fun legacySearchBitsOnlyApplyToPreviouslyConfigurableTabs() {
        assertEquals(7, Preference.SEARCH_DISPLAYS.size)
        for ((tab, key) in Preference.SEARCH_DISPLAYS.withIndex()) {
            assertEquals(key.default, Preference.searchDisplayDefault(tab, ""))
            assertEquals(DisplayPreset.LIST_STANDARD, Preference.searchDisplayDefault(tab, "0000000"))
            assertEquals(tab in setOf(1, 4, 5, 6), Preference.searchDisplayDefault(tab, "1111111").layout.isGrid)
        }
    }

    @Test
    fun editorVisibilityAndSavedOrderOfTheNewSongActionsRequireV3() {
        val songs = HomeSongsToolbarSettingsDialog.portableLists().getValue("all")
        for (action in listOf("display", "item_size")) {
            assertTrue(hasV3ToolbarSettings(mapOf("all_ts_$action" to false)))
            assertTrue(hasV3ToolbarSettings(mapOf(songs.orderKey to "[\"$action\"]")))
        }
    }
}
