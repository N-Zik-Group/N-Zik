package app.n_zik.android.playback.services.diagnostics



internal abstract class PlaybackStallWatchdogTestBase {
    protected val watchdog = PlaybackStallWatchdog()

    /** `Player.STATE_BUFFERING` - see the watchdog's PLAYER_STATE_READY mirror. */
    protected val buffering = 2

    protected fun sample(
        nowMs: Long,
        playWhenReady: Boolean = true,
        playbackState: Int = PlaybackStallWatchdog.PLAYER_STATE_READY,
        isLoading: Boolean = false,
        positionMs: Long,
        durationMs: Long = 200_000L,
        mediaId: String? = "media-1",
        retryCount: Int = 0,
        networkAvailable: Boolean = true,
        playerIdentity: Int = 42,
    ) = watchdog.sample(
        nowMs = nowMs,
        playWhenReady = playWhenReady,
        playbackState = playbackState,
        isLoading = isLoading,
        positionMs = positionMs,
        durationMs = durationMs,
        mediaId = mediaId,
        retryCount = retryCount,
        networkAvailable = networkAvailable,
        playerIdentity = playerIdentity,
    )

    /** Samples every 3 s from [startMs], advancing [positionStepMs] per sample when [advancing]. */
    protected fun decisions(
        startMs: Long = 0L,
        count: Int = 10,
        advancing: Boolean = true,
        playbackState: Int = PlaybackStallWatchdog.PLAYER_STATE_READY,
        mediaId: String? = "media-1",
        playerIdentity: Int = 42,
        retryCount: Int = 0,
        networkAvailable: Boolean = true,
    ): List<PlaybackStallWatchdog.Decision> = (0 until count).map { i ->
        val position = if (advancing) i * 3_000L else 0L
        sample(
            nowMs = startMs + i * PlaybackStallWatchdog.DEFAULT_SAMPLING_INTERVAL_MS,
            playbackState = playbackState,
            positionMs = position,
            mediaId = mediaId,
            playerIdentity = playerIdentity,
            retryCount = retryCount,
            networkAvailable = networkAvailable,
        )
    }
}
