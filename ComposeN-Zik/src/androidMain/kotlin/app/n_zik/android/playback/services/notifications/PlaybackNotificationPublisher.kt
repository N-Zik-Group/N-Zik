package app.n_zik.android.playback.services.notifications

import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.notificationPlayerFirstIconKey
import app.n_zik.android.data.settings.notificationPlayerSecondIconKey
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.feature.player.options.NotificationButtons
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.utils.NZikRadio
import app.n_zik.android.core.coroutines.NzikDispatchers

@UnstableApi
internal fun publishPlaybackNotification(
    coroutineScope: CoroutineScope,
    session: () -> MediaSession,
    preferences: () -> SharedPreferences,
    currentMediaItem: () -> MediaItem?,
    currentSong: () -> NotificationSongState,
    allowDownload: () -> Boolean,
    player: () -> Player,
    shuffleFlashActive: () -> Boolean,
    radio: () -> NZikRadio?,
    accessPolicy: () -> AutoAccessPolicy,
) {
    coroutineScope.launch(NzikDispatchers.UI) {
        val targetSession = session()
        if (listenTogetherGuestLock.value) {
            targetSession.setMediaButtonPreferences(emptyList())
            return@launch
        }
        val first = preferences().getEnum(notificationPlayerFirstIconKey, NotificationButtons.Download)
        val second = preferences().getEnum(notificationPlayerSecondIconKey, NotificationButtons.Favorites)
        val mediaItem = currentMediaItem()

        val buttons = playbackNotificationButtons(
            first = first,
            second = second,
            allowDownload = allowDownload(),
            state = PlaybackNotificationButtonState(
                likedAt = currentSong().takeIf { it.mediaId == mediaItem?.mediaId }?.likedAt,
                dislikesEnabled = preferences().getEnum(excludeDislikedSongsKey, DislikeMode.Enabled).isEnabled,
                downloadState = playbackNotificationDownloadState(mediaItem),
                repeatMode = player().repeatMode,
                shuffleEnabled = player().shuffleModeEnabled,
                shuffleFlashActive = shuffleFlashActive(),
                radioActive = radio()?.isRadioActive == true,
                discoverEnabled = radio()?.isDiscoverEnabled == true,
            ),
        )
        val access = accessPolicy()
        // Both the media notification and Android Auto consume media button preferences.
        targetSession.setMediaButtonPreferences(buttons.filter { button ->
            button.sessionCommand?.let { access.allowsCommand(it.customAction) } != false
        })
    }
}

@UnstableApi
internal fun observePlaybackNotificationState(
    coroutineScope: CoroutineScope,
    currentSong: () -> Flow<NotificationSongState>,
    mediaItems: Flow<MediaItem?>,
    publish: () -> Unit,
    refreshWidgets: () -> Unit,
    refreshDownloadState: () -> Unit,
) {
    coroutineScope.launch(NzikDispatchers.UI) {
        currentSong().collect {
            publish()
            refreshWidgets()
        }
    }
    coroutineScope.launch(NzikDispatchers.UI) {
        combine(mediaItems, MyDownloadHelper.downloads) { item, downloads ->
            item?.mediaId to (downloads[item?.mediaId]?.state ?: Download.STATE_STOPPED)
        }.distinctUntilChanged().collect {
            refreshDownloadState()
        }
    }
}

@UnstableApi
internal fun playbackNotificationDownloadState(mediaItem: MediaItem?): Int =
    MyDownloadHelper.downloads.value[mediaItem?.mediaId]?.state ?: Download.STATE_STOPPED
