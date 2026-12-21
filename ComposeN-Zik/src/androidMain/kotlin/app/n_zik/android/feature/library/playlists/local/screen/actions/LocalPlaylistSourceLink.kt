package app.n_zik.android.feature.library.playlists.local.screen.actions

import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.uri.ExternalUris

internal fun localPlaylistSourceLink(browseId: String?): String? {
    val source = browseId?.removePrefix(MODIFIED_PREFIX) ?: return null
    return when (playlistLinkKind(source)) {
        PlaylistLinkKind.YouTubePodcast -> ExternalUris.youtubeMusicPodcast(source)
        PlaylistLinkKind.YouTubePlaylist -> ExternalUris.youtubePlaylist(source.removePrefix("VL"))
        PlaylistLinkKind.Local -> null
    }
}
