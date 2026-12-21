package app.n_zik.android.components.ui.screens.home.songs

import app.n_zik.android.enums.library.BuiltInPlaylist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

internal fun visibleHomeSongSources(
    songs: List<Song>,
    builtInPlaylist: BuiltInPlaylist,
    includeDeviceSongs: Boolean,
) = songs.filter { song ->
    if (builtInPlaylist == BuiltInPlaylist.OnDevice) song.isLocal
    else includeDeviceSongs || !song.isLocal
}
