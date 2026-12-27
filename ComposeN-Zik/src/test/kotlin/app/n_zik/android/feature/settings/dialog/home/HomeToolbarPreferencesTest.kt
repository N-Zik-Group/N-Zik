package app.n_zik.android.feature.settings.dialog.home

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import app.n_zik.android.feature.settings.components.appearance.preview.format.PortableControlList
import app.n_zik.android.feature.library.options.BuiltInPlaylist

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class HomeToolbarPreferencesTest {
    private val prefs = RuntimeEnvironment.getApplication()
        .getSharedPreferences("home-toolbar-order-test", Context.MODE_PRIVATE)
    private val lists = listOf(
        HomeArtistsToolbarSettingsDialog.portableLists().getValue("favs"),
        HomeAlbumsToolbarSettingsDialog.portableLists().getValue("dev"),
        HomeLibraryToolbarSettingsDialog.portableLists().getValue("yt"),
    )

    @Test
    fun `album and artist dialogs keep distinct keys and open state`() {
        val albums = HomeAlbumsToolbarSettingsDialog
        val artists = HomeArtistsToolbarSettingsDialog
        for (prefix in listOf("all", "dev", "favs", "disliked", "history")) {
            val album = albums.portableLists().getValue(prefix)
            val artist = artists.portableLists().getValue(prefix)
            assertEquals("${prefix}_alb_shuffle", album.visibilityKey("shuffle"))
            assertEquals("${prefix}_art_shuffle", artist.visibilityKey("shuffle"))
            assertFalse(album.orderKey == artist.orderKey)
        }
        val playlists = HomeLibraryToolbarSettingsDialog.portableLists()
        assertEquals("all_lib_import_menu", playlists.getValue("all").visibilityKey("import_menu"))
        assertTrue("delete_playlists" in playlists.getValue("all").ids)
        assertFalse("randomizer" in playlists.getValue("all").ids)
        assertFalse("position_lock" in playlists.getValue("history").ids)
        albums.isActive = true
        try {
            assertFalse(artists.isActive)
        } finally {
            albums.isActive = false
        }
    }

    @Test
    fun `collection sort editors keep first occurrences and append missing choices`() {
        val dialogs = listOf(HomeAlbumsSortSettingsDialog, HomeArtistsSortSettingsDialog, HomeLibrarySortSettingsDialog)
        val keys = mutableSetOf<String>()
        for (dialog in dialogs) {
            for ((prefix, menu) in dialog.portableLists()) {
                assertTrue(keys.add(menu.orderKey))
                assertEquals("${prefix}_sort_", menu.visibilityPrefix)
                assertEquals(menu.ids, dialog.menuIds(menu.orderKey))
                assertEquals(menu.ids, dialog.parseOrder("[", menu.ids))
                assertEquals(menu.ids, dialog.parseOrder("[]", menu.ids))
                val last = menu.ids.last()
                val saved = """["$last","unknown","$last"]"""
                assertEquals(listOf(last) + menu.ids.dropLast(1), dialog.parseOrder(saved, menu.ids))
            }
        }
        assertEquals(16, keys.size)
    }

    @Test fun unknownDislikeModeFallsBackWithoutOverwritingTheSavedPreference() {
        fun enabled() = homeChipToggles(prefs, listOf("disliked"), emptyMap(), "mode").getValue("disliked")
        prefs.edit().putString("mode", "Disabled").apply()
        assertFalse(enabled())
        prefs.edit().putString("mode", "unknown").apply()
        assertTrue(enabled())
        assertEquals("unknown", prefs.getString("mode", null))
    }

    @Test fun legacyPlaylistChipOrderKeepsAllFirstAndPreservesTheOtherChips() {
        val saved = """["on_device","yt_playlists","all","on_device","unknown"]"""
        assertEquals(
            listOf("all", "on_device", "yt_playlists", "pinned_playlists", "rewind", "history"),
            libraryPlaylistChipOrder(saved),
        )
        assertEquals(playlistsDefaultOrder, libraryPlaylistChipOrder("invalid"))
    }

    @Test fun legacySyncIdRemainsPortableWhenItIsNotAvailableInTheAllEditor() {
        val syncId = "sync_ytm_likes"
        val dialog = HomeSongsToolbarSettingsDialog
        assertTrue(syncId in dialog.portableLists().getValue("all").ids)
        assertFalse(syncId in dialog.tabAvailableIds.getValue(BuiltInPlaylist.All))
        assertTrue(syncId in dialog.tabAvailableIds.getValue(BuiltInPlaylist.Favorites))
    }

    @Test fun positionLockIsOnlyAvailableWhereTheSortSupportsCustomOrder() {
        val positionLock = "position_lock"
        val albums = HomeAlbumsToolbarSettingsDialog
        val artists = HomeArtistsToolbarSettingsDialog
        val library = HomeLibraryToolbarSettingsDialog
        val songs = HomeSongsToolbarSettingsDialog

        val expected = listOf("all_position_lock", "dev_position_lock")
        assertEquals(expected + "history_position_lock", albums.searchOptions().map { it.itemId }.filter { it.endsWith("_$positionLock") })
        assertEquals(expected + "history_position_lock", artists.searchOptions().map { it.itemId }.filter { it.endsWith("_$positionLock") })
        assertEquals(expected, library.searchOptions().map { it.itemId }.filter { it.endsWith("_$positionLock") })
        assertFalse(positionLock in songs.tabAvailableIds.getValue(BuiltInPlaylist.OnDevice))

        assertTrue(positionLock in albums.portableLists().getValue("favs").ids)
        assertTrue(positionLock in artists.portableLists().getValue("disliked").ids)
        assertTrue(positionLock in library.portableLists().getValue("yt").ids)
        assertTrue(positionLock in songs.portableLists().getValue("dev").ids)
    }

    @Test fun smartShuffleKeepsItsPortableIdButIsUnavailableOnDevice() {
        val smartShuffle = "smart_shuffle"
        val dialog = HomeSongsToolbarSettingsDialog

        assertFalse(smartShuffle in dialog.tabAvailableIds.getValue(BuiltInPlaylist.OnDevice))
        assertTrue(smartShuffle in dialog.tabAvailableIds.getValue(BuiltInPlaylist.All))
        assertTrue(smartShuffle in dialog.tabAvailableIds.getValue(BuiltInPlaylist.History))
        assertTrue(smartShuffle in dialog.portableLists().getValue("dev").ids)
    }

    @Test fun explicitVisibilityAppliesWithoutASavedOrder() {
        lists.forEach { list ->
            prefs.edit().putBoolean(list.visibilityKey("shuffle"), false)
                .putBoolean(list.visibilityKey("sort"), false).commit()

            val resolved = list.readHomeToolbar(prefs)
            assertEquals(list.ids, resolved.order)
            assertEquals(list.ids - "shuffle", resolved.visibleIds)
        }
    }

    @Test fun legacyOmissionsSurviveUntilAnExplicitToggleOverridesThem() {
        lists.forEach { list ->
            prefs.edit().putString(list.orderKey, """["enqueue","sort","search"]""")
                .putBoolean(list.visibilityKey("search"), false)
                .putBoolean(list.visibilityKey("shuffle"), true).commit()

            val resolved = list.readHomeToolbar(prefs)
            assertEquals(listOf("enqueue", "sort", "search"), resolved.order.take(3))
            assertEquals(list.ids.toSet(), resolved.order.toSet())
            assertEquals(listOf("enqueue", "sort"), resolved.visibleIds.take(2))
            assertTrue("shuffle" in resolved.visibleIds)
            assertFalse("search" in resolved.visibleIds)
            assertFalse("add_to_playlist" in resolved.visibleIds)
        }
    }

    @Test fun fullSavedOrderKeepsHiddenButtonsInPlaceWhenVisibilityChanges() {
        lists.forEach { list ->
            val order = list.ids.reversed()
            val shuffleKey = list.visibilityKey("shuffle")
            prefs.edit().putString(list.orderKey, org.json.JSONArray(order).toString())
                .putBoolean(shuffleKey, false).commit()

            val resolved = list.readHomeToolbar(prefs)
            assertEquals(order, resolved.order)
            assertEquals(order - "shuffle", resolved.visibleIds)

            prefs.edit().putBoolean(shuffleKey, true).commit()
            assertEquals(order, list.readHomeToolbar(prefs).visibleIds)
        }
    }

    private fun PortableControlList.visibilityKey(id: String) = visibilityPrefix + id + visibilitySuffix

    @Test
    fun legacySizeBecomesDisplayAndPreservesAnExplicitPosition() {
        for (list in lists) {
            val saved = "[\"search\",\"item_size\",\"sort\"]"
            val migrated = list.readHomeToolbar(mapOf(list.orderKey to saved))
            assertEquals(listOf("search", "display", "sort"), migrated.order.take(3))
            assertTrue("display" in migrated.visibleIds)
            assertFalse("item_size" in migrated.order)
            val legacy = mapOf(list.visibilityKey("item_size") to false)
            assertFalse("display" in list.readHomeToolbar(legacy).visibleIds)
            assertTrue("display" in list.readHomeToolbar(legacy + (list.visibilityKey("display") to true)).visibleIds)
            val hidden = list.readHomeToolbar(mapOf(
                list.orderKey to saved, list.visibilityKey("display") to false,
            ))
            assertFalse("display" in hidden.visibleIds)
            assertEquals(migrated.order, hidden.order)
            assertFalse("item_size" in hidden.order)
            val both = """["item_size","sort","display","search"]"""
            val upgraded = list.readHomeToolbar(mapOf(list.orderKey to both))
            assertEquals(listOf("sort", "display", "search"), upgraded.order.take(3))
            assertEquals(1, upgraded.order.count { it == "display" })
        }
    }

    @Test
    fun everySongTabOffersOneDisplayActionIncludingDeviceFolders() {
        for (ids in HomeSongsToolbarSettingsDialog.tabAvailableIds.values) {
            assertTrue("display" in ids)
            assertFalse("item_size" in ids)
            val upgraded = songToolbarOrder("""["item_size","search"]""", ids)
            assertEquals(listOf("display", "search"), upgraded.take(2))
            assertEquals(ids.toSet(), upgraded.toSet())
            assertEquals(ids.size, upgraded.size)
        }
        assertEquals(BuiltInPlaylist.entries.toSet(), HomeSongsToolbarSettingsDialog.tabAvailableIds.keys)
    }

}
