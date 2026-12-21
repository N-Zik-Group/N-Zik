package app.n_zik.android.feature.player.menu

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.menu.actions.OpenCollectionMenuAction
import app.n_zik.android.feature.library.songs.menu.unlinkedTrackMenuArtistNames
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.songs.components.GoToArtist
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.core.media.splitArtistNames

@UnstableApi
internal fun playerItemMenuButtons(
    song: Song,
    mediaItem: MediaItem,
    menuArtists: List<Info>,
    navController: NavController,
    menuState: MenuState,
    onClosePlayer: () -> Unit,
    showLastFmSection: Boolean,
    infoButton: Button,
    refreshAudioWavesButton: Button,
    editMetadata: Button,
    equalizerButton: Button,
    sleepTimerButton: Button,
    addToFavorite: Button,
    addToPlaylist: Button,
    startRadio: Button,
    goToAlbumObj: Button,
    goToArtistObj: GoToArtist,
    exportCacheDialog: Button,
    renameSong: Button,
    changeAuthor: Button,
    changeCover: Button,
    updateDialog: Button,
    changeAlbumId: Button,
    changeArtistId: Button,
    listenOnButton: Button?,
    deleteSongDialog: Button,
    lastFmLoveButton: Button,
    lastFmUnloveButton: Button,
): List<Button> = buildList<Button> {
    add(infoButton)
    add(refreshAudioWavesButton)

    if (song.isLocal) {
        add(editMetadata)
        add(equalizerButton)
        add(sleepTimerButton)
        add(addToFavorite)
        add(addToPlaylist)
        add(startRadio)

        add(goToAlbumObj)
        if (menuArtists.isEmpty()) {
            goToArtistObj.takeIf { it.isEnabled }?.let(::add)
        } else {
            menuArtists.forEach { artist ->
                add(GoToArtist(navController, song, menuState, artistName = artist.name, artistId = artist.id, onNavigate = onClosePlayer))
            }
        }

        add(exportCacheDialog)
    } else {
        add(renameSong)
        add(changeAuthor)
        add(changeCover)
        add(startRadio)
        add(equalizerButton)
        add(sleepTimerButton)
        add(addToFavorite)
        add(addToPlaylist)
        add(updateDialog)

        add(changeAlbumId)
        add(changeArtistId)

        val podcastBrowseId = mediaItem.podcastBrowseId
        if (podcastBrowseId == null) {
            add(goToAlbumObj)
        } else {
            add(OpenCollectionMenuAction(
                navController, menuState, podcastBrowseId, R.drawable.podcast, onNavigate = onClosePlayer,
            ))
        }

        if (menuArtists.isEmpty()) {
            val artistNames = song.artistsText
                .splitArtistNames()

            if (artistNames.size <= 1) {
                goToArtistObj.takeIf { it.isEnabled }?.let(::add)
            } else {
                unlinkedTrackMenuArtistNames(artistNames).forEach { artistName ->
                    add(GoToArtist(navController, song, menuState, artistName = artistName, onNavigate = onClosePlayer))
                }
            }
        } else {
            menuArtists.forEach { artist ->
                add(GoToArtist(navController, song, menuState, artistName = artist.name, artistId = artist.id, onNavigate = onClosePlayer))
            }
        }

        listenOnButton?.let(::add)
        add(deleteSongDialog)
        add(exportCacheDialog)

        if (showLastFmSection) {
            add(lastFmLoveButton)
            add(lastFmUnloveButton)
        }
    }
}
