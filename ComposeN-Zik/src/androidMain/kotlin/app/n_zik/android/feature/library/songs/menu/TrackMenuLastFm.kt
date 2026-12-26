package app.n_zik.android.feature.library.songs.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue

import app.n_zik.android.BuildConfig
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey

@Composable
internal fun rememberTrackMenuLastFmVisible(offlineMode: Boolean, isLocal: Boolean): Boolean {
    val enabled by rememberEncryptedPreference(isLastfmScrobblingEnabledKey, false)
    val session by rememberEncryptedPreference(lastfmSessionKey, "")
    return trackMenuLastFmVisible(
        offlineMode = offlineMode,
        isLocal = isLocal,
        enabled = enabled,
        hasSession = session.isNotEmpty(),
        hasCredentials = BuildConfig.LASTFM_API_KEY.isNotEmpty() && BuildConfig.LASTFM_API_SECRET.isNotEmpty(),
    )
}

internal fun trackMenuLastFmVisible(
    offlineMode: Boolean,
    isLocal: Boolean,
    enabled: Boolean,
    hasSession: Boolean,
    hasCredentials: Boolean,
): Boolean = !offlineMode && !isLocal && enabled && hasSession && hasCredentials
