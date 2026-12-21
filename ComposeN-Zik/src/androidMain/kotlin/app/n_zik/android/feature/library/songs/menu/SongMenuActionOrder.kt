package app.n_zik.android.feature.library.songs.menu

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.menu.actions.OpenCollectionMenuAction
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.songs.components.GoToArtist
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.integration.lastfm.LastFmActions
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.splitArtistNames

internal fun songMenuActionOrder(
    song: Song,
    currentSong: () -> Song,
    artists: List<Info>,
    navController: NavController,
    menuState: MenuState,
    podcastBrowseId: String?,
    showLastFmSection: Boolean,
    infoButton: Button,
    editMetadata: Button,
    renameSong: Button,
    changeAuthor: Button,
    changeCover: Button,
    startRadio: Button,
    playNext: Button,
    enqueue: Button,
    addToFavorite: Button,
    addToPlaylist: Button,
    goToAlbum: Button,
    goToArtistFallback: GoToArtist,
    changeAlbumId: Button,
    changeArtistId: Button,
    updateDialog: Button,
    listenOn: Button?,
    deleteSongDialog: Button,
    exportCacheDialog: Button,
): List<Button> = buildList {
    add(infoButton)
    if (song.isLocal) {
        add(editMetadata)
        add(renameSong)
        add(changeCover)
    } else {
        add(renameSong)
        add(changeAuthor)
        add(changeCover)
    }
    add(startRadio)
    add(playNext)
    add(enqueue)
    add(addToFavorite)
    add(addToPlaylist)
    if (song.isLocal) {
        add(goToAlbum)
        if (artists.isEmpty()) {
            goToArtistFallback.takeIf { it.isEnabled }?.let(::add)
        } else {
            artists.forEach { artist ->
                add(GoToArtist(navController, song, menuState, artistName = artist.name, artistId = artist.id))
            }
        }
    }
    if (!song.isLocal) {
        if (podcastBrowseId != null) {
            add(OpenCollectionMenuAction(navController, menuState, podcastBrowseId, R.drawable.podcast))
        } else {
            add(goToAlbum)
        }
        if (artists.isEmpty()) {
            // No DB data: split artistsText to create per-artist buttons
            val artistNames = song.artistsText
                .splitArtistNames()

            if (artistNames.size <= 1) {
                // Single artist - use fallback with Innertube lookup
                goToArtistFallback.takeIf { it.isEnabled }?.let(::add)
            } else {
                unlinkedTrackMenuArtistNames(artistNames).forEach { artistName ->
                    add(GoToArtist(navController, song, menuState, artistName = artistName))
                }
            }
        } else {
            artists.forEach { artist ->
                add(GoToArtist(navController, song, menuState, artistName = artist.name, artistId = artist.id))
            }
        }
        add(changeAlbumId)
        add(changeArtistId)
        add(updateDialog)
        listenOn?.let(::add)
    }
    if (!song.isLocal) {
        add(deleteSongDialog)
    }
    add(exportCacheDialog)
    if (showLastFmSection) {
        add(object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.heart
            override val messageId: Int = R.string.lastfm_love
            @get:Composable
            override val menuIconTitle: String get() = stringResource(R.string.lastfm_love)

            override fun onShortClick() {
                menuState.hide()
                val current = currentSong()
                LastFmActions.setLoveStatus(current.cleanArtistsText(), current.cleanTitle(), love = true)
            }
            override fun onLongClick() {}
        })
        add(object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.heart_dislike
            override val messageId: Int = R.string.lastfm_unlove
            @get:Composable
            override val menuIconTitle: String get() = stringResource(R.string.lastfm_unlove)

            override fun onShortClick() {
                menuState.hide()
                val current = currentSong()
                LastFmActions.setLoveStatus(current.cleanArtistsText(), current.cleanTitle(), love = false)
            }
            override fun onLongClick() {}
        })
    }
}
