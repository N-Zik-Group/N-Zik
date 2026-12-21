package app.n_zik.android.feature.settings.dialog.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.feature.library.options.PlaylistSortBy

class HomeOnDeviceSettingsTest {
    @Test
    fun onDeviceToolbarsExposeLocalActions() {
        val toolbars = listOf(
            HomeAlbumsToolbarSettingsDialog.searchOptions(),
            HomeArtistsToolbarSettingsDialog.searchOptions(),
            HomeLibraryToolbarSettingsDialog.searchOptions(),
        )
        toolbars.forEach { options ->
            val ids = onDeviceOptions(options)
            assertFalse("dev_sync" in ids)
            assertFalse("dev_export_dialog" in ids)
            assertFalse("dev_import_menu" in ids)
            assertTrue("dev_sort" in ids)
            assertTrue("dev_search" in ids)
        }
    }

    @Test
    fun onDeviceSortSettingsUseTheRuntimeSortIds() {
        assertEquals(
            AlbumSortBy.entries.filterNot { it == AlbumSortBy.OnDevice || it == AlbumSortBy.LastPlayed }.map { "alb_dev_${it.name}" }.toSet(),
            onDeviceOptions(HomeAlbumsSortSettingsDialog.searchOptions()),
        )
        assertEquals(
            ArtistSortBy.entries.filterNot { it == ArtistSortBy.OnDevice || it == ArtistSortBy.LastPlayed }.map { "art_dev_${it.name}" }.toSet(),
            onDeviceOptions(HomeArtistsSortSettingsDialog.searchOptions()),
        )
        assertEquals(
            PlaylistSortBy.entries.filterNot { it == PlaylistSortBy.OnDevice || it == PlaylistSortBy.LastPlayed }.map { "lib_dev_${it.name}" }.toSet(),
            onDeviceOptions(HomeLibrarySortSettingsDialog.searchOptions()),
        )
    }

    private fun onDeviceOptions(options: List<SettingsNestedOption>): Set<String> =
        options.filter { it.sectionTitleRes == R.string.library_on_device_title }
            .mapTo(mutableSetOf()) { it.itemId }
}
