@file:JvmName("PlaylistSongListKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.playlists.screen.tracks

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.data.youtube.playlist.hasCompleteTracks
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.innertube.requests.playlist.PlaylistPage

@Composable
internal fun DisabledPlaylistAction(icon: Int) {
    HeaderIconButton(
        icon = icon,
        color = colorPalette().textDisabled,
        enabled = false,
        iconSize = if (icon == R.drawable.search_circle) 24.dp else 20.dp,
        modifier = Modifier.padding(horizontal = 5.dp),
        onClick = {},
    )
}

internal fun PlaylistPage?.shouldShowEmptyTracks(visibleRows: Int, loading: Boolean): Boolean =
    this != null && !loading && hasCompleteTracks && continuation == null && visibleRows == 0

internal fun PlaylistSwipeAction.withQueueAvailability(available: Boolean): PlaylistSwipeAction =
    if (!available && (this == PlaylistSwipeAction.PlayNext || this == PlaylistSwipeAction.Enqueue)) {
        PlaylistSwipeAction.NoAction
    } else this
