package app.n_zik.android.feature.library.songs.menu

import androidx.compose.runtime.Composable

import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.library.songs.components.chooseTrackArtist
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

@Composable
internal fun rememberTrackMenuBrowseIdDialogs(
    song: Song,
    menuState: MenuState,
    initialAlbumQuery: String?,
    album: () -> Album?,
    artists: () -> List<Artist>,
): Pair<ChangeAlbumBrowseIdDialog, ChangeArtistBrowseIdDialog> {
    val metadataTrack = song.takeUnless { it.isLocal }
    val changeAlbumId = ChangeAlbumBrowseIdDialog(
        menuState = menuState,
        targetTrack = metadataTrack,
        initialQuery = initialAlbumQuery,
        getAlbum = album,
    )
    val changeArtistId = ChangeArtistBrowseIdDialog(
        menuState = menuState,
        targetTrack = metadataTrack,
    ) { chooseTrackArtist(artists(), null) }
    return changeAlbumId to changeArtistId
}
