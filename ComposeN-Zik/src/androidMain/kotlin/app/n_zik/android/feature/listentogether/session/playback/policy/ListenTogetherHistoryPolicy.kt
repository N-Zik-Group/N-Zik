package app.n_zik.android.feature.listentogether.session.playback.policy

import androidx.media3.common.Player

internal fun recordsListenTogetherHistory(
    isListenTogetherItem: Boolean,
    pauseListenHistory: Boolean,
    listenTogetherHistoryEnabled: Boolean,
): Boolean =
    !pauseListenHistory && (!isListenTogetherItem || listenTogetherHistoryEnabled)

internal fun permitsListenTogetherMetadata(
    isListenTogether: Boolean,
    listenTogetherHistoryEnabled: Boolean,
): Boolean =
    !isListenTogether || listenTogetherHistoryEnabled

internal fun shouldPrepareSyncedPlayer(playbackState: Int, mediaItemCount: Int): Boolean =
    playbackState == Player.STATE_IDLE && mediaItemCount > 0
