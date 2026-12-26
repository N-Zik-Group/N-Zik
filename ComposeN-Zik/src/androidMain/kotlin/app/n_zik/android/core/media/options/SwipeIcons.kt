package app.n_zik.android.core.media.options

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.R

@OptIn(UnstableApi::class)
internal fun DownloadedStateMedia.swipeDownloadIcon(state: Int): Int {
    if (this != DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED) return iconId
    return when (state) {
        Download.STATE_DOWNLOADING, Download.STATE_QUEUED, Download.STATE_RESTARTING -> R.drawable.download_progress
        else -> iconId
    }
}

internal fun swipeFavouriteIcon(liked: Boolean?, showDisliked: Boolean): Int = when {
    liked == true -> R.drawable.heart
    liked == false && showDisliked -> R.drawable.heart_dislike
    else -> R.drawable.heart_outline
}
