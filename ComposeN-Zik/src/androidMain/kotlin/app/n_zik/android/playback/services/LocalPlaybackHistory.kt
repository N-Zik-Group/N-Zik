package app.n_zik.android.playback.services

import android.content.Context
import androidx.media3.common.MediaItem

import app.n_zik.android.core.database.Database
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.models.Event
import app.n_zik.android.models.Song
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.pauseListenHistoryKey
import app.n_zik.android.utils.preferences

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
