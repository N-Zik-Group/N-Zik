package app.n_zik.android.components.ui.screens.home.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.home.libraryPlaylistChipOrder
import app.n_zik.android.components.ui.screens.home.header.GlassHomeChips
import app.n_zik.android.enums.library.PlaylistsType

@Composable
internal fun rememberHomeLibraryPlaylistChips(
    homePlaylistsOrderPref: String,
    showOnDevice: Boolean,
    showYtPlaylists: Boolean,
    showHistoryPlaylists: Boolean,
    showPinnedPlaylists: Boolean,
    showRewind: Boolean,
): List<Pair<PlaylistsType, String>> {
    // Imports can supply YouTube playlists even when live sync is off.
    val order = remember(homePlaylistsOrderPref) { libraryPlaylistChipOrder(homePlaylistsOrderPref) }
    return buildList {
        for (id in order) {
            when (id) {
                "all" -> add(PlaylistsType.Playlist to stringResource(R.string.common_option_all))
                "history" -> if (showHistoryPlaylists) add(PlaylistsType.History to stringResource(R.string.library_history_title))
                "on_device" -> if (showOnDevice) add(PlaylistsType.OnDevice to stringResource(R.string.library_on_device_title))
                "yt_playlists" -> if (showYtPlaylists) add(PlaylistsType.YTPlaylist to stringResource(R.string.library_youtube_playlists_label))
                "pinned_playlists" -> if (showPinnedPlaylists) add(PlaylistsType.PinnedPlaylist to stringResource(R.string.playlist_pinned_title))
                "rewind" -> if (showRewind) add(PlaylistsType.MonthlyPlaylist to stringResource(R.string.rewind_title))
            }
        }
    }
}

@Composable
internal fun HomeLibraryPlaylistFilters(
    chips: List<Pair<PlaylistsType, String>>,
    selected: PlaylistsType,
    onSelectionChange: (PlaylistsType) -> Unit,
    subfilterKind: () -> HomeLibrarySubfilter?,
    subfilterContent: @Composable (HomeLibrarySubfilter) -> Unit,
) {
    Column {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
        ) {
            Box {
                GlassHomeChips(
                    contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
                    chips = chips,
                    currentValue = selected,
                    onValueUpdate = onSelectionChange,
                    modifier = Modifier
                )
            }
        }
        HomeLibrarySubfilterRow(subfilterKind(), content = subfilterContent)
    }
}
