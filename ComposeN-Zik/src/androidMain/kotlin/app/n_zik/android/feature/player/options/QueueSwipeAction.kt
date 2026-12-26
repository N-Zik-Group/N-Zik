package app.n_zik.android.feature.player.options

import app.n_zik.android.core.media.options.swipeDownloadIcon
import app.n_zik.android.core.media.options.swipeFavouriteIcon
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.core.resources.Drawable
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.R
import app.n_zik.android.core.resources.TextView

enum class QueueSwipeAction(
    @field:DrawableRes override val iconId: Int,
    @field:StringRes override val textId: Int,
): Drawable, TextView {

    NoAction( R.drawable.close, R.string.common_option_none ),

    PlayNext( R.drawable.play_skip_forward, R.string.player_action_play_next ),

    Download( R.drawable.download, R.string.downloads_title ),

    Favourite( R.drawable.heart_outline, R.string.library_favorites_title ),

    RemoveFromQueue( R.drawable.trash, R.string.player_queue_action_remove ),

    Enqueue( R.drawable.enqueue, R.string.player_action_enqueue );

    @OptIn(UnstableApi::class)
    fun getStateIcon( likeState: Boolean?, downloadState: Int, downloadedStateMedia: DownloadedStateMedia, showDisliked: Boolean = true ): Int? =
        when( this ) {
            NoAction -> null
            Download -> downloadedStateMedia.swipeDownloadIcon(downloadState)
            Favourite -> swipeFavouriteIcon(likeState, showDisliked)
            else -> iconId
        }
}
