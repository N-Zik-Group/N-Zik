package app.n_zik.android.feature.library.songs.menu

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.menu.entries.forEachMenuButton
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog

class TrackMenuSectionsTest {
    @Test
    fun `queue and metadata retain their offsets relative to the waveform and radio`() {
        assertEquals(5..6, TrackMenuSections.Song.queue)
        assertEquals(5..6, TrackMenuSections.Video.queue)
        assertEquals(6..7, TrackMenuSections.Player.queue)
        assertEquals(1..3, TrackMenuSections.Song.metadata)
        assertEquals(1..3, TrackMenuSections.Video.metadata)
        assertEquals(2..4, TrackMenuSections.Player.metadata)
    }

    @Test
    fun `navigation reserves the final two slots only with Last fm`() {
        assertEquals(9..12, TrackMenuSections.Song.navigation(15, true))
        assertEquals(10..14, TrackMenuSections.Video.navigation(15, false))
        assertEquals(13..14, TrackMenuSections.Player.navigation(17, true))
        assertTrue(TrackMenuSections.Player.navigation(12, false).isEmpty())
    }

    @Test
    fun `navigation skips only dialogs already rendered by each menu and ignores missing slots`() {
        val album = mockk<ChangeAlbumBrowseIdDialog>()
        val delete = mockk<DeleteSongDialog>()
        val update = mockk<UpdateSongDialog>()
        val link = mockk<Button>()
        val actions = listOf<Button>(album, delete, update, link)
        fun navigation(sections: TrackMenuSections) = buildList<Button> {
            actions.forEachMenuButton(-1..5, sections::isNavigation) { add(it) }
        }
        assertEquals(listOf(link), navigation(TrackMenuSections.Song))
        assertEquals(listOf(delete, update, link), navigation(TrackMenuSections.Video))
        assertEquals(listOf(album, update, link), navigation(TrackMenuSections.Player))
    }

    @Test
    fun `local grid skips hidden favorites and non icons but preserves the playlist position`() {
        val favorite = mockk<LikeComponent>()
        val playlist = mockk<MenuIcon>()
        val actions = listOf<Button>(mockk<Button>(), favorite, playlist)
        fun visible() = buildList<Button> {
            actions.forEachMenuButton(actions.indices, ::visibleLocalGridAction) { add(it) }
        }
        every { favorite.isMenuVisible } returns false
        assertEquals(listOf(playlist), visible())
        every { favorite.isMenuVisible } returns true
        assertEquals(listOf(favorite, playlist), visible())
    }
}
