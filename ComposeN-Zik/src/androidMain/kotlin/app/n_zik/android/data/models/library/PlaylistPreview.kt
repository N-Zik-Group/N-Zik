package app.n_zik.android.data.models.library

import androidx.compose.runtime.Immutable
import androidx.room.Embedded

import app.n_zik.android.models.Playlist

@Immutable
data class PlaylistPreview(
    @Embedded val playlist: Playlist,
    val songCount: Int
)
