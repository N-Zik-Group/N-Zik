package app.n_zik.android.playback.services.integrations

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.integration.discord.settings.DiscordAdvancedSettings
import app.n_zik.android.integration.discord.presence.DiscordPresenceManager
import app.n_zik.android.integration.discord.settings.discordAdvancedSettingKeys
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.isDiscordPresenceEnabledKey
import app.n_zik.android.data.settings.playbackSpeedKey

@UnstableApi
internal class PlaybackDiscordPresence(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val currentPlayer: () -> Player,
    private val preferences: () -> SharedPreferences,
    private val encryptedPreferences: () -> SharedPreferences,
) {
    private var manager: DiscordPresenceManager? = null
    private val player get() = currentPlayer()

    fun onEncryptedPreferenceChanged(key: String?) {
        if (key == isDiscordPresenceEnabledKey || key == discordPersonalAccessTokenKey) {
            updateManager()
        }
        // A reset can remove advanced settings in the same edit that disables presence.
        if (key in discordAdvancedSettingKeys && isEnabled()) {
            manager?.onAdvancedSettingsChanged()
        }
    }

    fun refreshArtworkVisibility() {
        manager?.onAdvancedSettingsChanged()
    }

    fun updateManager() {
        manager?.onStop()
        manager = null
        if (!isEnabled()) return
        val token = encryptedPreferences().getString(discordPersonalAccessTokenKey, null)
            ?.takeIf(String::isNotEmpty) ?: return
        manager = DiscordPresenceManager(
            context = context,
            getToken = { token },
            getAdvancedSettings = { DiscordAdvancedSettings.read(encryptedPreferences()) },
        )
    }

    fun stop() {
        if (isEnabled()) Toaster.i(R.string.discord_presence_closed)
        manager?.onStop()
    }

    fun refreshTrackIdentity(item: MediaItem) {
        manager?.publish(item)
    }

    fun onPlaybackEvent(item: MediaItem?, duration: Long, now: Long, isPlaying: Boolean? = null) {
        if (!hasCredentials()) return
        manager?.publish(item, duration, now, isPlaying)
    }

    fun onSeekOrSkip() {
        if (!hasCredentials()) return
        val item = player.currentMediaItem
        val duration = player.duration
        val now = System.currentTimeMillis()
        manager?.publish(item, duration, now)
    }

    fun onPlaybackSpeedChanged(playbackParameters: PlaybackParameters) {
        if (!isEnabled()) return
        coroutineScope.launch {
            delay(1000L)
            // ExoPlayer verifies these reads against its application thread.
            val activelyPlaying = withContext(NzikDispatchers.UI) {
                player.playWhenReady && player.playbackState == Player.STATE_READY
            }
            if (activelyPlaying) {
                manager?.onPlaybackSpeedChanged(playbackParameters.speed)
            }
        }
    }

    private fun DiscordPresenceManager.publish(
        item: MediaItem?,
        duration: Long? = null,
        now: Long? = null,
        isPlaying: Boolean? = null,
    ) {
        onPlayingStateChanged(
            item,
            isPlaying ?: player.isPlaying,
            player.currentPosition,
            duration ?: player.duration,
            now ?: System.currentTimeMillis(),
            playbackSpeed = effectivePlaybackSpeed(),
            // Keep the refresh tick bound to the current player after a crossfade.
            getCurrentPosition = { player.currentPosition },
            isPlayingProvider = { player.isPlaying },
        )
    }

    private fun isEnabled(): Boolean =
        encryptedPreferences().getBoolean(isDiscordPresenceEnabledKey, false)

    private fun hasCredentials(): Boolean =
        isEnabled() &&
            encryptedPreferences().getString(discordPersonalAccessTokenKey, "")?.isNotEmpty() == true

    private fun effectivePlaybackSpeed(): Float {
        val speed = player.playbackParameters.speed
        return if (speed > 0f) speed else preferences().getFloat(playbackSpeedKey, 1f)
    }
}
