package app.n_zik.android.playback.services.history

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem

import app.n_zik.android.BuildConfig
import app.n_zik.android.integration.lastfm.LastFmScrobbleManager
import app.n_zik.android.integration.lastfm.isLastFmConfigKey
import app.n_zik.android.integration.lastfm.isLastFmSetupKey
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.lastfm.LastFm

internal class PlayerLastFmScrobbling(
    private val context: Context,
    private val encryptedPreferences: () -> SharedPreferences,
) {
    private var manager: LastFmScrobbleManager? = null

    fun onEncryptedPreferenceChanged(key: String?) {
        if (isLastFmSetupKey(key)) {
            configure()
        }
        // Sub-options apply at runtime without recreating the manager
        if (isLastFmConfigKey(key)) {
            manager?.onConfigChanged()
        }
    }

    fun configure() {
        val enabled = encryptedPreferences().getBoolean(isLastfmScrobblingEnabledKey, false)
        val sessionKey = encryptedPreferences().getString(lastfmSessionKey, null).orEmpty()
        val ready = enabled &&
            sessionKey.isNotEmpty() &&
            BuildConfig.LASTFM_API_KEY.isNotEmpty() &&
            BuildConfig.LASTFM_API_SECRET.isNotEmpty()

        if (ready) {
            LastFm.initialize(BuildConfig.LASTFM_API_KEY, BuildConfig.LASTFM_API_SECRET)
            LastFm.sessionKey = sessionKey
            if (manager == null) {
                manager = LastFmScrobbleManager(context = context)
            }
        } else {
            destroy()
        }
    }

    fun onTrackMetadataChanged(item: MediaItem) {
        manager?.onTrackMetadataChanged(item)
    }

    fun onTrackTransition(item: MediaItem?, duration: Long) {
        manager?.onTrackTransition(item, duration)
    }

    fun onPlayingStateChanged(isPlaying: Boolean, item: MediaItem?, duration: Long) {
        manager?.onPlayingStateChanged(isPlaying, item, duration)
    }

    fun destroy() {
        manager?.destroy()
        manager = null
    }
}
