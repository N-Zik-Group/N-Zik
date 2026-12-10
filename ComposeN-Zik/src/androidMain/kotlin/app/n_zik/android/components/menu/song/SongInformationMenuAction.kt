package app.n_zik.android.components.menu.song

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.navigation.NavController
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.tab.toolbar.Clickable
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.ui.screens.info.informationPlaybackAction
import app.n_zik.android.ui.screens.info.VideoOrSongInfoScreen
import app.n_zik.android.R
import app.n_zik.android.components.song.TrackAlbumLink

@Composable
internal fun rememberSongInformationMenuAction(
    song: () -> Song,
    albumLink: () -> TrackAlbumLink?,
    navController: NavController,
    source: MediaItem?,
    menuState: MenuState,
    requiresMatching: Boolean,
    mediaItemForPlayback: () -> MediaItem,
): MenuIcon = remember {
    object : MenuIcon, Descriptive, Clickable {
        override val iconId: Int = R.drawable.information
        override val messageId: Int = R.string.common_information_title
        @get:Composable
        override val menuIconTitle: String get() = stringResource(messageId)

        override fun onShortClick() {
            menuState.display {
                val song = song()
                val resolvedAlbum = albumLink()
                VideoOrSongInfoScreen(
                    videoId = song.id,
                    songTitle = song.title,
                    songArtist = song.artistsText ?: "",
                    songThumbnailUrl = song.thumbnailUrl ?: "",
                    albumId = resolvedAlbum?.album?.id.orEmpty(),
                    albumTitle = resolvedAlbum?.album?.title.orEmpty(),
                    navController = navController,
                    source = source,
                    onNavigateUp = { menuState.pop() },
                    onClose = { menuState.hide() },
                    onPlay = if (requiresMatching) null else informationPlaybackAction { mediaItemForPlayback() }
                )
            }
        }
        override fun onLongClick() {}
    }
}
