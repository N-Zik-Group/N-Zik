package app.n_zik.android.feature.library.albums.menu

import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.menu.entries.forEachMenuButton

class AlbumMenuSectionsTest {
    @Test
    fun `online management moves the trailing actions before navigation`() {
        val actions = List(10) { mockk<Button>() }
        val sections = AlbumMenuSections(actions, device = false, trailingManagementActions = 2)
        val order = buildList<Button> {
            for (range in listOf(sections.playback, sections.management, sections.additionalManagement, sections.navigation)) {
                actions.forEachMenuButton(range, sections::include) { add(it) }
            }
        }
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 8, 9, 6, 7).map { actions[it] }, order)
        assertTrue(sections.hasNavigation)
    }

    @Test
    fun `device albums show navigation only for icons beyond the first six actions`() {
        val actions = List(7) { mockk<Button>() }
        val hidden = AlbumMenuSections(actions, device = true, trailingManagementActions = 2)
        assertFalse(hidden.hasNavigation)
        assertFalse(hidden.include(actions.last()))
        val visible = AlbumMenuSections(actions + mockk<MenuIcon>(), device = true, trailingManagementActions = 2)
        assertTrue(visible.hasNavigation)
        assertTrue(visible.additionalManagement.isEmpty())
        assertEquals(6..7, visible.navigation)
    }
}
