package app.n_zik.android.feature.library.songs.menu

import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog

/** Positions in each remote menu's action list, shared by its list and grid. */
internal enum class TrackMenuSections(
    val queue: IntRange,
    val metadata: IntRange,
    private val navigationStart: Int,
) {
    Song(5..6, 1..3, 9),
    Video(5..6, 1..3, 10),
    Player(6..7, 2..4, 13);

    fun navigation(size: Int, showLastFm: Boolean): IntRange =
        navigationStart until if (showLastFm) size - 2 else size

    fun isNavigation(button: Button): Boolean {
        if (this != Player && (button is ChangeAlbumBrowseIdDialog || button is ChangeArtistBrowseIdDialog)) return false
        if (this != Video && (button is DeleteSongDialog || button is ExportCacheDialog)) return false
        return this != Song || button !is UpdateSongDialog
    }
}
