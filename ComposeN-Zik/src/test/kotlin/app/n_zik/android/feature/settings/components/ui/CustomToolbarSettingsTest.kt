package app.n_zik.android.feature.settings.components.ui

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.toolbar.resetInterfaceToolbarSettings
import app.n_zik.android.feature.settings.dialog.toolbar.storeToolbarVisibility
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeAppearanceV2
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCustomToolbarsMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearancePublicationMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewContext
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreGroup
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups
import app.n_zik.android.feature.settings.components.common.index.SettingsNestedEntryTargets
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.player.screen.scene.visibleTopAction
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.showButtonPlayerDiscoverKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class CustomToolbarSettingsTest {
    @Test fun `explicit queue Discover visibility survives a later change to the player preference`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-queue-discover-explicit", Context.MODE_PRIVATE)
        val surface = ToolbarSurface.QUEUE
        val action = ToolbarAction.DISCOVER
        prefs.edit().putBoolean(showButtonPlayerDiscoverKey, true).apply()

        prefs.edit().also { storeToolbarVisibility(it, surface, action, visible = true, explicitLegacyOverride = true) }.apply()
        prefs.edit().putBoolean(showButtonPlayerDiscoverKey, false).apply()
        assertTrue(action in surface.readVisibleActions(prefs))

        prefs.edit().also { storeToolbarVisibility(it, surface, action, visible = false, explicitLegacyOverride = false) }.apply()
        assertFalse(action in surface.readVisibleActions(prefs))
        prefs.edit().putBoolean(showButtonPlayerDiscoverKey, true).apply()
        assertFalse(action in surface.readVisibleActions(prefs))
        prefs.edit().remove(surface.visibilityKey(action)).putBoolean(showButtonPlayerDiscoverKey, false).apply()
        assertTrue(action in surface.readVisibleActions(prefs))
        assertFalse(prefs.getBoolean(discoverKey, false))
    }

    @Test fun `smart shuffle visibility is independent from shuffle on each music toolbar`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-smart-shuffle", Context.MODE_PRIVATE)
        val supported = listOf(ToolbarSurface.ALBUM_ONLINE, ToolbarSurface.ARTIST_OVERVIEW, ToolbarSurface.ARTIST_LIBRARY, ToolbarSurface.ONLINE_PLAYLIST, ToolbarSurface.QUEUE)
        for (surface in supported) {
            val actions = surface.readVisibleActions(prefs)
            assertEquals(ToolbarAction.SMART_SHUFFLE, actions[actions.indexOf(ToolbarAction.SHUFFLE) + 1])
            assertTrue(SettingsNestedEntryTargets.any { it.nestedDestination?.itemId == "${surface.id}.smartShuffle" })
            prefs.edit().putBoolean(surface.visibilityKey(ToolbarAction.SHUFFLE), false).apply()
            assertTrue(ToolbarAction.SMART_SHUFFLE in surface.readVisibleActions(prefs))
            prefs.edit().putBoolean(surface.visibilityKey(ToolbarAction.SMART_SHUFFLE), false).apply()
            assertFalse(ToolbarAction.SMART_SHUFFLE in surface.readVisibleActions(prefs))
        }
        assertFalse(ToolbarAction.SMART_SHUFFLE in ToolbarSurface.PODCAST.actions)
    }

    @Test fun `home collection toolbar dialogs expose smart shuffle outside the device tab`() {
        val collectionToolbars = listOf(
            HomeAlbumsToolbarSettingsDialog.portableLists(),
            HomeArtistsToolbarSettingsDialog.portableLists(),
            HomeLibraryToolbarSettingsDialog.portableLists(),
        )
        for (tabs in collectionToolbars) {
            for ((tab, toolbar) in tabs) {
                assertEquals(tab != "dev", "smart_shuffle" in toolbar.ids)
                if (tab != "dev") {
                    assertEquals("smart_shuffle", toolbar.ids[toolbar.ids.indexOf("shuffle") + 1])
                }
            }
        }
    }

    @Test fun `queue playlist actions take the position of the first visible member`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-queue-playlist", Context.MODE_PRIVATE)
        val queue = ToolbarSurface.QUEUE
        assertEquals(ToolbarAction.ADD_TO_PLAYLIST, queue.readVisibleActions(prefs).queuePlaylistActionAnchor())

        prefs.edit().putString(queue.orderKey, """["export","search","addToPlaylist"]""").apply()
        assertEquals(ToolbarAction.EXPORT, queue.readVisibleActions(prefs).queuePlaylistActionAnchor())

        prefs.edit().putBoolean(queue.visibilityKey(ToolbarAction.EXPORT), false).apply()
        assertEquals(ToolbarAction.ADD_TO_PLAYLIST, queue.readVisibleActions(prefs).queuePlaylistActionAnchor())
    }

    @Test fun `playlist and podcast honor saved toolbar order with no reserved menu actions`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-overflow", Context.MODE_PRIVATE)
        for (surface in listOf(ToolbarSurface.ONLINE_PLAYLIST, ToolbarSurface.PODCAST)) {
            prefs.edit().putString(surface.orderKey, """["favorites","search","select","playNext"]""")
                .putBoolean(surface.visibilityKey(ToolbarAction.SELECT), false).apply()
            assertEquals(
                listOf(ToolbarAction.FAVORITES, ToolbarAction.SEARCH, ToolbarAction.PLAY_NEXT),
                surface.readVisibleActions(prefs).filter { it != ToolbarAction.BOOKMARK }.take(3),
            )
        }
    }

    @Test fun `hidden controls retain their place and other tabs and profiles keep defaults`() {
        val first = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-first", Context.MODE_PRIVATE)
        val second = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-second", Context.MODE_PRIVATE)
        val surface = ToolbarSurface.ALBUM_ONLINE
        val visibility = surface.visibilityKey(ToolbarAction.ENQUEUE)
        first.edit().putString(surface.orderKey, """["enqueue","obsolete","enqueue","shuffle"]""")
            .putBoolean(visibility, false).apply()

        assertFalse(ToolbarAction.ENQUEUE in surface.readVisibleActions(first))
        assertEquals(listOf(ToolbarAction.BOOKMARK, ToolbarAction.SHUFFLE), surface.readVisibleActions(first).take(2))
        assertEquals(surface.actions, surface.readVisibleActions(second))
        assertEquals(ToolbarSurface.ALBUM_DEVICE.actions, ToolbarSurface.ALBUM_DEVICE.readVisibleActions(first))

        first.edit().remove(visibility).apply()
        assertEquals(listOf(ToolbarAction.BOOKMARK, ToolbarAction.ENQUEUE, ToolbarAction.SHUFFLE), surface.readVisibleActions(first).take(3))
    }

    @Test fun `bookmark and follow remain first and visible and are not indexed in settings`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-fixed", Context.MODE_PRIVATE)
        ToolbarSurface.entries.forEach { surface ->
            val first = surface.fixedFirst ?: return@forEach
            val second = surface.actions[1]
            prefs.edit().putBoolean(surface.visibilityKey(first), false)
                .putString(surface.orderKey, """["${second.id}","${first.id}"]""").apply()
            assertFalse(first in surface.editableActions)
            assertEquals(first, surface.readVisibleActions(prefs).first())
            assertFalse(SettingsNestedEntryTargets.any { it.nestedDestination?.itemId == "${surface.id}.${first.id}" })
        }
    }

    @Test fun `empty custom toolbar groups are rejected at each depth`() {
        listOf("{}", """{"albumOnline":{}}""", """{"albumOnline":{"visibility":{}}}""").forEach { custom ->
            val document = """{"schemaVersion":2,"categories":{"navigation":{"position":"bottom-floating","labels":"icon-only","toolbars":{"custom":$custom}}}}"""
            assertThrows(IllegalArgumentException::class.java) { parseThemeAppearance(document) }
        }
    }

    @Test fun `selective player appearance merges queue and player toolbar keys from navigation`() {
        val queue = ToolbarSurface.QUEUE.orderKey
        val playerTop = ToolbarSurface.PLAYER_TOP.visibilityKey(ToolbarAction.MENU)
        val album = ToolbarSurface.ALBUM_ONLINE.orderKey
        val settings = linkedMapOf(
            ThemeCategory.NAVIGATION to ThemeSettings(mapOf(queue to "[]", playerTop to false, album to "[]")),
            ThemeCategory.PLAYER_AND_QUEUE to ThemeSettings(mapOf("existingPlayerSetting" to true)),
        )
        val groups = settings.toStoreGroups()
        assertEquals(setOf(queue, playerTop, "existingPlayerSetting"), groups.getValue(StoreGroup.PlayerAndQueue).plain.keys)
        assertEquals(setOf(album), groups.getValue(StoreGroup.Navigation).plain.keys)
    }

    @Test fun `queue Discover is visible until explicitly hidden`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("toolbar-legacy", Context.MODE_PRIVATE)
        val queue = ToolbarSurface.QUEUE
        prefs.edit().putBoolean(showButtonPlayerDiscoverKey, true).apply()
        assertTrue(ToolbarAction.DISCOVER in queue.readVisibleActions(prefs))
        prefs.edit().putBoolean(queue.visibilityKey(ToolbarAction.DISCOVER), false).apply()
        assertFalse(ToolbarAction.DISCOVER in queue.readVisibleActions(prefs))
    }

    @Test fun `portable V2 round trips toolbar preferences and requires the supporting app version`() {
        val surface = ToolbarSurface.ALBUM_ONLINE
        val prefs = mapOf(
            surface.orderKey to """["enqueue","bookmark"]""",
            surface.visibilityKey(ToolbarAction.BOOKMARK) to false,
        )
        val encoded = encodeThemeAppearance(prefs, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
        val decoded = parseThemeAppearance(encoded).getValue(ThemeCategory.NAVIGATION).plain
        prefs.forEach { (key, value) -> assertEquals(value, decoded[key]) }
        assertEquals(ThemeCustomToolbarsMinimumVersionCode, themeAppearancePublicationMinimumVersionCode(encoded))
        assertThrows(IllegalArgumentException::class.java) {
            parseThemeAppearance(encoded, allowEmptyCategories = false,
                advertisedMinVersionCode = ThemeCustomToolbarsMinimumVersionCode - 1)
        }
        assertThrows(IllegalArgumentException::class.java) { encodeThemeAppearance(prefs, emptyMap<String, Any>()) }
    }

    @Test fun `defaults omit new fields and existing V1 toolbar data still decodes`() {
        val encoded = encodeThemeAppearance(emptyMap<String, Any>(), emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
        assertFalse(encoded.contains(""""custom":"""))
        val legacy = """
            {"schemaVersion":1,"categories":{"navigation":{
              "position":"bottom-floating","labels":"icon-only",
              "toolbars":{"songs":{"all":{"order":["shuffle"]}}}
            }}}
        """.trimIndent()
        val decoded = parseThemeAppearance(legacy).getValue(ThemeCategory.NAVIGATION).plain
        assertTrue(decoded.values.contains("""["shuffle"]"""))
        assertFalse(decoded.keys.any { it.startsWith("customToolbar.") })
    }

    @Test fun `artist device option resolves to the device tab with a unique item id`() {
        val matches = SettingsNestedEntryTargets.filter {
            it.nestedDestination?.openerId == "ui.toolbar.artist_details" &&
                it.nestedDestination.itemId.endsWith(".select")
        }
        assertEquals(listOf(0, 1, 2), matches.map { it.nestedDestination?.tabIndex })
        assertEquals(3, matches.map { it.nestedDestination?.itemId }.distinct().size)
    }

    @Test fun `artist library defaults include selection and preserve saved order and visibility`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("artist-library-order", Context.MODE_PRIVATE)
        val surface = ToolbarSurface.ARTIST_LIBRARY
        assertEquals(
            listOf("follow", "search", "locate", "shuffle", "smartShuffle", "playNext", "enqueue", "select", "favorites", "addToPlaylist", "download", "deleteDownloads"),
            surface.readVisibleActions(prefs).map(ToolbarAction::id),
        )
        prefs.edit().putString(surface.orderKey, """["download","enqueue","shuffle"]""")
            .putBoolean(surface.visibilityKey(ToolbarAction.DOWNLOAD), false).apply()
        assertEquals(
            listOf("follow", "enqueue", "shuffle", "search", "locate", "smartShuffle", "playNext", "select", "favorites", "addToPlaylist", "deleteDownloads"),
            surface.readVisibleActions(prefs).map(ToolbarAction::id),
        )
    }

    @Test fun `top controls hidden by theme are unavailable in the editor`() {
        val surface = ToolbarSurface.PLAYER_TOP
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("player-top-theme-controls", Context.MODE_PRIVATE)
        val menu = surface.visibilityKey(ToolbarAction.MENU)
        val close = surface.visibilityKey(ToolbarAction.COLLAPSE_PLAYER)
        prefs.edit().putBoolean(menu, false).putBoolean(close, false).commit()
        assertEquals(surface.actions, surface.readVisibleActions(prefs))
        assertEquals(setOf(ToolbarAction.MENU, ToolbarAction.COLLAPSE_PLAYER), surface.locked)
        val appearance = encodeThemeAppearance(prefs.all, emptyMap<String, Any>(), schemaVersion = ThemeAppearanceV2)
        assertFalse(parseThemeAppearance(appearance).values.any { menu in it.plain || close in it.plain })
        val collapse = ToolbarAction.COLLAPSE_PLAYER.id
        val menuAction = ToolbarAction.MENU.id
        assertEquals(collapse, visibleTopAction(collapse, showTopActionsBar = true, showMenu = false))
        assertEquals(menuAction, visibleTopAction(menuAction, showTopActionsBar = true, showMenu = true))
        assertEquals(null, visibleTopAction(menuAction, showTopActionsBar = true, showMenu = false))
        assertEquals(null, visibleTopAction(menuAction, showTopActionsBar = false, showMenu = true))
        assertEquals(null, visibleTopAction(collapse, showTopActionsBar = false, showMenu = true))
    }

    @Test fun `toolbar search routes labels to the right dialog and artist tab`() {
        val context = RuntimeEnvironment.getApplication()
        val podcast = searchSettingsEntries(context, context.getString(R.string.settings_toolbar_online_podcast))
        assertTrue(podcast.any { it.id == "ui.toolbar.podcast" })
        val audioVideo = searchSettingsEntries(context, context.getString(R.string.settings_toolbar_audio_video))
        assertTrue(audioVideo.any { it.nestedDestination?.itemId == "top.action.audioVideo" })
        val playlist = searchSettingsEntries(context, context.getString(R.string.playlist_action_add))
        val artistOptions = playlist.filter { it.nestedDestination?.openerId == "ui.toolbar.artist_details" }
        assertEquals(setOf(0, 1, 2), artistOptions.mapNotNull { it.nestedDestination?.tabIndex }.toSet())
    }

    @Test fun `reset restores the current artist home and details defaults`() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("toolbar-reset", Context.MODE_PRIVATE)
        val context = ThemePreviewContext(app, prefs)
        val home = HomeArtistsToolbarSettingsDialog.portableLists().getValue("all")
        val surface = ToolbarSurface.ARTIST_DEVICE
        val queueKey = ToolbarSurface.QUEUE.orderKey
        val legacyPlayerKey = ToolbarSurface.PLAYER_TOP.orderKey
        prefs.edit().putString(home.orderKey, """["search","sort"]""")
            .putString(queueKey, """["shuffle"]""")
            .putString(legacyPlayerKey, """["menu"]""")
            .putString(surface.orderKey, """["enqueue","select"]""")
            .putBoolean(surface.visibilityKey(ToolbarAction.ADD_TO_PLAYLIST), false).commit()

        HomeArtistsToolbarSettingsDialog.reset(context)
        resetInterfaceToolbarSettings(context)
        assertEquals(org.json.JSONArray(home.ids).toString(), prefs.getString(home.orderKey, null))
        assertEquals(surface.actions, surface.readVisibleActions(prefs))
        assertEquals("""["shuffle"]""", prefs.getString(queueKey, null))
        assertEquals("""["menu"]""", prefs.getString(legacyPlayerKey, null))
    }
}
