package app.n_zik.android.feature.settings.dialog.home

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.data.settings.showHistoryPlaylistsKey

class HomeLibraryHistorySettingsTest {
    @Test
    fun `history has independent controls and cannot change playlist positions`() {
        assertEquals(showHistoryPlaylistsKey, playlistsThemeToggleKeys["history"])
        val toolbars = HomeLibraryToolbarSettingsDialog.portableLists()
        val history = toolbars.getValue("history")
        val all = toolbars.getValue("all")
        assertNotEquals(all.orderKey, history.orderKey)
        assertNotEquals(all.visibilityPrefix, history.visibilityPrefix)
        assertEquals(all.ids - "position_lock", history.ids)

        val menus = HomeLibrarySortSettingsDialog.portableLists()
        val menu = menus.getValue("lib_history")
        assertNotEquals(menus.getValue("lib_pl").orderKey, menu.orderKey)
        assertNotEquals(menus.getValue("lib_pl").visibilityPrefix, menu.visibilityPrefix)
        assertEquals(PlaylistSortBy.LastPlayed.name, menu.ids.first())
        assertFalse(PlaylistSortBy.Custom.name in menu.ids)
    }
}
