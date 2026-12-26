package app.n_zik.android.feature.player.options

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.R
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import org.junit.Assert.assertEquals
import org.junit.Test

@UnstableApi
class SwipeIconsTest {
    @Test
    fun commonActionsAgreeAcrossAllLikeAndDownloadStates() {
        for (action in PlaylistSwipeAction.entries) {
            val queue = QueueSwipeAction.valueOf(action.name)
            for (liked in listOf(true, false, null)) {
                for (media in DownloadedStateMedia.entries) {
                    for (showDisliked in listOf(true, false)) {
                        for (state in listOf(Download.STATE_QUEUED, Download.STATE_RESTARTING, Download.STATE_COMPLETED)) {
                            val expected = when (action) {
                                PlaylistSwipeAction.NoAction -> null
                                PlaylistSwipeAction.Favourite -> when {
                                    liked == true -> R.drawable.heart
                                    liked == false && showDisliked -> R.drawable.heart_dislike
                                    else -> R.drawable.heart_outline
                                }
                                PlaylistSwipeAction.Download -> if (media == DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED &&
                                    state != Download.STATE_COMPLETED
                                ) R.drawable.download_progress else media.iconId
                                else -> action.iconId
                            }
                            assertEquals(expected, action.getStateIcon(liked, state, media, showDisliked))
                            assertEquals(expected, queue.getStateIcon(liked, state, media, showDisliked))
                        }
                    }
                }
            }
        }
    }
}
