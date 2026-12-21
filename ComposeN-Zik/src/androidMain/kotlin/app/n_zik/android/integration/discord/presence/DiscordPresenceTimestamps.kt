package app.n_zik.android.integration.discord.presence

import kotlin.math.abs

private const val DRIFT_TOLERANCE_MS = 2500L

internal data class DiscordPlayingTimestamps(val start: Long, val end: Long)

internal class DiscordPresenceTimestamps {
    private var cachedPausedTimestamp: Long = 0L
    private var cachedMediaId: String? = null
    private var cachedStartTime: Long = 0L
    private var cachedEndTime: Long = 0L
    private var cachedSpeed: Float = -1f
    private var wasPaused: Boolean = false

    fun paused(mediaId: String, now: Long, pausedPosition: Long): Long {
        var frozenTimestamp = now - pausedPosition

        if (cachedMediaId == mediaId && wasPaused) {
            // Keep the previous frozen timestamp to avoid UI resets
            frozenTimestamp = cachedPausedTimestamp
        } else {
            cachedMediaId = mediaId
            cachedPausedTimestamp = frozenTimestamp
            wasPaused = true
        }
        return frozenTimestamp
    }

    fun playing(mediaId: String, now: Long, position: Long, duration: Long, safeSpeed: Float): DiscordPlayingTimestamps {
        val adjustedPosition = (position / safeSpeed).toLong()
        var calculatedStartTime = now - adjustedPosition
        val adjustedRemaining = if (duration > 0L) {
            ((duration - position) / safeSpeed).toLong().coerceAtLeast(0L)
        } else {
            null
        }
        var end = adjustedRemaining?.let { now + it } ?: 0L

        if (cachedMediaId == mediaId && !wasPaused && cachedSpeed == safeSpeed) {
            // Allow up to 2.5 seconds of drift to account for execution delays
            if (abs(calculatedStartTime - cachedStartTime) < DRIFT_TOLERANCE_MS) {
                calculatedStartTime = cachedStartTime
                end = cachedEndTime
            } else {
                cachedStartTime = calculatedStartTime
                cachedEndTime = end
            }
        } else {
            cachedMediaId = mediaId
            cachedStartTime = calculatedStartTime
            cachedEndTime = end
            cachedSpeed = safeSpeed
            wasPaused = false
        }
        return DiscordPlayingTimestamps(calculatedStartTime, end)
    }
}
