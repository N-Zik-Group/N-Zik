@file:JvmName("PlaylistSongListKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.playlists.screen.tracks

import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.data.youtube.playlist.hasCompleteTracks
import app.n_zik.innertube.requests.playlist.PlaylistPage

internal fun PlaylistPage?.shouldShowEmptyTracks(visibleRows: Int, loading: Boolean): Boolean =
    this != null && !loading && hasCompleteTracks && continuation == null && visibleRows == 0

internal fun PlaylistSwipeAction.withQueueAvailability(available: Boolean): PlaylistSwipeAction =
    if (!available && (this == PlaylistSwipeAction.PlayNext || this == PlaylistSwipeAction.Enqueue)) {
        PlaylistSwipeAction.NoAction
    } else this
