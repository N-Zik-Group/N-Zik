package app.n_zik.android.feature.home.screen.songs

import app.n_zik.android.feature.library.options.BuiltInPlaylist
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
