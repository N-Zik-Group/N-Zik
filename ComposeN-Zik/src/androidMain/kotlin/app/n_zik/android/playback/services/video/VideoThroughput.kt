package app.n_zik.android.playback.services.video

import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource

internal data class VideoRate(val measuredAtMs: Long, val kbps: Long)

/** Count time spent reading the clip, excluding time Media3 spends with a full buffer. */
internal class VideoThroughput {
    @Volatile
    private var latest: VideoRate? = null

    fun latestSample(): VideoRate? = latest

    @UnstableApi
    fun measure(upstream: DataSource.Factory) = DataSource.Factory {
        val source = upstream.createDataSource()
        object : DataSource by source {
            private var bytes = 0L
            private var elapsedNs = 0L
            private var lastReadNs = 0L

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val start = SystemClock.elapsedRealtimeNanos()
                val count = source.read(buffer, offset, length)
                if (count <= 0) return count
                val end = SystemClock.elapsedRealtimeNanos()
                if (start - lastReadNs > 2_000_000_000L) {
                    bytes = 0
                    elapsedNs = 0
                }
                lastReadNs = end
                bytes += count
                elapsedNs += end - start
                if (elapsedNs >= 500_000_000L && bytes >= 16_384L) {
                    latest = VideoRate(end / 1_000_000L, bytes * 8_000_000L / elapsedNs)
                    elapsedNs = 0
                    bytes = 0
                }
                return count
            }
        }
    }
}

/** All time inputs use elapsed realtime. Heights are the source's descending choices. */
internal class AutoVideoQuality {
    private var bufferingSince: Long? = null
    private var ignoreUntil = 0L
    private var upgradeSince: Long? = null
    private var lastSample = -1L

    fun reset(nowMs: Long, graceMs: Long = 0L) {
        bufferingSince = null
        upgradeSince = null
        ignoreUntil = maxOf(ignoreUntil, nowMs + graceMs)
        lastSample = ignoreUntil
    }

    fun stalled(nowMs: Long, buffering: Boolean): Boolean {
        if (!buffering || nowMs < ignoreUntil) {
            bufferingSince = null
            return false
        }
        upgradeSince = null
        val since = bufferingSince ?: nowMs.also { bufferingSince = it }
        return nowMs - since >= 4_000L
    }

    fun choose(
        nowMs: Long,
        heights: List<Int>,
        current: Int,
        restricted: Boolean,
        stalled: Boolean,
        sample: VideoRate?,
    ): Int {
        val minimum = heights.lastOrNull() ?: return current
        val cap = if (restricted) heights.firstOrNull { it <= RESTRICTED_VIDEO_HEIGHT } ?: minimum else heights.first()
        if (stalled) {
            reset(nowMs)
            return heights.firstOrNull { it < current && it <= cap } ?: minimum
        }
        if (current > cap) return cap
        if (sample == null || sample.measuredAtMs <= lastSample || bufferingSince != null ||
            nowMs - sample.measuredAtMs !in 0L..8_000L
        ) return current
        val continuous = sample.measuredAtMs - lastSample <= 8_000L
        lastSample = sample.measuredAtMs
        val sustainable = heights.firstOrNull { it <= cap && requiredKbps(it) <= sample.kbps } ?: minimum
        val higher = heights.lastOrNull { it > current && it <= cap }
        if (higher == null || sample.kbps < requiredKbps(higher) * 3 / 2) {
            upgradeSince = null
            return minOf(current, sustainable)
        }
        if (!continuous || upgradeSince == null) upgradeSince = nowMs
        if (nowMs - checkNotNull(upgradeSince) < 12_000L) return current
        upgradeSince = null
        return higher
    }

    // Direct streams do not advertise a bitrate per choice.
    private fun requiredKbps(height: Int): Long = when {
        height <= 144 -> 200L
        height <= 240 -> 400L
        height <= 360 -> 800L
        height <= 480 -> 1_500L
        height <= 720 -> 3_000L
        height <= 1080 -> 6_000L
        height <= 1440 -> 12_000L
        height <= 2160 -> 25_000L
        else -> 60_000L
    }
}
