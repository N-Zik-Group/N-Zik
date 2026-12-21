package app.n_zik.android.playback.services.history

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.PlaybackStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.exoPlayerMinTimeForEventKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushHistoryKey
import app.n_zik.android.data.sync.canPushToYTM
import app.n_zik.android.data.settings.options.ExoPlayerMinTimeForEvent
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.core.media.historyEvent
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

    fun canPublish() = context.preferences.getBoolean(syncPushHistoryKey, false) &&
        isYouTubeSyncEnabled() && historyAllowed(context, mediaItem) && canPushToYTM() && isNetworkConnected(context)
    if (totalPlayTimeMs > minTimeForEvent.asMillis && canPublish()) {
        val generation = Innertube.browseSessionGeneration.value
        val profile = getActiveProfile(context)
        scope.launch(NzikDispatchers.DATA) {
            publishYouTubePlaybackHistory(songId, generation) {
                profile == getActiveProfile(context) && canPublish()
            }
        }
    }
}

private fun historyAllowed(context: Context, mediaItem: MediaItem) =
    ListenTogetherPlayerBridge.shouldRecordLocalHistory(
        ListenTogetherPlayerBridge.isListenTogetherItem(mediaItem),
        context.preferences.getBoolean(pauseListenHistoryKey, false),
        DataStoreUtils.getBoolean(context, ListenTogetherClient.PREF_HISTORY, false),
    )

internal fun recordLocalPlaybackHistory(
    context: Context,
    mediaItem: MediaItem,
    songId: String,
    totalPlayTimeMs: Long,
    minTimeForEventMs: Long,
) {
    if (!historyAllowed(context, mediaItem)) return
    val isListenTogether = ListenTogetherPlayerBridge.isListenTogetherItem(mediaItem)

    val profile = getActiveProfile(context)
    val timestamp = System.currentTimeMillis()
    Database.asyncTransaction {
        if (getActiveProfile(context) != profile || !historyAllowed(context, mediaItem)) return@asyncTransaction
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

            eventTable.insertIgnore(mediaItem.historyEvent(songId, timestamp, totalPlayTimeMs, isListenTogether))
        }
    }
}
