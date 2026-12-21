package app.n_zik.android.feature.listentogether.session.playback.buffering

import app.n_zik.android.feature.listentogether.session.transport.SyncStatePayload
import app.n_zik.android.feature.listentogether.session.transport.TrackInfo
import app.n_zik.android.feature.listentogether.session.transport.copy

internal fun pendingBufferSnapshot(
    previous: SyncStatePayload?,
    currentTrack: () -> TrackInfo?,
    isPlaying: Boolean,
    position: Long,
    serverTime: Long?,
    revision: Long,
    preservePendingPlaying: Boolean = false,
): SyncStatePayload {
    val lastUpdate = serverTime ?: 0L
    val snapshot = previous ?: SyncStatePayload(
        currentTrack = currentTrack(),
        isPlaying = isPlaying,
        position = position,
        lastUpdate = lastUpdate,
        revision = revision,
    )
    return snapshot.copy(
        isPlaying = if (preservePendingPlaying) snapshot.isPlaying else isPlaying,
        position = position,
        lastUpdate = lastUpdate,
        revision = revision,
    )
}
