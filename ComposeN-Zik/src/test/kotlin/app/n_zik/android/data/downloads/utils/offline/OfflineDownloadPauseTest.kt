package app.n_zik.android.data.downloads.utils.offline

import java.io.IOException

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

import app.n_zik.android.playback.services.download.requireDownloadOnline

class OfflineDownloadPauseTest {
    @Test
    fun `the fourth request cannot start while offline even before the manager pauses`() {
        val policy = OfflineDownloadPause(false)
        val starts = mutableListOf<Int>()
        var paused = false
        fun start(id: Int, offline: Boolean) {
            requireDownloadOnline(offline)
            if (!paused) starts.add(id)
        }
        for (id in 1..3) start(id, false)
        assertThrows(IOException::class.java) { start(4, true) }
        policy.update(true, { true }, { paused = true }, { error("Offline") })
        assertEquals(true, paused)
        assertEquals(listOf(1, 2, 3), starts)
        policy.update(false, { true }, { error("Online") }, { paused = false })
        start(4, false)
        assertEquals(listOf(1, 2, 3, 4), starts)
    }

    @Test
    fun `returning online never releases a manual pause or a stale owner`() {
        for ((current, manual) in listOf(true to true, false to false)) {
            val policy = OfflineDownloadPause(true)
            policy.update(false, { current && !manual }, {}, { error("Ineligible resume") })
            policy.update(false, { true }, {}, { error("Unrelated resume") })
        }
    }

    @Test
    fun `queued offline transitions survive a fast return online and respect the latest mode`() {
        for (latest in listOf(false, true)) {
            val policy = OfflineDownloadPause(false)
            val actions = mutableListOf<String>()
            val queue = listOf(true, false).map { offline ->
                { policy.update(offline, { !latest }, { actions.add("pause") }, { actions.add("resume") }) }
            }
            queue.forEach { it() }
            assertEquals(if (latest) listOf("pause") else listOf("pause", "resume"), actions)
        }
    }
}
