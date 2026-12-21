package app.n_zik.android.listentogether.playback

import app.n_zik.android.listentogether.PlaybackActionPayload
import app.n_zik.android.listentogether.PlaybackActions
import app.n_zik.android.listentogether.SyncStatePayload

internal fun SyncStatePayload.toPlaybackAction(trackId: String): PlaybackActionPayload =
    PlaybackActionPayload(
        action = if (isPlaying) PlaybackActions.PLAY else PlaybackActions.PAUSE,
        trackId = trackId,
        position = position,
        serverTime = lastUpdate,
        revision = revision,
    )
