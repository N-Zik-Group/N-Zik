package app.n_zik.android.feature.player.screen.scene

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.R
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.playback.services.video.canResolvePlayerVideo
import app.n_zik.android.feature.player.screen.components.video.LocalPlayerMusicVideo
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState

internal class PlayerVideoState(
    val session: PlayerMusicVideo?,
    val toggleSession: PlayerMusicVideo?,
    val showVideoMode: Boolean,
    val showInlineVideo: Boolean,
    val openManualSearch: () -> Unit,
)

@UnstableApi
@Composable
internal fun rememberPlayerVideoState(
    preview: Boolean,
    mediaItem: MediaItem,
    overlays: PlayerOverlayState,
): PlayerVideoState {
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer

    val visibility = MediaVisibility.current
    val videoSession = LocalPlayerMusicVideo.current.takeUnless { visibility.hidden }
    val offlineMode by OfflineMode.rememberEnabled()
    val toggleSession = if (preview) remember { PlayerMusicVideo() } else videoSession
    val showVideoMode = !visibility.hidden && toggleSession != null &&
        (preview || !offlineMode && canResolvePlayerVideo(mediaItem))
    LaunchedEffect(videoSession?.selected) {
        if (videoSession?.selected == true) {
            isShowingLyrics = false
            isShowingVisualizer = false
        }
    }
    val showInlineVideo = showVideoMode && videoSession?.selected == true && videoSession.player != null &&
        !isShowingLyrics && !isShowingVisualizer
    val showVideoUnavailable = showVideoMode && videoSession?.failed == true
    LaunchedEffect(showVideoUnavailable) {
        if (showVideoUnavailable) Toaster.w(R.string.player_video_unavailable_search_hint)
    }
    val openManualVideoSearch: () -> Unit = {
        if (visibility.permitsMedia()) videoSession?.manualSearchQuery = listOfNotNull(
            mediaItem.mediaMetadata.title?.toString()?.let(::cleanPrefix),
            mediaItem.mediaMetadata.artist?.toString()?.let(::cleanPrefix),
        ).joinToString(" ")
    }

    return PlayerVideoState(videoSession, toggleSession, showVideoMode, showInlineVideo, openManualVideoSearch)
}
