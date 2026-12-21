package app.n_zik.android.data.database.ext

import androidx.room.Embedded
import app.n_zik.android.data.models.library.PlaylistPreview

data class PlaylistListeningStat(
    @Embedded val playlist: PlaylistPreview,
    val playTimeMs: Long
)
