package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.animatedGradientKey
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.showButtonPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showMiniPlayerSmartShuffleKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.readPlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.actions.resolvePlayerActionBarOrder
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.design.theme.options.CarouselSize
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.data.settings.carouselKey
import app.n_zik.android.data.settings.carouselSizeKey
import app.n_zik.android.data.settings.expandedplayerKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.thumbnailSpacingKey
import app.n_zik.android.data.settings.thumbnailSpacingLKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.homeLibraryPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.thumbnailSizeLDpKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.showButtonPlayerLyricsKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.components.settings.appearance.preview.archive.bundledDefaultTheme
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3MinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.detailCapability
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.selectThemeAppearanceCategories
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSettingNames

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ThemeStoreApplicationTest {
    private val exported = encodeThemeAppearance(emptyMap<String, String>(), emptyMap<String, String>())
    private val appearance = StoreAppearance(exported, exported.length, parseThemeAppearance(exported).toStoreGroups())

    @Test
    fun m3eShapesAndModernCarouselSettingsSurviveThemeApplication() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = context.getSharedPreferences("m3e-carousel", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "m3e-carousel")
        for (animation in listOf(AnimatedGradient.M3EMorphingTheme, AnimatedGradient.M3EMorphingCover)) {
            val settings = mapOf(
                animatedGradientKey to animation.name,
                playerBackgroundColorsKey to PlayerBackgroundColors.AnimatedGradient.name,
                playerTypeKey to PlayerType.Modern.name,
                expandedplayerKey to true,
                carouselKey to true,
                carouselSizeKey to CarouselSize.Biggest.name,
                thumbnailSpacingKey to -15f,
                thumbnailSpacingLKey to 10f,
            )
            val document = encodeThemeAppearance(settings, emptyMap<String, Any>(), schemaVersion = 2)
            val groups = parseThemeAppearance(document).toStoreGroups()
            val saved = StoreAppearance(document, document.length, groups)
            val selected = setOf(StoreGroup.PlayerAndQueue, StoreGroup.Animations)
            requireNotNull(saved.selectedSettings(StoreCompatibility(99), 100, selected)).applyTo(target, glass)
            for ((key, value) in settings) assertEquals(key, value, target.all[key])
        }
    }

    @Test
    fun groupProjectionMovesIndividualSettingsOutOfTheirWireCategories() {
        assertEquals(StoreGroup.entries.toSet(), appearance.groups.keys)
        assertEquals(StoreGroup.Font, ownerOf(fontTypeKey))
        assertEquals(StoreGroup.Navigation, ownerOf(navigationBarPositionKey))
        assertEquals(StoreGroup.PageLayout, ownerOf(hideStatusBarKey))
        assertEquals(StoreGroup.Lyrics, ownerOf(showlyricsthumbnailKey))
        assertEquals(StoreGroup.Lyrics, ownerOf(showButtonPlayerLyricsKey))
        assertEquals(StoreGroup.Animations, ownerOf(animatedGradientKey))

        val baseNavigation = parseThemeAppearance("""{"schemaVersion":1,"categories":{"navigation":{"position":"bottom-floating","labels":"icon-only"}}}""")
        assertEquals(setOf(StoreGroup.Navigation), baseNavigation.toStoreGroups().keys)
    }

    @Test
    fun customizeCanLabelEveryPortableSettingIncludingGlass() {
        val v1 = appearance.groups.values.flatMap { it.plain.keys + it.glass.keys }
        val v2 = parseThemeAppearance(defaultThemeAppearanceDocument()).values.flatMap { it.plain.keys + it.glass.keys }
        // Search presets are optional so old documents can retain their tab layout mask.
        val searchDisplays = Preference.SEARCH_DISPLAYS.associate { it.key to it.default.name }
        val v3Document = encodeThemeAppearance(
            searchDisplays + mapOf(
                actionspacedevenlyKey to true,
                playerActionBarWidthKey to PlayerActionBarWidth.Big.name,
                playerActionBarFollowsTimelineKey to true,
                autoHideLyricsButtonsKey to false,
                autoHideVideoButtonsKey to true,
                videoSubtitleSizeKey to 24,
                videoSubtitleBackgroundKey to false,
            ),
            emptyMap<String, Any>(),
            schemaVersion = ThemeAppearanceV3,
        )
        val v3 = parseThemeAppearance(v3Document).values.flatMap { it.plain.keys + it.glass.keys }
        assertEquals(searchDisplays.keys, v3.intersect(searchDisplays.keys))
        val keys = (v1 + v2 + v3 + setOf(
            m3eAlwaysShowShapesKey, "playerActionBarTopSlots", "playerActionBarBottomAudioVideo",
            lyricsCoverDimmingEnabledKey, lyricsCoverDimmingOpacityKey, visualizerCoverDimmingOpacityKey,
            showButtonPlayerSmartShuffleKey, showMiniPlayerSmartShuffleKey,
        )).toSet()
        // Default documents omit some optional controls. Customized imports still need labels.
        assertEquals(keys, themeSettingNames.keys.filterNot {
            it.startsWith("customToolbar.") || it == "burger_menu_toggle_search" || it == "burger_menu_toggle_notifications"
        }.toSet())
        assertEquals(true, themeSettingNames.containsKey("customToolbar.albumOnline.visible.search"))
        assertEquals(true, themeSettingNames.containsKey("burger_menu_toggle_search"))
        assertEquals("enabled", themeSettingNames[glassEnabledKey])
        assertEquals("lyrics", themeSettingNames[showButtonPlayerLyricsKey])
    }

    @Test
    fun onlyAnExplicitCompatibleMinimumAllowsApplication() {
        val selected = setOf(StoreGroup.Colors)
        assertNull(appearance.selectedSettings(StoreCompatibility(null), 100, selected))
        assertNull(appearance.selectedSettings(StoreCompatibility(101), 100, selected))
        assertNull(appearance.selectedSettings(StoreCompatibility(100), 100, emptySet()))
        assertNotNull(appearance.selectedSettings(StoreCompatibility(100), 100, selected))
        assertNotNull(appearance.selectedSettings(StoreCompatibility(99), 100, selected))
        assertNull(appearance.selectedSettings(StoreCompatibility(1), 96, selected))
        assertNotNull(appearance.selectedSettings(StoreCompatibility(1), 97, selected))
    }

    @Test
    fun aNavigationThemePreservesUnspecifiedPlayerActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("partial-navigation-theme", Context.MODE_PRIVATE)
        val topSlots = """["lyrics","none","menu"]"""
        prefs.edit().putString(playerActionBarTopSlotsKey, topSlots)
            .putBoolean(playerActionBarBottomAudioVideoKey, true).apply()
        val base = requireNotNull(bundledDefaultTheme(context, versionCode = 100).theme)
        val tabOrder = """["songs"]"""
        val document = selectThemeAppearanceCategories(
            encodeThemeAppearance(mapOf(homeTabsOrderKey to tabOrder), emptyMap<String, Any>(), schemaVersion = 2),
            setOf(ThemeCategory.NAVIGATION),
        )
        val partial = StoreAppearance(document, document.length, parseThemeAppearance(document).toStoreGroups())

        requireNotNull(partial.selectedSettings(base.copy(themeId = "creator-theme"), 100, setOf(StoreGroup.Navigation)))
            .applyTo(prefs, GlassProfilePreferences.preferences(context, "partial-navigation-theme"))

        assertEquals(topSlots, prefs.getString(playerActionBarTopSlotsKey, null))
        assertEquals(true, prefs.all[playerActionBarBottomAudioVideoKey])
        assertEquals(tabOrder, prefs.getString(homeTabsOrderKey, null))
    }

    @Test
    fun explicitV2PlayerActionBarSettingsReplaceModernOverridesAndUndoRestoresThem() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("legacy-player-actions", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "legacy-player-actions")
        prefs.edit().putString(playerActionBarTopSlotsKey, """["collapsePlayer","lyrics","menu"]""")
            .putBoolean(playerActionBarBottomAudioVideoKey, true)
            .putString(playerActionBarButtonOrderKey, """["audioVideo","shuffle"]""")
            .putString(homeTabsOrderKey, """["albums"]""").apply()
        val before = prefs.all
        val base = requireNotNull(bundledDefaultTheme(context, versionCode = 100).theme)
        val document = encodeThemeAppearance(
            mapOf(showTopActionsBarKey to false, playerActionBarButtonOrderKey to """["lyrics","download"]"""),
            emptyMap<String, Any>(), schemaVersion = 2,
        )
        val legacy = StoreAppearance(document, document.length, parseThemeAppearance(document).toStoreGroups())
        val settings = requireNotNull(legacy.selectedSettings(base.copy(themeId = "legacy-actions"), 101, setOf(StoreGroup.PlayerAndQueue)))

        val undo = settings.applyTo(prefs, glass)

        assertFalse(prefs.contains(playerActionBarTopSlotsKey))
        assertFalse(prefs.contains(playerActionBarBottomAudioVideoKey))
        assertEquals(listOf("none", "none", "none"), readPlayerActionBarTopSlots(prefs))
        assertEquals(listOf("lyrics", "download"), resolvePlayerActionBarOrder(prefs.getString(playerActionBarButtonOrderKey, "").orEmpty()).take(2))
        assertEquals(before[homeTabsOrderKey], prefs.all[homeTabsOrderKey])
        undo()
        assertEquals(before, prefs.all)
    }

    @Test
    fun `only a matching local Debug archive can use V3 before release`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stock = bundledDefaultTheme(context, versionCode = 101)
        val theme = requireNotNull(stock.theme).copy(themeId = "local-example")
        val saved = stock.copy(theme = theme, imported = true)
        val version = theme.detailCapability(100, debug = true, local = saved)
        assertEquals(101, version)
        assertEquals(StoreSupport.Supported, theme.supportAt(version))
        val catalog = ThemeStoreCatalog(context.cacheDir, appVersionCode = 100) { _, _ -> error("Offline") }
        val loaded = catalog.appearance(theme, saved)
        val colors = setOf(StoreGroup.Colors)
        val selected = requireNotNull(loaded.selectedSettings(theme, version, colors))
        val target = context.getSharedPreferences("debug-local", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "debug-local")
        val undo = selected.applyTo(target, glass)
        assertEquals(selected.plain.getValue(colorPaletteModeKey), target.all[colorPaletteModeKey])
        undo()

        assertNull(loaded.selectedSettings(theme, theme.detailCapability(100, false, saved), colors))
        assertNull(loaded.selectedSettings(theme, theme.detailCapability(100, true, null), colors))
        assertEquals(100, theme.detailCapability(100, true, saved.copy(imported = false)))
        assertEquals(100, requireNotNull(stock.theme).detailCapability(100, true, stock.copy(imported = true)))
        val future = theme.copy(compatibility = StoreCompatibility(102))
        assertNull(loaded.selectedSettings(future, future.detailCapability(100, true, saved.copy(theme = future)), colors))
        assertTrue(runCatching { catalog.appearance(theme, saved.copy(document = saved.document + " ")) }.isFailure)
    }

    @Test
    fun bundledStockUsesTheEnvelopeSupportedByItsVersion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val stockV2 = requireNotNull(bundledDefaultTheme(context, versionCode = 100).theme)
        val stock = requireNotNull(bundledDefaultTheme(context, versionCode = 101).theme)
        assertEquals(ThemeAppearanceV2, stockV2.schemaVersion)
        assertEquals(ThemeAppearanceV2MinimumVersionCode, stockV2.compatibility.minVersionCode)
        assertEquals(StoreSupport.Supported, stockV2.supportAt(100))
        assertEquals(2, stock.revision)
        assertEquals(ThemeAppearanceV3, stock.schemaVersion)
        assertEquals(ThemeAppearanceV3MinimumVersionCode, stock.compatibility.minVersionCode)
        assertEquals(StoreSupport.RequiresUpdate, stock.compatibility.supportAt(100))
        assertEquals(StoreSupport.Supported, stock.compatibility.supportAt(101))
        assertEquals(StoreSupport.RequiresUpdate, stock.supportAt(100))
    }

    @Test
    fun versionGateChecksTheDocumentEvenWhenAnImportedV2ThemeDeclaredAnEarlierVersion() {
        val document = """{"schemaVersion":2,"categories":{"colors":{"palette":"dynamic","mode":"pure-black"}}}"""
        val imported = StoreAppearance(document, document.length, parseThemeAppearance(document).toStoreGroups())
        val groups = setOf(StoreGroup.Colors)
        val compatibility = StoreCompatibility(99)

        assertEquals(101, imported.minimumVersionCode)
        assertNull(imported.selectedSettings(compatibility, 100, groups))
        assertNotNull(imported.selectedSettings(compatibility, 101, groups))
    }

    @Test
    fun bundledStockClearsSavedM3eShapeOverrideWithItsAnimationSettings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = context.getSharedPreferences("stock-m3e", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-m3e")
        val saved = bundledDefaultTheme(context, versionCode = 100)
        val theme = requireNotNull(saved.theme)
        val document = saved.document
        val stock = StoreAppearance(document, document.length, parseThemeAppearance(document).toStoreGroups())
        target.edit().putBoolean(m3eAlwaysShowShapesKey, true).apply()

        val future = bundledDefaultTheme(context, versionCode = 101)
        val futureStock = StoreAppearance(future.document, future.document.length, parseThemeAppearance(future.document).toStoreGroups())
        assertNull(futureStock.selectedSettings(requireNotNull(future.theme), 100, setOf(StoreGroup.Colors), bundled = true))
        requireNotNull(stock.selectedSettings(theme, 100, setOf(StoreGroup.Colors), bundled = true)).applyTo(target, glass)
        assertEquals(true, target.all[m3eAlwaysShowShapesKey])
        val undo = requireNotNull(stock.selectedSettings(theme, 100, setOf(StoreGroup.Animations), bundled = true)).applyTo(target, glass)
        assertFalse(target.contains(m3eAlwaysShowShapesKey))
        undo()
        assertEquals(true, target.all[m3eAlwaysShowShapesKey])
    }

    @Test
    fun stockNavigationResetsOptionalBurgerShortcutsAndUndoRestoresThem() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = context.getSharedPreferences("stock-navigation", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-navigation")
        val appSettings = context.getSharedPreferences("stock-app-settings", Context.MODE_PRIVATE)
        val keys = DataStoreUtils.OPTIONAL_BURGER_MENU_SHORTCUTS.map(DataStoreUtils::burgerMenuToggleKey)
        appSettings.edit().apply { keys.forEach { putBoolean(it, true) } }.apply()
        val saved = bundledDefaultTheme(context, versionCode = 101)
        val stock = StoreAppearance(saved.document, saved.document.length, parseThemeAppearance(saved.document).toStoreGroups())

        val settings = requireNotNull(stock.selectedSettings(requireNotNull(saved.theme), 101, setOf(StoreGroup.Navigation), bundled = true))
        val undo = settings.applyTo(target, glass, appSettings)
        keys.forEach { assertFalse(appSettings.contains(it)) }
        undo()
        keys.forEach { assertEquals(true, appSettings.all[it]) }
    }

    @Test
    fun stockNavigationResetsLocalDeviceSortVisibilityAndUndoRestoresIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = context.getSharedPreferences("stock-device-sort", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "stock-device-sort")
        val keys = listOf("lib_pl_sort_OnDevice_visible", "lib_pin_sort_OnDevice_visible")
        val portableVisibility = "lib_pl_sort_Name_visible"
        target.edit().apply {
            keys.forEach { putBoolean(it, false) }
            putBoolean(portableVisibility, false)
            putString(homeLibraryPlaylistSortMenuOrderKey, """["OnDevice","DateAdded"]""")
        }.apply()
        val before = target.all
        val saved = bundledDefaultTheme(context, versionCode = 101)
        val stock = StoreAppearance(saved.document, saved.document.length, parseThemeAppearance(saved.document).toStoreGroups())
        val theme = requireNotNull(saved.theme)
        val selection = setOf(StoreGroup.Navigation)
        val portable = requireNotNull(stock.selectedSettings(theme.copy(themeId = "portable-theme"), 101, selection))
        val settings = requireNotNull(stock.selectedSettings(theme, 101, selection, bundled = true))
        val undo = settings.applyTo(target, glass)

        keys.forEach { assertFalse(target.contains(it)) }
        assertEquals(portable.plain[portableVisibility], target.all[portableVisibility])
        assertEquals(portable.plain[homeLibraryPlaylistSortMenuOrderKey], target.all[homeLibraryPlaylistSortMenuOrderKey])
        undo()
        assertEquals(before, target.all)
    }

    @Test
    fun selectiveApplyAndUndoOnlyTouchSelectedKeysInTheTargetProfile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val target = context.getSharedPreferences("preferences_work", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "work")
        val otherGlass = GlassProfilePreferences.preferences(context, "travel")
        val area = GlassArea.Nav.preferenceKey
        target.edit().putString(colorPaletteModeKey, "Light").putString(fontTypeKey, "Existing font")
            .putString("account", "Existing account").putInt("audioQuality", 3).putString("libraryData", "existing").apply()
        otherGlass.edit().putString(area, "Other profile").apply()
        val beforePlain = target.all
        val beforeGlass = glass.all
        val selected = requireNotNull(appearance.selectedSettings(StoreCompatibility(100), 100, setOf(StoreGroup.Colors, StoreGroup.Glass)))

        val undo = selected.applyTo(target, glass)

        assertEquals(beforePlain + selected.plain, target.all)
        assertEquals(beforeGlass + selected.glass, glass.all)
        assertEquals("Other profile", otherGlass.getString(area, null))

        target.edit().putString(colorPaletteModeKey, "Edited afterwards").apply()
        undo()

        assertEquals(beforePlain + (colorPaletteModeKey to "Edited afterwards"), target.all)
        assertFalse(target.contains(glassEnabledKey))
        assertEquals(beforeGlass, glass.all)
    }


    @Test
    fun customizeRoutesAndUndoesAppMenuSettingsSeparatelyFromProfile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = context.getSharedPreferences("theme-test-profile", Context.MODE_PRIVATE)
        val appSettings = DataStoreUtils.prefs(context)
        val glass = GlassProfilePreferences.preferences(context, "work")
        val menuKey = DataStoreUtils.burgerMenuToggleKey("history")
        appSettings.edit().putBoolean(menuKey, true).putString("unrelated", "keep").apply()
        val values = mapOf(menuKey to false, homeTabsOrderKey to """["songs"]""")
        val settings = parseThemeAppearance(encodeThemeAppearance(values, emptyMap<String, Any>()))
            .toStoreGroups().getValue(StoreGroup.Navigation)

        val undo = settings.applyTo(profile, glass, appSettings)
        assertFalse(appSettings.getBoolean(menuKey, true))
        assertFalse(profile.contains(menuKey))
        assertEquals("keep", appSettings.getString("unrelated", null))
        assertEquals(values[homeTabsOrderKey], profile.getString(homeTabsOrderKey, null))

        undo()
        assertEquals(true, appSettings.getBoolean(menuKey, false))
        assertFalse(profile.contains(homeTabsOrderKey))
    }


    @Test
    fun importedLandscapeInheritanceClearsAnOverrideAndUndoRestoresIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = context.getSharedPreferences("theme-landscape-profile", Context.MODE_PRIVATE)
        val glass = GlassProfilePreferences.preferences(context, "landscape")
        profile.edit().putFloat(thumbnailSizeLDpKey, 61f).apply()
        val settings = parseThemeAppearance(exported).toStoreGroups().getValue(StoreGroup.PlayerAndQueue)

        val undo = settings.applyTo(profile, glass)
        assertFalse(profile.contains(thumbnailSizeLDpKey))
        undo()
        assertEquals(61f, profile.getFloat(thumbnailSizeLDpKey, 0f))
    }

    private fun ownerOf(key: String): StoreGroup = appearance.groups.entries.single { key in it.value.plain }.key
}
