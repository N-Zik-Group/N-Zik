package app.n_zik.android.design.swipe

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.startPlaylistRowDownload

/** Supplies only the start action. SwipeablePlaylistItem handles local files and removal. */
@OptIn(UnstableApi::class)
@Composable
internal fun playlistSwipeDownload(mediaItem: MediaItem, isVideo: Boolean = false): () -> Unit {
    val context = LocalContext.current
    val preview = LocalThemePreview.current != null
    return {
        if (!preview) {
            if (isVideo) Toaster.w(R.string.search_video_download_unsupported_message)
            else startPlaylistRowDownload(context, mediaItem)
        }
    }
}
