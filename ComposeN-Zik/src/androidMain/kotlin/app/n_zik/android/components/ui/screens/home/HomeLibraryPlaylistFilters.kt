package app.n_zik.android.components.ui.screens.home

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
import app.n_zik.android.components.dialog.settings.libraryPlaylistChipOrder
import app.n_zik.android.enums.PlaylistsType

@Composable
internal fun rememberHomeLibraryPlaylistChips(
    homePlaylistsOrderPref: String,
    showOnDevice: Boolean,
    showYtPlaylists: Boolean,
    showPinnedPlaylists: Boolean,
    showRewind: Boolean,
): List<Pair<PlaylistsType, String>> {
    // Imports can supply YouTube playlists even when live sync is off.
    val toggleMap = mapOf(
        "on_device" to showOnDevice,
        "yt_playlists" to showYtPlaylists,
        "pinned_playlists" to showPinnedPlaylists,
        "rewind" to showRewind
    )
    val typeMap = mapOf(
        "on_device" to PlaylistsType.OnDevice,
        "yt_playlists" to PlaylistsType.YTPlaylist,
        "pinned_playlists" to PlaylistsType.PinnedPlaylist,
        "rewind" to PlaylistsType.MonthlyPlaylist
    )
    val allLabel = stringResource(R.string.common_option_all)
    val ytLabel = stringResource(R.string.library_youtube_playlists_label)
    val pinnedLabel = stringResource(R.string.playlist_pinned_title)
    val rewindLabel = stringResource(R.string.rewind_title)
    val onDeviceLabel = stringResource(R.string.library_on_device_title)
    val labelMap = mapOf(
        "on_device" to onDeviceLabel,
        "yt_playlists" to ytLabel,
        "pinned_playlists" to pinnedLabel,
        "rewind" to rewindLabel
    )
    return remember(showOnDevice, onDeviceLabel, showPinnedPlaylists, showRewind, showYtPlaylists, homePlaylistsOrderPref, allLabel, ytLabel, pinnedLabel, rewindLabel) {
        val order = libraryPlaylistChipOrder(homePlaylistsOrderPref)
        val result = mutableListOf<Pair<PlaylistsType, String>>()
        result.add(PlaylistsType.Playlist to allLabel)
        for (id in order) {
            if (id == "all") continue
            if (toggleMap[id] == true) {
                val type = typeMap[id] ?: continue
                val label = labelMap[id] ?: continue
                result.add(type to label)
            }
        }
        result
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
