package app.n_zik.android.ui.screens.localplaylist.actions

import app.n_zik.android.core.database.PlaylistLinkKind
import app.n_zik.android.core.database.playlistLinkKind
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.utils.ExternalUris

internal fun localPlaylistSourceLink(browseId: String?): String? {
    val source = browseId?.removePrefix(MODIFIED_PREFIX) ?: return null
    return when (playlistLinkKind(source)) {
        PlaylistLinkKind.YouTubePodcast -> ExternalUris.youtubeMusicPodcast(source)
        PlaylistLinkKind.YouTubePlaylist -> ExternalUris.youtubePlaylist(source.removePrefix("VL"))
        PlaylistLinkKind.Local -> null
    }
}
