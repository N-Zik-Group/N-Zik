package app.n_zik.android.feature.settings.components.appearance.preview.format

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.app.navigation.dock.DockToolbarPreferences
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.actionExpandedKey
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customThemeDark_Background0Key
import app.n_zik.android.data.settings.floatActionIconOffsetXkey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.holdToSpeedUpKey
import app.n_zik.android.data.settings.holdToSpeedUpRateKey
import app.n_zik.android.data.settings.homeSongsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsHistoryToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsOrderKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsFontSizeKey
import app.n_zik.android.data.settings.lyricsSizeKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerBackdropKey
import app.n_zik.android.data.settings.playerLastModeWasVideoKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerOpeningModeKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.quickPicksSectionOrderKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showMiniPlayerAudioOutputKey
import app.n_zik.android.data.settings.showNextSongsInPlayerKey
import app.n_zik.android.data.settings.statsExpandedKey
import app.n_zik.android.data.settings.statsfornerdsKey
import app.n_zik.android.data.settings.thumbnailSizeDpKey
import app.n_zik.android.data.settings.thumbnailSizeLDpKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.data.settings.videoQualityKey
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.videoSubtitleLanguageKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.videoSubtitlesEnabledKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.glassBlurKey
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassJellyEnabledKey
import app.n_zik.android.design.glass.policy.glassProfileDefaults
import app.n_zik.android.design.glass.policy.glassSettingsFromPreferences
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.home.screen.feed.sections.showHomeHistoryKey
import app.n_zik.android.feature.home.screen.feed.sections.showQuickAccessKey
import app.n_zik.android.feature.player.options.PlayerOpeningMode
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewPlayerActionScenarios
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewPreferences
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreGroup
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.submissionMinimumVersionCode

class ThemePreviewFormatTest {
    @Test
    fun `V3 excludes retired statistics even for saved values while older exports retain them`() {
        val empty = emptyMap<String, Any>()
        val custom = mapOf(statsfornerdsKey to true, statsExpandedKey to false)
        for (preferences in listOf(empty, custom)) {
            val current = encodeThemeAppearance(preferences, empty, schemaVersion = ThemeAppearanceV3)
            assertFalse("statsfornerds" in current)
            assertFalse("statsExpanded" in current)
            assertTrue(actionExpandedKey in parseThemeAppearance(current).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
            for (schema in 1..ThemeAppearanceV2) {
                val legacy = encodeThemeAppearance(preferences, empty, schemaVersion = schema)
                val values = parseThemeAppearance(legacy).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
                assertEquals(preferences[statsfornerdsKey] ?: false, values[statsfornerdsKey])
                assertEquals(preferences[statsExpandedKey] ?: true, values[statsExpandedKey])
            }
        }
    }

    @Test
    fun `V3 preserves Home activity sections and their custom order`() {
        val plain = mapOf(
            quickPicksSectionOrderKey to """["history","quick_access","tips"]""",
            showQuickAccessKey to false,
            showHomeHistoryKey to true,
        )
        for (entry in plain.entries) {
            assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, mapOf(entry.toPair())))
        }
        val document = encodeThemeAppearance(plain, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV3)
        val nav = parseThemeAppearance(document).toStoreGroups().getValue(StoreGroup.Navigation).plain
        assertEquals(plain, nav.filterKeys { it in plain })
    }

    @Test
    fun `V3 preserves only saved subtitle visuals in export application and both previews`() {
        val empty = emptyMap<String, Any>()
        val stock = encodeThemeAppearance(empty, empty, schemaVersion = ThemeAppearanceV3)
        assertFalse("videoSubtitle" in stock)
        val plain = mapOf(
            videoSubtitleSizeKey to 24, videoSubtitleBackgroundKey to false,
            autoHideVideoButtonsKey to true, autoHideLyricsButtonsKey to false,
            videoSubtitleLanguageKey to "fr", videoSubtitlesEnabledKey to true, videoQualityKey to 1080,
        )
        assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, plain))
        val document = encodeThemeAppearance(plain, empty, schemaVersion = ThemeAppearanceV3)
        val parsed = parseThemeAppearance(document)
        val player = parsed.toStoreGroups().getValue(StoreGroup.PlayerAndQueue).plain
        assertEquals(true, player[autoHideVideoButtonsKey])
        assertEquals(false, player[autoHideLyricsButtonsKey])
        assertEquals(24, player[videoSubtitleSizeKey])
        assertEquals(false, player[videoSubtitleBackgroundKey])
        assertFalse(videoSubtitleLanguageKey in player || videoSubtitlesEnabledKey in player || videoQualityKey in player)
        for (glass in listOf(false, true)) {
            val preview = themePreviewPreferences(document, glass).plain
            assertEquals(24, preview[videoSubtitleSizeKey])
            assertEquals(false, preview[videoSubtitleBackgroundKey])
        }
        assertEquals("int", portablePlainSettingTypes[videoSubtitleSizeKey])
        assertEquals("boolean", portablePlainSettingTypes[videoSubtitleBackgroundKey])
        assertThrows(IllegalArgumentException::class.java) {
            encodeThemeAppearance(plain, empty, schemaVersion = ThemeAppearanceV2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(document.replace("\"videoSubtitleSize\":24", "\"videoSubtitleSize\":25"))
        }
    }

    @Test
    fun `M3E shapes export only saved values and declare the feature version for V2`() {
        val defaults = defaultThemeAppearanceDocument()
        assertFalse("m3eAlwaysShowShapes" in defaults)
        assertEquals(99, themeAppearancePublicationMinimumVersionCode(defaults))
        assertFalse(m3eAlwaysShowShapesKey in themePreviewPreferences(defaults, glass = false).plain)
        for (enabled in listOf(true, false)) {
            val preferences = mapOf(m3eAlwaysShowShapesKey to enabled)
            val encoded = encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
            val parsed = parseThemeAppearance(encoded)
            assertEquals(enabled, parsed.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[m3eAlwaysShowShapesKey])
            assertEquals(enabled, themePreviewPreferences(encoded, glass = true).plain[m3eAlwaysShowShapesKey])
            assertEquals(enabled, parsed.toStoreGroups().getValue(StoreGroup.Animations).plain[m3eAlwaysShowShapesKey])
            assertEquals(101, themeAppearancePublicationMinimumVersionCode(encoded))
            assertThrows(IllegalArgumentException::class.java) {
                parseThemeAppearance(encoded, false, advertisedMinVersionCode = 100)
            }
            assertEquals(parsed, parseThemeAppearance(encoded, false, advertisedMinVersionCode = 101))
            assertThrows(IllegalArgumentException::class.java) {
                encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = 1)
            }
        }
    }

    @Test
    fun `pure black mode round trips locally in V2 with independent palette and Glass overrides`() {
        val plain = mapOf(colorPaletteNameKey to "Dynamic", colorPaletteModeKey to "PureBlack",
            glassEnabledKey to true, customThemeDark_Background0Key to Color.Red.hashCode())
        val optics = mapOf(GlassArea.Nav.preferenceKey to "GlassOnly", GlassArea.MiniPlayer.preferenceKey to "Disabled")
        val encoded = encodeThemeAppearance(plain, optics, schemaVersion = ThemeAppearanceV2)
        val parsed = parseThemeAppearance(encoded)
        assertEquals(parsed, parseThemeAppearance(encoded, false, advertisedMinVersionCode = 99,
            validateFeatureCompatibility = false))
        val colors = parsed.getValue(ThemeCategory.COLORS).plain
        assertEquals("Dynamic", colors[colorPaletteNameKey])
        assertEquals("PureBlack", colors[colorPaletteModeKey])
        assertEquals(ThemePureBlackMinimumVersionCode, themeAppearanceFeatureMinimumVersionCode(parsed))
        val combined = parsed.values.flatMap { it.plain.entries }.associate { it.toPair() }
        val glass = parsed.getValue(ThemeCategory.GLASS).glass
        assertEquals("GlassOnly", glass[GlassArea.Nav.preferenceKey])
        assertEquals("Disabled", glass[GlassArea.MiniPlayer.preferenceKey])
        assertEquals(encoded, encodeThemeAppearance(combined, glass, schemaVersion = ThemeAppearanceV2))
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(encoded, false, advertisedMinVersionCode = 100)
        }
        assertEquals(parsed, parseThemeAppearance(encoded, false, advertisedMinVersionCode = 101))
        assertThrows(IllegalArgumentException::class.java) { encodeThemeAppearance(plain, optics, schemaVersion = 1) }
        val legacyModeError = assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance("""{"schemaVersion":1,"categories":{"colors":{"palette":"dynamic","mode":"pure-black"}}}""")
        }
        assertEquals("Pure Black mode requires theme appearance V2", legacyModeError.message)
    }

    @Test
    fun `pure black feature floor does not reinterpret the named palette or schema floor`() {
        val namedPalette = """{"schemaVersion":2,"categories":{"colors":{"palette":"pure-black","mode":"dark"}}}"""
        assertEquals(99, themeAppearancePublicationMinimumVersionCode(namedPalette))
        assertEquals(0, themeAppearanceFeatureMinimumVersionCode(parseThemeAppearance(namedPalette)))
        parseThemeAppearance(namedPalette, false, advertisedMinVersionCode = 99)
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(namedPalette.replace("\"dark\"", "\"unknown-mode\""))
        }
        assertEquals(null, submissionMinimumVersionCode("101", 100, null, requiredMinimum = 101))
        assertEquals(null, submissionMinimumVersionCode("101", 100, 101, requiredMinimum = 101))
        assertEquals(null, submissionMinimumVersionCode("100", 101, null, requiredMinimum = 101))
        assertEquals(101, submissionMinimumVersionCode("101", 101, null, requiredMinimum = 101))
    }

    @Test
    fun `system font preference delegates font choice to Android`() {
        val document = encodeThemeAppearance(
            mapOf(useSystemFontKey to true, fontTypeKey to FontType.Poppins.name),
            emptyMap<String, Any>(),
        )
        for (glass in listOf(false, true)) {
            val preferences = themePreviewPreferences(document, glass).plain
            val systemFont = preferences.getValue(useSystemFontKey) as Boolean
            val selectedFont = FontType.valueOf(preferences.getValue(fontTypeKey) as String)
            assertTrue(systemFont)
            assertEquals(FontType.Poppins, selectedFont)
            assertEquals(FontFamily.Default, typographyOf(Color.White, systemFont, false, selectedFont).m.fontFamily)
        }
    }

    @Test
    fun `v1 appearance maps to isolated preview values`() {
        val theme = parseThemeAppearance("""
            {"schemaVersion":1,"categories":{
              "colors":{"palette":"dynamic","mode":"system"},
              "navigation":{"position":"bottom-floating","labels":"icon-only"},
              "glass":{"enabled":true,"tintSource":"theme-accent","navigation":"glass-only",
                "miniPlayer":"disabled","nowPlaying":"glass-and-contour"}
            }}
        """.trimIndent())
        assertEquals("Dynamic", theme.getValue(ThemeCategory.COLORS).plain[colorPaletteNameKey])
        assertEquals("System", theme.getValue(ThemeCategory.COLORS).plain[colorPaletteModeKey])
        assertEquals("BottomFloating", theme.getValue(ThemeCategory.NAVIGATION).plain[navigationBarPositionKey])
        val glass = theme.getValue(ThemeCategory.GLASS)
        assertEquals("GlassOnly", glass.glass[GlassArea.Nav.preferenceKey])
        assertFalse(glass.plain.containsKey(GlassArea.Nav.preferenceKey))
    }

    @Test
    fun `v1 appearance rejects non appearance fields`() {
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance("""{"schemaVersion":1,"categories":{"colors":{
                "palette":"dynamic","mode":"system","activeProfile":"other"
            }}}""")
        }
    }

    @Test
    fun `preview variants preserve every decoded setting except the Glass master switch`() {
        val document = encodeThemeAppearance(
            mapOf(hideStatusBarKey to true, glassEnabledKey to false),
            mapOf(GlassArea.Nav.preferenceKey to "GlassOnly", GlassArea.MiniPlayer.preferenceKey to "Disabled"),
            schemaVersion = ThemeAppearanceV2,
        )
        val theme = parseThemeAppearance(document)
        val plain = theme.values.flatMap { it.plain.entries }.associate { it.toPair() }
        val optics = theme.getValue(ThemeCategory.GLASS).glass

        val normal = themePreviewPreferences(document, glass = false)
        val glass = themePreviewPreferences(document, glass = true)

        assertEquals(true, normal.plain[hideStatusBarKey])
        assertFalse(playbackFadeAudioDurationKey in plain)
        assertTrue(qualityAndScrollKeys.none(plain::containsKey))
        val preview = plain + mapOf(
            playbackFadeAudioDurationKey to "300ms",
            // V2 omits this setting. Both previews inherit Stock's first-scroll threshold.
            chromeCollapseDistanceKey to 1,
            miniPlayerQualityKey to true,
            playerMenuQualityKey to true,
            playerTimelineQualityKey to true,
        )
        assertEquals(preview + (glassEnabledKey to false), normal.plain)
        assertEquals(preview + (glassEnabledKey to true), glass.plain)
        assertEquals(optics, normal.glass)
        assertEquals(optics, glass.glass)
    }

    @Test
    fun `empty preferences export creates an importable default theme`() {
        val document = encodeThemeAppearance(emptyMap<String, Any>(), emptyMap<String, Any>())
        val groups = parseThemeAppearance(document).toStoreGroups()
        assertEquals(StoreGroup.entries.toSet(), groups.keys)
        assertEquals("System", groups.getValue(StoreGroup.Colors).plain[colorPaletteModeKey])
        assertEquals(25f, groups.getValue(StoreGroup.PageLayout).plain[uiRoundnessDpKey])
        assertEquals("Auto", groups.getValue(StoreGroup.Lyrics).plain[lyricsTypeKey])
        assertEquals(true, groups.getValue(StoreGroup.PlayerAndQueue).plain[showMiniPlayerAudioOutputKey])
    }

    @Test
    fun `customization round trips through the same document used for previews`() {
        val plain = mapOf(
            colorPaletteNameKey to "Customized",
            customThemeDark_Background0Key to -101,
            uiRoundnessDpKey to 26f,
            nowPlayingIndicatorKey to "CrazyBars",
            playlistindicatorKey to true,
            playerBackdropKey to 32f,
            floatActionIconOffsetXkey to -63.25f,
            Preference.HOME_ARTIST_ITEM_SIZE.key to "BIG",
            Preference.SEARCH_RESULT_GRID_STATES.key to "1010101",
            lyricsFontSizeKey to "Medium",
            lyricsSizeKey to 42f,
            lyricsTypeKey to "Karaoke",
            actionExpandedKey to false,
            showNextSongsInPlayerKey to true,
            miniPlayerButtonOrderKey to """["lyrics","play_pause"]""",
            showMiniPlayerAudioOutputKey to false,
            "githubAccessToken" to "not-a-theme-setting",
            "prevNextSongs" to "onesong",
        )
        val glass = mapOf(
            glassBlurKey to 11f,
            glassJellyEnabledKey to false,
            GlassArea.Header.preferenceKey to "ContourOnly",
        )
        val document = encodeThemeAppearance(plain, glass)
        val preview = themePreviewPreferences(document, glass = true)
        assertEquals(plain - setOf("githubAccessToken", "prevNextSongs"), preview.plain.filterKeys { it in plain })
        assertEquals(glass, preview.glass.filterKeys { it in glass })
        assertFalse(document.contains("not-a-theme-setting"))
        assertEquals(plain.filterKeys { it in setOf(lyricsFontSizeKey, lyricsSizeKey, lyricsTypeKey, actionExpandedKey) },
            parseThemeAppearance(document).toStoreGroups().getValue(StoreGroup.Lyrics).plain.filterKeys { it in plain })
    }

    @Test
    fun `V2 round trips opening mode and boost without carrying the last used mode`() {
        val playerPreferences = mapOf(
            playerOpeningModeKey to PlayerOpeningMode.RememberLast.name,
            holdToSpeedUpKey to true,
            holdToSpeedUpRateKey to 2.7f,
        )
        val legacy = encodeThemeAppearance(playerPreferences, emptyMap<String, Any>(), schemaVersion = 1)
        val latest = encodeThemeAppearance(
            playerPreferences + (playerLastModeWasVideoKey to true),
            emptyMap<String, Any>(),
            schemaVersion = ThemeAppearanceV2,
        )
        val latestPlayer = parseThemeAppearance(latest).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
        assertEquals(playerPreferences, latestPlayer.filterKeys { it in playerPreferences })
        assertFalse(playerLastModeWasVideoKey in latestPlayer)
        assertFalse(playerOpeningModeKey in parseThemeAppearance(legacy).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
        assertEquals(1, themeAppearanceSchemaFor(98))
        assertEquals(ThemeAppearanceV2, themeAppearanceSchemaFor(99))
    }

    @Test
    fun `older themes can keep their button orders after the video action is removed`() =
        ThemePreviewPlayerActionScenarios.`older themes can keep their button orders after the video action is removed`()

    @Test
    fun `landscape cover follows portrait until explicitly customized`() {
        fun decode(plain: Map<String, Any>) =
            parseThemeAppearance(encodeThemeAppearance(plain, emptyMap<String, Any>()))
                .getValue(ThemeCategory.PLAYER_AND_QUEUE).plain

        assertEquals(UseThemeDefault, decode(mapOf(thumbnailSizeDpKey to 83f))[thumbnailSizeLDpKey])
        assertEquals(52f, decode(mapOf(thumbnailSizeDpKey to 83f, thumbnailSizeLDpKey to 52f))[thumbnailSizeLDpKey])
    }

    @Test
    fun `songs history controls round trip in version three independently of home history`() {
        val plain = mapOf(
            homeSongsOrderKey to """["history","all"]""",
            showHistoryPlaylistKey to false,
            homeSongsHistoryToolbarOrderKey to """["shuffle","sort"]""",
            homeSongsHistorySortMenuOrderKey to """["DatePlayed","Title"]""",
            "history_sort_Title_visible" to false,
            "history_ts_shuffle" to false,
        )
        plain.forEach { (key, value) ->
            assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(1, mapOf(key to value)))
        }
        val document = encodeThemeAppearance(plain, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV3)
        val decoded = parseThemeAppearance(document).getValue(ThemeCategory.NAVIGATION).plain
        assertEquals(plain, decoded.filterKeys { it in plain })
    }

    @Test
    fun `nested orders preserve app identifiers and repeated menu separators`() {
        val plain = mapOf(
            homeTabsOrderKey to """["playlists","songs"]""",
            DockToolbarPreferences.orderKey to """["musical_notes","cloud_download","time_outline"]""",
            homeSongsOrderKey to """["on_device","downloaded"]""",
            playerActionBarButtonOrderKey to """["add_to_playlist","lyrics"]""",
            DataStoreUtils.KEY_BURGER_MENU_ORDER to """["history","separator","profiles","separator","settings"]""",
            DataStoreUtils.burgerMenuToggleKey("history") to false,
        )
        val document = encodeThemeAppearance(plain, emptyMap<String, Any>())
        assertEquals(plain, themePreviewPreferences(document, false).plain.filterKeys { it in plain })
    }

    @Test
    fun `default burger shortcuts keep legacy compatibility and configured shortcuts require code 101`() {
        val orderKey = DataStoreUtils.KEY_BURGER_MENU_ORDER
        val searchKey = DataStoreUtils.burgerMenuToggleKey("search")
        val notificationsKey = DataStoreUtils.burgerMenuToggleKey("notifications")
        val defaults = mapOf(
            orderKey to DataStoreUtils.DEFAULT_BURGER_MENU_ORDER.joinToString(",", "[", "]") { "\"$it\"" },
            searchKey to false,
            notificationsKey to false,
        )
        val legacy = encodeThemeAppearance(defaults, emptyMap<String, Any>())
        val legacySettings = parseThemeAppearance(legacy).getValue(ThemeCategory.NAVIGATION).plain
        assertFalse(searchKey in legacySettings)
        assertFalse(notificationsKey in legacySettings)
        assertFalse((legacySettings.getValue(orderKey) as String).contains("notifications"))
        val compatibleV2 = encodeThemeAppearance(defaults, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
        assertEquals(ThemeAppearanceV2MinimumVersionCode, themeAppearancePublicationMinimumVersionCode(compatibleV2))

        val customized = mapOf(
            orderKey to """["notifications","history","separator","search","separator","settings"]""",
            searchKey to true,
            notificationsKey to false,
        )
        val portable = encodeThemeAppearance(customized, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
        assertEquals(ThemeBurgerMenuShortcutsMinimumVersionCode, themeAppearancePublicationMinimumVersionCode(portable))
        assertEquals(customized, parseThemeAppearance(portable).getValue(ThemeCategory.NAVIGATION).plain.filterKeys { it in customized })
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(portable, allowEmptyCategories = false, advertisedMinVersionCode = 100)
        }
        assertThrows(IllegalArgumentException::class.java) { encodeThemeAppearance(customized, emptyMap<String, Any>()) }
    }

    @Test
    fun `sparse previews fill from Stock without adding settings to import`() {
        val partial = """{"schemaVersion":1,"categories":{"colors":{"palette":"dynamic","mode":"light"}}}"""
        val imported = parseThemeAppearance(partial)
        val demo = themePreviewPreferences(partial, glass = true)

        assertEquals(setOf(ThemeCategory.COLORS), imported.keys)
        assertEquals("Light", demo.plain[colorPaletteModeKey])
        assertEquals(25f, demo.plain[uiRoundnessDpKey])
        assertEquals("1111111", demo.plain[Preference.SEARCH_RESULT_GRID_STATES.key])
        assertEquals("Auto", demo.plain[lyricsTypeKey])
        assertEquals(true, demo.plain[glassEnabledKey])
        assertEquals(emptyMap<String, Any>(), demo.glass)
    }

    @Test
    fun `sparse Glass previews keep the chosen quality defaults`() {
        val partial = """
            {"schemaVersion":1,"categories":{"glass":{"enabled":true,"tintSource":"none",
                "navigation":"glass-and-contour","miniPlayer":"glass-and-contour",
                "nowPlaying":"glass-and-contour","quality":"quality"}}}
        """.trimIndent()
        val demo = themePreviewPreferences(partial, glass = true)
        val settings = glassSettingsFromPreferences(demo.glass, GlassQuality.Balanced)

        assertEquals(GlassQuality.Quality, settings.quality)
        assertEquals(glassProfileDefaults(GlassQuality.Quality).blur, settings.blur)
    }

    @Test
    fun `default exported action order retains the live player toolbar`() =
        ThemePreviewPlayerActionScenarios.`default exported action order retains the live player toolbar`()

    @Test
    fun `cover dimming exports only explicitly saved V3 options`() {
        val empty = emptyMap<String, Any>()
        assertEquals(ThemeAppearanceV2, themeAppearanceSchemaFor(100))

        for (schema in listOf(ThemeAppearanceV2, ThemeAppearanceV3)) {
            val defaults = encodeThemeAppearance(empty, empty, schemaVersion = schema)
            val settings = parseThemeAppearance(defaults).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
            assertFalse(visualizerCoverDimmingOpacityKey in settings)
            assertFalse(lyricsCoverDimmingEnabledKey in settings)
            assertFalse(lyricsCoverDimmingOpacityKey in settings)
        }

        val appearance = mapOf(
            blackBackgroundForVisThumbnailKey to false,
            visualizerCoverDimmingOpacityKey to 0f,
            lyricsCoverDimmingEnabledKey to true,
            lyricsCoverDimmingOpacityKey to 1f,
        )
        val schema = themeAppearanceSchemaFor(100, appearance)
        assertEquals(ThemeAppearanceV3, schema)
        val encoded = encodeThemeAppearance(appearance, empty, schemaVersion = schema)
        val imported = parseThemeAppearance(encoded)
        val groups = imported.toStoreGroups()
        val player = groups.getValue(StoreGroup.PlayerAndQueue).plain
        val lyrics = groups.getValue(StoreGroup.Lyrics).plain
        assertEquals(false, player[blackBackgroundForVisThumbnailKey])
        assertEquals(0f, player[visualizerCoverDimmingOpacityKey])
        assertEquals(true, lyrics[lyricsCoverDimmingEnabledKey])
        assertEquals(1f, lyrics[lyricsCoverDimmingOpacityKey])
        assertEquals(101, themeAppearancePublicationMinimumVersionCode(encoded))
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(encoded.replace("\"visualizerCoverDimmingOpacity\":0.0", "\"visualizerCoverDimmingOpacity\":1.01"))
        }
    }

    @Test
    fun smartShuffleOrderOnCode100UsesTheVersionThatCanRoundTripIt() =
        ThemePreviewPlayerActionScenarios.smartShuffleOrderOnCode100UsesTheVersionThatCanRoundTripIt()

    @Test
    fun v3RoundTripsExplicitPlayerActionPlacement() =
        ThemePreviewPlayerActionScenarios.v3RoundTripsExplicitPlayerActionPlacement()

    @Test
    fun retiredActionSpacingIsOnlyWrittenForLegacyThemes() =
        ThemePreviewPlayerActionScenarios.retiredActionSpacingIsOnlyWrittenForLegacyThemes()

    @Test
    fun `sparse bottom action spacing round trips as an optional V3 boolean`() =
        ThemePreviewPlayerActionScenarios.`sparse bottom action spacing round trips as an optional V3 boolean`()

    @Test
    fun `V3 action bar width round trips and older themes leave the width alone`() =
        ThemePreviewPlayerActionScenarios.`V3 action bar width round trips and older themes leave the width alone`()

    @Test
    fun `V3 follow timeline keeps the saved manual width in portable and preview settings`() =
        ThemePreviewPlayerActionScenarios.`V3 follow timeline keeps the saved manual width in portable and preview settings`()
}
