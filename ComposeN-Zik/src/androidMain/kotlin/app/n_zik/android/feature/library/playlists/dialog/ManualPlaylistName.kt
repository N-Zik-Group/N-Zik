package app.n_zik.android.feature.library.playlists.dialog

import androidx.annotation.StringRes
import app.n_zik.android.R
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.rewind.data.RewindPlaylists

/** Rejects user-entered names that would be interpreted as playlist metadata. */
@StringRes
internal fun manualPlaylistNameError(name: String): Int? {
    if (RewindPlaylists.isReservedName(name)) return R.string.playlist_name_reserved
    // Library filters also recognize mixed-case prefixes such as "Pinned:".
    val normalized = name.trim().lowercase()
    return R.string.playlist_name_reserved_prefix.takeIf { cleanPrefix(normalized) != normalized }
}
