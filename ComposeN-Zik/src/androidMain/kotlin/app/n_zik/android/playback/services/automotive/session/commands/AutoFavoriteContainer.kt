package app.n_zik.android.playback.services.automotive.session.commands

import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.PlayerServiceModern

internal data class AutoFavoriteContainer(val action: String, val id: String)

internal fun parseAutoFavoriteContainer(parentId: String): AutoFavoriteContainer? {
    val parts = parentId.split('/', limit = 3)
    val action = when (parts.first()) {
        PlayerServiceModern.ALBUM, AutoSessionConstants.ID_ALBUMS_ONDEVICE ->
            AutoSessionConstants.ACTION_DISLIKE_ALBUM.takeIf { parts.size == 2 }
        PlayerServiceModern.ARTIST -> AutoSessionConstants.ACTION_DISLIKE_ARTIST
        AutoSessionConstants.ID_ARTISTS_ONDEVICE -> AutoSessionConstants.ACTION_DISLIKE_ARTIST.takeIf { parts.size == 2 }
        else -> null
    }
    val id = parts.getOrNull(1)?.takeIf(String::isNotBlank)
    return if (action != null && id != null) AutoFavoriteContainer(action, id) else null
}
