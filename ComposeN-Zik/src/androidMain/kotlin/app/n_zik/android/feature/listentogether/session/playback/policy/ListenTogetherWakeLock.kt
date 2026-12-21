// Metrolist Project (C) 2026, licensed under GPL-3.0. See git history for contributors.

package app.n_zik.android.feature.listentogether.session.playback.policy

import android.content.Context
import android.os.PowerManager
import androidx.core.content.getSystemService
import app.n_zik.android.R

internal class ListenTogetherWakeLock(
    private val context: Context,
    private val log: (Int) -> Unit,
) {
    private var wakeLock: PowerManager.WakeLock? = null

    @Suppress("DEPRECATION")
    fun acquire() {
        if (wakeLock == null) {
            val powerManager = context.getSystemService<PowerManager>()
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "NZik:ListenTogether",
            )
        }
        // Reset the timeout on each heartbeat by releasing the lock before acquiring it.
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        wakeLock?.acquire(10 * 60 * 1000L)
        log(R.string.listen_together_log_event_wake_lock_acquired)
    }

    fun release() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
            log(R.string.listen_together_log_event_wake_lock_released)
        }
    }
}
