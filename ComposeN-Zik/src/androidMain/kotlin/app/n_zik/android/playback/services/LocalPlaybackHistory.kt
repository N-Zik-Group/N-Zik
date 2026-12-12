package app.n_zik.android.playback.services

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.ExoPlayerMinTimeForEvent
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.models.Event
import app.n_zik.android.models.Song
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.canPushToYTM
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.exoPlayerMinTimeForEventKey
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.pauseListenHistoryKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.syncPushHistoryKey
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.innertube.Innertube

@UnstableApi
internal fun recordPlaybackStatsHistory(
    context: Context,
    scope: CoroutineScope,
    eventTime: AnalyticsListener.EventTime,
    playbackStats: PlaybackStats,
) {
    val mediaItem = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem
    val totalPlayTimeMs = playbackStats.totalPlayTimeMs
    val songId = mediaItem.mediaId.split("/").lastOrNull() ?: mediaItem.mediaId
    val minTimeForEvent = context.preferences.getEnum(exoPlayerMinTimeForEventKey, ExoPlayerMinTimeForEvent.`20s`)

    recordLocalPlaybackHistory(context, mediaItem, songId, totalPlayTimeMs, minTimeForEvent.asMillis)

    val pushHistoryEnabled = context.preferences.getBoolean(syncPushHistoryKey, false)
    if (totalPlayTimeMs > minTimeForEvent.asMillis && pushHistoryEnabled &&
        isYouTubeSyncEnabled() && canPushToYTM() && isNetworkConnected(context)
    ) {
        val generation = Innertube.browseSessionGeneration.value
        val profile = getActiveProfile(context)
        scope.launch(NzikDispatchers.DATA) {
            publishYouTubePlaybackHistory(songId, generation) {
                profile == getActiveProfile(context) && context.preferences.getBoolean(syncPushHistoryKey, false) &&
                    isYouTubeSyncEnabled() && canPushToYTM() && isNetworkConnected(context)
            }
        }
    }
}

internal fun recordLocalPlaybackHistory(
    context: Context,
    mediaItem: MediaItem,
    songId: String,
    totalPlayTimeMs: Long,
    minTimeForEventMs: Long,
) {
    val pauseHistory = context.preferences.getBoolean(pauseListenHistoryKey, false)
    val isListenTogether = ListenTogetherPlayerBridge.isListenTogetherItem(mediaItem)
    val listenTogetherHistoryEnabled =
        DataStoreUtils.getBoolean(context, ListenTogetherClient.PREF_HISTORY, false)
    if (!ListenTogetherPlayerBridge.shouldRecordLocalHistory(
            isListenTogether, pauseHistory, listenTogetherHistoryEnabled
        )
    ) return

    Database.asyncTransaction {
        if (totalPlayTimeMs > 5000) {
            songTable.updateTotalPlayTime(songId, totalPlayTimeMs, true)
        }

        if (totalPlayTimeMs > minTimeForEventMs) {
            if (isListenTogether) {
                // Satisfy the event's foreign key without storing the host's metadata.
                songTable.insertIgnore(Song.makePlaceholder(songId))
            } else {
                insertIgnore(mediaItem)
            }

            eventTable.insertIgnore(
                Event(
                    songId = songId,
                    timestamp = System.currentTimeMillis(),
                    playTime = totalPlayTimeMs
                )
            )
        }
    }
}
