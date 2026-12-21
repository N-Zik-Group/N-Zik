package app.n_zik.android.integration.discord.presence

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.integration.discord.settings.DiscordAdvancedSettings

private const val PAUSE_CLEAR_DELAY_MS = 60_000L
private const val IDLE_CLOSE_DELAY_MS = 600_000L

internal class DiscordInactivityTimers(
    private val scope: CoroutineScope,
    private val tag: String,
    private val isStopped: () -> Boolean,
    private val isPausedWithTrack: () -> Boolean,
    private val getAdvancedSettings: () -> DiscordAdvancedSettings,
    private val clearActivity: suspend () -> Unit,
    private val closeConnection: () -> Unit,
) {
    private var pauseClearJob: Job? = null
    private var idleCloseJob: Job? = null

    fun arm() {
        if (isStopped()) return
        armPauseClearTimer()
        armIdleClose()
    }

    private fun armPauseClearTimer() {
        pauseClearJob?.cancel()
        pauseClearJob = scope.launch {
            delay(PAUSE_CLEAR_DELAY_MS)
            if (isStopped()) return@launch
            if (isPausedWithTrack()) {
                val settings = getAdvancedSettings()
                if (settings.pausePresenceEnabled || !settings.pauseClearEnabled) {
                    Timber.tag(tag).i("60 s paused - the presence stays (pause presence on / auto-clear off)")
                } else {
                    Timber.tag(tag).i("60 s paused with pause presence disabled - clearing activity (connection kept)")
                    clearActivity()
                }
            }
        }
    }

    fun armIdleClose() {
        idleCloseJob?.cancel()
        idleCloseJob = scope.launch {
            delay(IDLE_CLOSE_DELAY_MS)
            if (isStopped()) return@launch
            val settings = getAdvancedSettings()
            if (!settings.idleCloseEnabled) {
                armIdleClose()
                return@launch
            }
            // An active paused presence (enabled) keeps the activity on Discord - the
            // connection must stay open with it: re-arm instead of closing.
            if (isPausedWithTrack() && settings.pausePresenceEnabled) {
                Timber.tag(tag).i("10 min idle with an active pause presence - re-arming the idle close")
                armIdleClose()
                return@launch
            }
            Timber.tag(tag).i("10 min with no event - closing the RPC connection (idle)")
            closeConnection()
        }
    }

    fun cancel() {
        pauseClearJob?.cancel()
        idleCloseJob?.cancel()
    }
}
