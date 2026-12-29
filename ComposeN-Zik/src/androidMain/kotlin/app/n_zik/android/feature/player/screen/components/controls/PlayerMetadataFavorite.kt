package app.n_zik.android.feature.player.screen.components.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.material.surfaces.surfaceSourcePalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.feature.player.components.information.PlayerInformationFavoriteAction
import app.n_zik.android.feature.player.components.information.playerFavoriteIcon

@UnstableApi
@ExperimentalFoundationApi
@Composable
internal fun PlayerMetadataFavorite(
    favoriteBackdrop: Backdrop?,
    likedAt: Long?,
    player: Player,
    mediaId: String,
) {
    val favoritePalette = surfaceSourcePalette()
    PlayerInformationFavoriteAction(
        ownBackdrop = favoriteBackdrop,
        color = favoritePalette.favoritesIcon,
        dislikedColor = favoritePalette.red,
        icon = playerFavoriteIcon(likedAt),
        onClick = {
            player.currentMediaItem?.takeIf { it.mediaId == mediaId }?.let { item ->
                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    YouTubeSync.rotateSongLikeState(appContext(), item)
                }
            }
        },
    )
}
