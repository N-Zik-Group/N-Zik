package app.n_zik.android.listentogether

internal fun SyncStatePayload.toPlaybackAction(trackId: String): PlaybackActionPayload =
    PlaybackActionPayload(
        action = if (isPlaying) PlaybackActions.PLAY else PlaybackActions.PAUSE,
        trackId = trackId,
        position = position,
        serverTime = lastUpdate,
        revision = revision,
    )
