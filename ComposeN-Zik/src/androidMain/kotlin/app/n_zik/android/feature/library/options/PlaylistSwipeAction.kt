package app.n_zik.android.feature.library.options

import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.core.resources.Drawable
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.R
import app.n_zik.android.feature.player.options.QueueSwipeAction.Download
import app.n_zik.android.feature.player.options.QueueSwipeAction.Favourite
import app.n_zik.android.feature.player.options.QueueSwipeAction.NoAction
import app.n_zik.android.core.resources.TextView

enum class PlaylistSwipeAction(
    @field:DrawableRes override val iconId: Int,
    @field:StringRes override val textId: Int,
): Drawable, TextView {

    NoAction( R.drawable.close, R.string.common_option_none ),

    PlayNext( R.drawable.play_skip_forward, R.string.player_action_play_next ),

    Download( R.drawable.download, R.string.downloads_title ),

    Favourite( R.drawable.heart_outline, R.string.library_favorites_title ),

    Enqueue( R.drawable.enqueue, R.string.player_action_enqueue );

    @OptIn(UnstableApi::class)
    fun getStateIcon( likeState: Boolean?, downloadState: Int, downloadedStateMedia: DownloadedStateMedia, showDisliked: Boolean = true ): Int? =
        when( this ) {
            NoAction -> null
            Download -> when( downloadedStateMedia ) {
                DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED -> when (downloadState) {
                    androidx.media3.exoplayer.offline.Download.STATE_DOWNLOADING -> R.drawable.download_progress
                    androidx.media3.exoplayer.offline.Download.STATE_QUEUED -> R.drawable.download_progress
                    androidx.media3.exoplayer.offline.Download.STATE_RESTARTING -> R.drawable.download_progress
                    else -> downloadedStateMedia.iconId
                }
                else -> downloadedStateMedia.iconId
            }
            Favourite -> if (showDisliked) {
                when( likeState ) {
                    false -> R.drawable.heart_dislike
                    null  -> R.drawable.heart_outline
                    else  -> R.drawable.heart
                }
            } else {
                when( likeState ) {
                    true -> R.drawable.heart
                    else -> R.drawable.heart_outline
                }
            }
            else -> iconId
        }
}
