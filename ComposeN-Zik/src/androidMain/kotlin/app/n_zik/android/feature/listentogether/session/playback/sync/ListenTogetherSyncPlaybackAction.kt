package app.n_zik.android.feature.listentogether.session.playback.sync

import app.n_zik.android.feature.listentogether.session.transport.PlaybackActionPayload
import app.n_zik.android.feature.listentogether.session.transport.PlaybackActions
import app.n_zik.android.feature.listentogether.session.transport.SyncStatePayload

internal fun SyncStatePayload.toPlaybackAction(trackId: String): PlaybackActionPayload =
    PlaybackActionPayload(
        action = if (isPlaying) PlaybackActions.PLAY else PlaybackActions.PAUSE,
        trackId = trackId,
        position = position,
        serverTime = lastUpdate,
        revision = revision,
    )
