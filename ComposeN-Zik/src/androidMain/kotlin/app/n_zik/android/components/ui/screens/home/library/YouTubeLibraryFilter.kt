package app.n_zik.android.components.ui.screens.home.library

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.menu.entries.SelectionMenu
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.ui.screens.home.header.GlassHomeFilterChip
import app.n_zik.android.core.database.PlaylistLinkKind
import app.n_zik.android.core.database.playlistLinkKind
import app.n_zik.android.models.Playlist

internal const val YOUTUBE_LIBRARY_FILTER_KEY = "youtubeLibraryContentFilter"

internal enum class YouTubeLibraryFilter(val labelRes: Int, val iconRes: Int) {
    All(R.string.common_option_all, R.drawable.ytmusic),
    Playlists(R.string.library_playlists_title, R.drawable.playlist),
    Podcasts(R.string.podcast_title, R.drawable.podcast),
}

/** The YouTube library groups saved content by source, independently of account sync flags. */
internal fun matchesYouTubeLibraryFilter(playlist: Playlist, filter: YouTubeLibraryFilter): Boolean =
    when (playlistLinkKind(playlist.browseId)) {
        PlaylistLinkKind.Local -> false
        PlaylistLinkKind.YouTubePlaylist -> filter != YouTubeLibraryFilter.Podcasts
        PlaylistLinkKind.YouTubePodcast -> filter != YouTubeLibraryFilter.Playlists
    }

@Composable
internal fun YouTubeLibraryFilterChip(
    selected: YouTubeLibraryFilter,
    onSelected: (YouTubeLibraryFilter) -> Unit,
) {
    val menuState = LocalMenuState.current
    GlassHomeFilterChip(
        selected = true,
        label = { Text(stringResource(selected.labelRes)) },
        onClick = {
            menuState.display {
                SelectionMenu(
                    title = stringResource(R.string.library_filter_by_title),
                    choices = YouTubeLibraryFilter.entries,
                    selectedChoice = selected,
                    label = { stringResource(it.labelRes) },
                    icon = { it.iconRes },
                    onSelected = { filter ->
                        menuState.pop()
                        onSelected(filter)
                    },
                )
            }
        },
    )
}
