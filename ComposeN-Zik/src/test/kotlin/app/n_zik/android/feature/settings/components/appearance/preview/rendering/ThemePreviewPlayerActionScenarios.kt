package app.n_zik.android.feature.settings.components.appearance.preview.rendering

import app.n_zik.android.data.settings.actionspacedevenlyKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.player.components.actions.resolvePlayerActionBarOrder
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV3
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.localThemeAppearanceForVersion
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceFeatureMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceForPublication
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearancePublicationMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceSchemaFor
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreGroup
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups

internal object ThemePreviewPlayerActionScenarios {

    fun `older themes can keep their button orders after the video action is removed`() {
        val current = encodeThemeAppearance(
            mapOf(
                miniPlayerButtonOrderKey to """["play_pause"]""",
                playerActionBarButtonOrderKey to """["download"]""",
            ),
            emptyMap<String, Any>(),
        )
        val order = """"buttonOrder":["play-pause"]"""
        assertTrue(order in current)
        val actionOrder = """"actionBarOrder":["download"]"""
        assertTrue(actionOrder in current)
        val document = current.replace(order, """"buttonOrder":["video","play-pause"]""")
            .replace(actionOrder, """"actionBarOrder":["video","download"]""")
        val preview = themePreviewPreferences(document, glass = false)
        assertEquals("""["play_pause"]""", preview.plain[miniPlayerButtonOrderKey])
        assertEquals("""["download"]""", preview.plain[playerActionBarButtonOrderKey])
    }

    fun `default exported action order retains the live player toolbar`() {
        val partial = """{"schemaVersion":1,"categories":{"colors":{"palette":"dynamic","mode":"light"}}}"""
        val preview = themePreviewPreferences(partial, glass = true)
        val serialized = preview.plain.getValue(playerActionBarButtonOrderKey) as String

        val defaultOrder = listOf(
            "discover", "shuffle", "smart_shuffle", "start_radio", "loop", "download", "add_to_playlist",
            "expanded_player", "lyrics", "visualizer", "sleep_timer", "equalizer", "audioVideo", "arrow", "menu",
        )
        assertEquals(defaultOrder, resolvePlayerActionBarOrder(""))
        assertEquals(defaultOrder, resolvePlayerActionBarOrder(serialized))
        val customPrefix = listOf("lyrics", "shuffle")
        assertEquals(
            (customPrefix + defaultOrder).distinct(),
            resolvePlayerActionBarOrder("""["lyrics","shuffle","lyrics","retired"]"""),
        )
    }

    fun smartShuffleOrderOnCode100UsesTheVersionThatCanRoundTripIt() {
        val order = """["smart_shuffle","play_pause"]"""
        val preferences = mapOf(miniPlayerButtonOrderKey to order)
        val schema = themeAppearanceSchemaFor(100, preferences)
        assertEquals(ThemeAppearanceV3, schema)
        val document = encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = schema)
        assertEquals(order, parseThemeAppearance(document).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[miniPlayerButtonOrderKey])
        assertEquals(101, themeAppearancePublicationMinimumVersionCode(document))
    }

    fun v3RoundTripsExplicitPlayerActionPlacement() {
        val top = """["none","add_to_playlist","none"]"""
        val bottom = """["shuffle","audioVideo","add_to_playlist"]"""
        val document = encodeThemeAppearance(
            mapOf(
                playerActionBarTopSlotsKey to top,
                playerActionBarButtonOrderKey to bottom,
                playerActionBarBottomAudioVideoKey to true,
            ),
            emptyMap<String, Any>(),
            schemaVersion = ThemeAppearanceV3,
        )
        val imported = parseThemeAppearance(document).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
        assertEquals(top, imported[playerActionBarTopSlotsKey])
        assertEquals(bottom, imported[playerActionBarButtonOrderKey])
        assertEquals(true, imported[playerActionBarBottomAudioVideoKey])
        assertFalse("showTopActionsBar" in document)
        assertFalse("actionBarOrder" in document)
        assertTrue("bottomActionOrder" in document)
        assertEquals(101, themeAppearancePublicationMinimumVersionCode(document))
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(document.replace("[\"none\",\"add-to-playlist\",\"none\"]", "[\"none\"]"))
        }
    }

    fun retiredActionSpacingIsOnlyWrittenForLegacyThemes() {
        val preferences = mapOf("actionspacedevenly" to false)
        val legacy = encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
        assertTrue("\"actionButtonsSpacedEvenly\":true" in legacy)
        assertFalse("actionspacedevenly" in parseThemeAppearance(legacy).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)

        val current = encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV3)
        assertFalse("actionButtonsSpacedEvenly" in current)
        val previous = current.replace("\"transparentActionBar\":", "\"actionButtonsSpacedEvenly\":false,\"transparentActionBar\":")
        assertTrue("actionButtonsSpacedEvenly" in previous)
        assertEquals(parseThemeAppearance(current), parseThemeAppearance(previous))
        assertEquals(current, localThemeAppearanceForVersion(previous, 101))
        assertEquals(current, themeAppearanceForPublication(previous, ThemeAppearanceV3))
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(previous.replace("\"actionButtonsSpacedEvenly\":false", "\"actionButtonsSpacedEvenly\":0"))
        }
    }

    fun `sparse bottom action spacing round trips as an optional V3 boolean`() {
        val withoutSpacing = encodeThemeAppearance(emptyMap<String, Any>(), emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV3)
        val field = "sparseBottomActionsSpacedEvenly"
        assertFalse(field in withoutSpacing)
        assertFalse(actionspacedevenlyKey in parseThemeAppearance(withoutSpacing).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
        for (evenlySpaced in listOf(false, true)) {
            val preferences = mapOf(actionspacedevenlyKey to evenlySpaced)
            assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, preferences))
            val document = encodeThemeAppearance(preferences, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV3)
            assertTrue("\"$field\":$evenlySpaced" in document)
            val settings = parseThemeAppearance(document, allowEmptyCategories = false, advertisedMinVersionCode = 101)
            assertEquals(evenlySpaced, settings.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[actionspacedevenlyKey])
            assertEquals(101, themeAppearanceFeatureMinimumVersionCode(settings))
            assertEquals(101, themeAppearancePublicationMinimumVersionCode(document))
            assertThrows(IllegalArgumentException::class.java) {
                parseThemeAppearance(document.replace("\"$field\":$evenlySpaced", "\"$field\":0"))
            }
            assertThrows(IllegalArgumentException::class.java) {
                parseThemeAppearance(document, allowEmptyCategories = false, advertisedMinVersionCode = 100)
            }
        }
        for (schema in 1..ThemeAppearanceV2) {
            val legacy = encodeThemeAppearance(emptyMap<String, Any>(), emptyMap<String, Any>(), schemaVersion = schema)
            assertFalse(actionspacedevenlyKey in parseThemeAppearance(legacy).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
            val unexpected = legacy.replace("\"transparentActionBar\":", "\"$field\":true,\"transparentActionBar\":")
            assertThrows(IllegalArgumentException::class.java) { parseThemeAppearance(unexpected) }
        }
    }

    fun `V3 action bar width round trips and older themes leave the width alone`() {
        val field = "actionBarWidth"
        val empty = emptyMap<String, Any>()
        for (schema in 1..ThemeAppearanceV3) {
            val document = encodeThemeAppearance(empty, empty, schemaVersion = schema)
            assertFalse(field in document)
            assertFalse(playerActionBarWidthKey in parseThemeAppearance(document).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
            assertFalse(playerActionBarWidthKey in themePreviewPreferences(document, glass = false).plain)
            assertFalse(playerActionBarFollowsTimelineKey in themePreviewPreferences(document, glass = false).plain)
            if (schema < ThemeAppearanceV3) {
                val unexpected = document.replace("\"transparentActionBar\":", "\"$field\":\"big\",\"transparentActionBar\":")
                assertThrows(IllegalArgumentException::class.java) { parseThemeAppearance(unexpected) }
                assertThrows(IllegalArgumentException::class.java) {
                    encodeThemeAppearance(mapOf(playerActionBarWidthKey to PlayerActionBarWidth.Big.name), empty, schemaVersion = schema)
                }
            }
        }
        for (width in PlayerActionBarWidth.entries) {
            val preferences = mapOf(playerActionBarWidthKey to width.name)
            assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, preferences))
            val document = encodeThemeAppearance(preferences, empty, schemaVersion = ThemeAppearanceV3)
            assertTrue("\"$field\":\"${width.name.lowercase()}\"" in document)
            val parsed = parseThemeAppearance(document, allowEmptyCategories = false, advertisedMinVersionCode = 101)
            assertEquals(width.name, parsed.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[playerActionBarWidthKey])
            assertFalse(playerActionBarFollowsTimelineKey in parsed.getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
            assertEquals(width.name, parsed.toStoreGroups().getValue(StoreGroup.PlayerAndQueue).plain[playerActionBarWidthKey])
            assertEquals(width.name, themePreviewPreferences(document, glass = false).plain[playerActionBarWidthKey])
            assertEquals(101, themeAppearanceFeatureMinimumVersionCode(parsed))
            assertEquals(101, themeAppearancePublicationMinimumVersionCode(document))
        }
        val invalid = """{"schemaVersion":3,"categories":{"playerAndQueue":{"$field":"wide"}}}"""
        assertThrows(IllegalArgumentException::class.java) { parseThemeAppearance(invalid) }
    }

    fun `V3 follow timeline keeps the saved manual width in portable and preview settings`() {
        val empty = emptyMap<String, Any>()
        for (followsTimeline in listOf(false, true)) {
            val preferences = mapOf(
                playerActionBarWidthKey to PlayerActionBarWidth.Expanded.name,
                playerActionBarFollowsTimelineKey to followsTimeline,
            )
            val document = encodeThemeAppearance(preferences, empty, schemaVersion = ThemeAppearanceV3)
            val player = parseThemeAppearance(document).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
            val preview = themePreviewPreferences(document, glass = false).plain
            preferences.forEach { (key, value) ->
                assertEquals(value, player[key])
                assertEquals(value, preview[key])
            }
        }
        val followOnly = mapOf(playerActionBarFollowsTimelineKey to true)
        assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, followOnly))
        val document = encodeThemeAppearance(followOnly, empty, schemaVersion = ThemeAppearanceV3)
        val player = parseThemeAppearance(document).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain
        assertFalse(playerActionBarWidthKey in player)
        assertEquals(true, player[playerActionBarFollowsTimelineKey])
        assertEquals(101, themeAppearancePublicationMinimumVersionCode(document))
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(document.replace("\"actionBarWidthFollowsTimeline\":true", "\"actionBarWidthFollowsTimeline\":1"))
        }
    }
}
